package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.ImmunisationService.DoseRule;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.surveillance.*;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** The reports in single statements give exactly what reading record by record gave, on random synthetic data full of relinked, retracted, corrected and reclassified cases. */
class ReportEquivalenceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService surveillance;
    @Autowired EpisodeService episodes;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;
    @Autowired PerformanceService performance;
    @Autowired GovernmentReportingService government;
    @Autowired org.springframework.transaction.PlatformTransactionManager txm;

    /** Many rows over one privileged connection. */
    private final class Rows implements AutoCloseable {
        final Connection c; Rows() throws SQLException { c = admin(); c.setAutoCommit(false); }
        final Map<String, PreparedStatement> st = new HashMap<>();
        void add(String sql, Object... args) throws SQLException {
            PreparedStatement s = st.get(sql); if (s == null) st.put(sql, s = c.prepareStatement(sql));
            for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
            s.executeUpdate();
        }
        @Override public void close() throws SQLException { c.commit(); c.close(); }
    }
    private Principal reader(UUID t) {
        String s = subject("r");
        grant(t, s, "surveillance_officer", "disease_surveillance"); grant(t, s, "malaria_officer", "malaria_programme"); grant(t, s, "epi_officer", "immunisation_programme");
        grant(t, s, "analyst", "facility_performance"); grant(t, s, "report_reviewer", "government_reporting");
        return principal(t, s);
    }
    private <T> T in(Principal p, Supplier<T> work) { return new TransactionTemplate(txm).execute(s -> { com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope()); return work.get(); }); }
    private static Timestamp ago(Random r, int days) { return Timestamp.from(Instant.now().minusSeconds(3600 + (long) (r.nextDouble() * days * 86400)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS)); }
    private static <T> T any(Random r, List<T> l) { return l.get(r.nextInt(l.size())); }

    private void malariaWorld(UUID t, Random r, List<UUID> facilities, int episodeCount) throws SQLException {
        UUID pol = UUID.randomUUID(), def = UUID.randomUUID();
        try (Rows w = new Rows()) {
            w.add("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,'ICD-10-WHO','2019','B50',24,'b','f')", t, pol);
            w.add("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','f','a:1')", t, pol);
            w.add("insert into malaria_definition(tenant_id,definition_id,policy_id,proposed_by) values (?,?,?,'f')", t, def, pol);
            w.add("insert into malaria_definition_event(tenant_id,definition_id,state,actor,approval_ref) values (?,?,'APPROVED','f','a:1')", t, def);
            List<UUID> eps = new ArrayList<>(), recs = new ArrayList<>();
            for (int i = 0; i < episodeCount; i++) {
                UUID e = UUID.randomUUID(); eps.add(e);
                w.add("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019',?,'f')", t, e, "link:" + r.nextInt(episodeCount / 2), r.nextInt(8) == 0 ? "B54" : "B50");
                if (r.nextInt(10) < 8) { UUID m = UUID.randomUUID(); recs.add(m); w.add("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,'f')", t, m, e, def); }
            }
            Timestamp tie = ago(r, 400);
            for (int i = 0; i < episodeCount * 2; i++) {
                UUID s = UUID.randomUUID(); Timestamp when = r.nextInt(6) == 0 ? tie : r.nextInt(30) == 0 ? Timestamp.from(Instant.now().plusSeconds(200)) : ago(r, 700);
                java.sql.Date onset = r.nextInt(3) == 0 ? java.sql.Date.valueOf(when.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().minusDays(r.nextInt(40))) : null;
                w.add("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,onset_date,ingested_by) values (?,?,?,?,'1','link:x','ICD-10-WHO','2019','B50',?,?,'f')", t, s, any(r, facilities), "ev:" + s, when, onset);
                w.add("insert into case_signal_event(tenant_id,signal_id,state,policy_id,actor) values (?,?,?,?,'f')", t, s, r.nextInt(5) == 0 ? "QUARANTINED" : "CANDIDATE", pol);
                for (int k = r.nextInt(4); k > 0; k--) {
                    boolean gone = r.nextInt(4) == 0;
                    w.add("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,?,?,'f')", t, s, gone ? "RETRACTED" : "CLASSIFIED", gone ? null : any(r, List.of("SUSPECTED", "PROBABLE", "CONFIRMED", "CONFIRMED")));
                }
                for (int k = r.nextInt(3); k >= 0 && r.nextInt(12) > 0; k--) { // linked, then perhaps moved, perhaps left without an episode
                    UUID e = any(r, eps);
                    w.add("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','f')", t, e, s);
                    if (k > 0 || r.nextInt(8) == 0) w.add("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'UNLINKED','f')", t, e, s);
                }
                if (r.nextInt(3) == 0) {
                    UUID n = UUID.randomUUID(); Timestamp deadline = Timestamp.from(Instant.now().plusSeconds((r.nextInt(7) - 3) * 86400L + 60));
                    w.add("insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,created_by) values (?,?,?,'rec:1','b',?,'f')", t, n, s, deadline);
                    w.add("insert into notification_event(tenant_id,notification_id,state,actor) values (?,?,'DRAFT','f')", t, n);
                    for (int k = r.nextInt(4); k > 0; k--) w.add("insert into notification_event(tenant_id,notification_id,state,actor,occurred_at) values (?,?,?,'f',?)", t, n, any(r, List.of("SENT", "ACKNOWLEDGED", "ESCALATED", "WITHDRAWN")), ago(r, 4));
                }
            }
            for (int i = 0; i < episodeCount / 4; i++) w.add("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,?,'X','f')", t, any(r, eps), any(r, List.of("SUSPECTED", "PROBABLE", "CONFIRMED")));
            for (int i = 0; i < recs.size() * 3; i++) {
                String kind = any(r, List.of("TEST", "TREATMENT", "PREVENTION", "OUTCOME", "FOLLOW_UP"));
                String result = kind.equals("TEST") ? any(r, List.of("POSITIVE", "NEGATIVE", "INCONCLUSIVE")) : kind.equals("OUTCOME") ? any(r, List.of("RECOVERED", "DIED", "UNKNOWN")) : "DONE";
                w.add("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,?,'ev:1',?,now(),'f')", t, UUID.randomUUID(), any(r, recs), kind, result);
            }
            for (int i = 0; i < recs.size() / 3; i++) w.add("insert into malaria_reconciliation(tenant_id,reconciliation_id,record_id,decision,reason_code,actor) values (?,?,?,?,'X','f')", t, UUID.randomUUID(), any(r, recs), any(r, List.of("RECURRENCE", "NEW_ILLNESS", "FOLLOW_UP_DONE", "DEATH_MALARIA", "DEATH_OTHER")));
        }
    }

    private static Map<String, Long> added(List<PeriodCount> l) { return l.stream().collect(Collectors.groupingBy(c -> c.key() + "|" + c.month() + "|" + c.facility(), TreeMap::new, Collectors.summingLong(PeriodCount::count))); }

    /** The database's knowledge of its tables is from before the data came, as after a bulk import or a restore. The reports must not depend on it. */
    @Test void reportsStayFastWhenTheTableStatisticsAreOld() throws Exception {
        for (String table : List.of("disease_episode", "episode_signal_link", "episode_correction", "case_signal", "case_signal_event", "malaria_record", "malaria_evidence", "malaria_reconciliation")) adminSql("analyze " + table);
        UUID t = UUID.randomUUID();
        malariaWorld(t, new Random(9), List.of(UUID.randomUUID(), UUID.randomUUID()), 4000);
        Principal p = reader(t);
        in(p, () -> {
            db.execute("set local statement_timeout='15s'"); // a poor plan needs many minutes for this
            assertTrue(malaria.reportFor(p).confirmedCases() > 100);
            assertTrue(episodes.report(p).corrected() > 0);
            assertFalse(malaria.slices(p, YearMonth.now().minusMonths(35), YearMonth.now(), 28).slices().isEmpty());
            malaria.peopleSlices(p, YearMonth.now().minusMonths(35), YearMonth.now(), 28, null);
            assertEquals("on", db.queryForObject("select current_setting('enable_nestloop')", String.class), "other statements keep their own plans");
            return null;
        });
    }

    @ParameterizedTest @ValueSource(longs = { 1, 2, 3, 4 })
    void episodesMalariaAndSurveillanceMatchTheRecordByRecordAlgorithm(long seed) throws Exception {
        Random r = new Random(seed);
        UUID t = UUID.randomUUID(), other = UUID.randomUUID(); List<UUID> facilities = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        malariaWorld(t, r, facilities, 160); malariaWorld(other, r, facilities, 20); // another tenant's data must change nothing
        Principal p = reader(t);
        RecordByRecord old = new RecordByRecord(db, surveillance);
        in(p, () -> {
            for (UUID id : db.queryForList("select episode_id from disease_episode where tenant_id=?", UUID.class, t)) {
                var a = old.episode(p, id); var b = episodes.episodeFor(p, id);
                assertEquals(List.of(a.signals(), String.valueOf(a.derived()), String.valueOf(a.corrected()), String.valueOf(a.effective()), String.valueOf(a.start())),
                    List.of(b.signalIds(), String.valueOf(b.derivedClassification()), String.valueOf(b.correctedClassification()), String.valueOf(b.effectiveClassification()), String.valueOf(b.episodeStart())), "episode " + id);
            }
            var er = old.episodes(p);
            assertEquals(er, episodes.report(p));
            assertTrue(er.episodesWithoutActiveSignals() > 0 && er.corrected() > 0 && er.episodesByEffectiveClassification().size() == 3, "the data covers every case");
            var mr = old.malaria(p, Integer.MAX_VALUE);
            assertEquals(mr, malaria.reportFor(p));
            assertTrue(mr.confirmedCases() > 0 && mr.linkedNoLongerConfirmed() > 0 && mr.deaths() > 0 && mr.recurrenceNotReconciled() > 0);
            YearMonth now = YearMonth.now();
            for (int[] span : new int[][] { { 35, 0 }, { 12, 6 }, { 3, 3 } }) {
                var a = old.malariaMonthly(p, now.minusMonths(span[0]), now.minusMonths(span[1]), Integer.MAX_VALUE); var b = malaria.monthly(p, now.minusMonths(span[0]), now.minusMonths(span[1]));
                assertEquals(added(a.counts()), added(b.counts())); assertEquals(a.reporting(), b.reporting());
            }
            assertEquals(old.surveillance(p, null), surveillance.reportFor(p));
            assertEquals(old.surveillance(p, Set.of(facilities.getFirst())), surveillance.reportForFacilities(p, Set.of(facilities.getFirst())));
            assertEquals(old.surveillance(p, Set.of()), surveillance.reportForFacilities(p, Set.of()));
            // What an officer is offered: confirmed under the definition's exact code and not yet linked.
            Set<UUID> offered = malaria.eligible(p).stream().map(MalariaService.Eligible::episodeId).collect(Collectors.toSet());
            Set<UUID> expected = db.queryForList("select e.episode_id from disease_episode e where e.tenant_id=? and e.condition_code='B50' and not exists(select 1 from malaria_record m where m.tenant_id=e.tenant_id and m.episode_id=e.episode_id)", UUID.class, t)
                .stream().filter(id -> "CONFIRMED".equals(old.episode(p, id).effective())).collect(Collectors.toSet());
            assertEquals(expected, offered);
            return null;
        });
    }

    private void immunisationWorld(UUID t, Random r, int people) throws SQLException {
        UUID sch = UUID.randomUUID();
        List<DoseRule> rules = List.of(new DoseRule("BCG", 1, 0, null, 0, 30), new DoseRule("PENTA", 1, 0, null, 42, 14), new DoseRule("PENTA", 2, 0, 28, 28, 14), new DoseRule("PENTA", 3, 0, 28, 28, 14), new DoseRule("MR", 1, 0, null, 270, 30));
        try (Rows w = new Rows()) {
            w.add("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'s','v1','f')", t, sch);
            for (DoseRule d : rules) w.add("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (?,?,?,?,0,?::int,?,?)", t, sch, d.vaccineCode(), d.doseNumber(), d.minIntervalDays(), d.dueDays(), d.overdueGraceDays());
            w.add("insert into imm_schedule_event(tenant_id,schedule_id,state,actor) values (?,?,'APPROVED','f')", t, sch);
            for (int i = 0; i < people; i++) {
                UUID n = UUID.randomUUID();
                w.add("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'F','G',?,'female','K','f')", t, n, java.sql.Date.valueOf(LocalDate.now().minusDays(r.nextInt(r.nextBoolean() ? 60 : 500))));
                for (DoseRule d : rules) for (int k = r.nextInt(4) == 0 ? 2 : r.nextInt(3) == 0 ? 0 : 1; k > 0; k--) { // sometimes given twice, sometimes voided, sometimes out of order
                    UUID id = UUID.randomUUID();
                    w.add("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,?,?,?,'facility:x','ADMINISTERED','ev:1','f')", t, id, n, sch, d.vaccineCode(), d.doseNumber(), ago(r, 120));
                    if (r.nextInt(5) == 0) w.add("insert into imm_dose_void(tenant_id,dose_id,reason_code,actor) values (?,?,'X','f')", t, id);
                }
                for (int k = r.nextInt(6) == 0 ? 2 : 0; k > 0; k--) w.add("insert into imm_unknown_history(tenant_id,event_id,person_id,vaccine_code,reason_code,actor) values (?,?,?,?,'X','f')", t, UUID.randomUUID(), n, any(r, List.of("BCG", "PENTA", "MR")));
            }
        }
    }

    @ParameterizedTest @ValueSource(longs = { 11, 12, 13 })
    void immunisationMatches(long seed) throws Exception {
        UUID t = UUID.randomUUID(); immunisationWorld(t, new Random(seed), 200); immunisationWorld(UUID.randomUUID(), new Random(seed + 1), 10);
        Principal p = reader(t);
        in(p, () -> {
            var a = new RecordByRecord(db, surveillance).immunisation(immunisation, p, Integer.MAX_VALUE); var b = immunisation.reportFor(p);
            assertEquals(List.of(a.people(), a.active(), a.overdue(), a.unknown()), List.of(b.people(), b.activeDoses(), b.peopleWithOverdueDoses(), b.peopleWithUnknownHistory()));
            for (var c : b.coverage()) assertEquals(a.given().getOrDefault(c.vaccineCode() + "#" + c.doseNumber(), 0L), c.given());
            assertTrue(a.overdue() > 0 && a.overdue() < a.people());
            return null;
        });
        UUID none = UUID.randomUUID(); Principal q = reader(none);
        assertEquals(0, in(q, () -> immunisation.reportFor(q)).peopleWithOverdueDoses(), "without a schedule nothing is overdue");
    }

    @ParameterizedTest @ValueSource(longs = { 21, 22 })
    void facilityPerformanceAndGovernmentReportsMatch(long seed) throws Exception {
        Random r = new Random(seed); UUID t = UUID.randomUUID(); YearMonth now = YearMonth.now();
        try (Rows w = new Rows()) {
            for (int f = 0; f < 40; f++) {
                UUID fac = UUID.randomUUID();
                if (f > 0) for (int rev = 1; rev <= 1 + r.nextInt(2); rev++) w.add("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,?,?,'a:1','SYNTHETIC','l:1',current_date+9,'X1','r:1','f')", t, fac, rev, "F" + f + "-" + rev);
                if (f > 0) { w.add("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','f')", t, fac); if (r.nextInt(6) == 0) w.add("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'SUSPENDED','f')", t, fac); }
                int usual = r.nextInt(100);
                for (int m = 0; m < 16; m++) if (r.nextInt(10) > 0) {
                    UUID o = UUID.randomUUID(); int expected = 1 + r.nextInt(2);
                    w.add("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,?,?,'f')", t, o, fac, now.minusMonths(m).toString(), expected, Timestamp.from(Instant.now().plusSeconds((r.nextInt(5) - 2 - m) * 86400L)));
                    for (int k = r.nextInt(expected + 1); k > 0; k--) w.add("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,received_at,recorded_by) values (?,?,?,?,?,?,?,'f')", t, UUID.randomUUID(), o, "rep:" + k, r.nextInt(8) == 0 ? usual * 5 : usual + r.nextInt(5), r.nextInt(5) == 0 ? "INCOMPLETE" : "COMPLETE", ago(r, 10));
                    for (int k = r.nextInt(3); k > 0; k--) { UUID task = UUID.randomUUID(); w.add("insert into perf_task(tenant_id,task_id,obligation_id,reason_code,assigned_to,created_by) values (?,?,?,'X','a','f')", t, task, o); for (int z = r.nextInt(3); z > 0; z--) w.add("insert into perf_task_event(tenant_id,task_id,state,actor) values (?,?,?,'f')", t, task, any(r, List.of("DONE", "VERIFIED", "REOPENED"))); }
                }
            }
            UUID map = UUID.randomUUID();
            w.add("insert into gr_mapping(tenant_id,mapping_id,version_label,recipient_ref,proposed_by) values (?,?,'v1','rec:1','f')", t, map);
            for (int i = 0; i < 120; i++) {
                UUID g = UUID.randomUUID();
                w.add("insert into gr_report(tenant_id,report_id,mapping_id,recipient_ref,period,org_unit_ref,due_at,version,prepared_by) values (?,?,?,'rec:1','2026-01','ou:1',?,?,'f')", t, g, map, Timestamp.from(Instant.now().plusSeconds((r.nextInt(5) - 2) * 86400L)), i + 1);
                w.add("insert into gr_report_event(tenant_id,report_id,state,actor) values (?,?,'DRAFT','f')", t, g);
                if (r.nextInt(8) > 0) w.add("insert into gr_report_event(tenant_id,report_id,state,actor) values (?,?,?,'f')", t, g, any(r, List.of("VALIDATED", "VALIDATION_FAILED", "APPROVED", "SEND_FAILED", "SENT", "ACCEPTED", "ACCEPTED", "ACCEPTED", "RECONCILIATION_ERROR")));
                for (int k = r.nextInt(3); k > 0; k--) w.add("insert into gr_attempt(tenant_id,attempt_id,report_id,http_status,occurred_at,sent_by) values (?,?,?,200,?,'f')", t, UUID.randomUUID(), g, ago(r, 3));
            }
        }
        Principal p = reader(t);
        for (int m = 0; m < 3; m++) {
            String period = now.minusMonths(m).toString();
            var rep = performance.report(p, period);
            Map<UUID, PerformanceService.Row> rows = new HashMap<>(); rep.rows().forEach(x -> rows.put(x.facilityRef(), x));
            long excluded = 0, noReport = 0, seen = 0;
            for (var o : performance.list(p)) {
                if (!o.period().equals(period)) continue;
                if (!o.eligible()) { excluded++; assertNull(rows.get(o.facilityRef())); continue; }
                seen++;
                int got = o.receipts().size(), onTime = (int) o.receipts().stream().filter(PerformanceService.Receipt::onTime).count();
                if (got == 0 && !o.status().equals("NOT_YET_DUE")) noReport++;
                assertEquals(new PerformanceService.Row(o.facilityRef(), o.officialCode(), o.expected(), got, String.format(Locale.ROOT, "%.1f", 100.0 * got / o.expected()), onTime, got == 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * onTime / got),
                    got == 0 ? null : o.receipts().stream().mapToLong(PerformanceService.Receipt::reportedCases).sum(), o.status(), o.tasks().stream().filter(x -> !x.state().equals("VERIFIED")).count(), o.unusual()), rows.get(o.facilityRef()));
            }
            assertEquals(List.of(seen, excluded, noReport), List.of((long) rep.rows().size(), rep.excludedIneligible(), rep.facilitiesNoReport()));
        }
        long[] n = new long[10];
        for (var v : government.list(p)) switch (v.state()) {
            case "DRAFT" -> n[0]++; case "VALIDATED" -> n[1]++; case "VALIDATION_FAILED" -> n[2]++; case "APPROVED" -> n[3]++; case "SEND_FAILED" -> n[4]++; case "SENT" -> n[5]++; case "RECONCILIATION_ERROR" -> n[8]++; case "OUTCOME_UNKNOWN" -> n[9]++;
            default -> { n[6]++; if (!v.attempts().isEmpty() && !v.attempts().getLast().occurredAt().isAfter(v.dueAt())) n[7]++; }
        }
        assertTrue(n[6] > n[7] && n[7] > 0);
        assertEquals(new GovernmentReportingService.Summary(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9]), government.summary(p));
    }

    /** Not part of the ordinary run: MEDISENTRIA_BENCHMARK=<records> loads that many synthetic cases and writes the timings to build/report-benchmark.txt. */
    @Test @EnabledIfEnvironmentVariable(named = "MEDISENTRIA_BENCHMARK", matches = "[0-9]+")
    void benchmark() throws Exception {
        int n = Integer.parseInt(System.getenv("MEDISENTRIA_BENCHMARK"));
        UUID t = UUID.randomUUID(); Principal p = reader(t);
        String sql = new String(getClass().getResourceAsStream("/report-benchmark.sql").readAllBytes()).replace(":tenant", "'" + t + "'").replace(":n", String.valueOf(n));
        for (String s : sql.split(";\\s*\n")) if (!s.isBlank()) adminSql(s);
        List<String> out = new ArrayList<>(List.of(n + " synthetic malaria records, " + db.queryForObject("show server_version", String.class)));
        RecordByRecord old = new RecordByRecord(db, surveillance);
        YearMonth to = YearMonth.now(), from = to.minusMonths(11);
        int sample = Math.min(n, 300), full = System.getenv("MEDISENTRIA_BENCHMARK_FULL") == null ? 3000 : n;
        adminSql("drop index episode_signal_link_episode"); adminSql("drop index episode_correction_episode"); adminSql("drop index malaria_reconciliation_record");
        time(out, "before, as released (no new indexes), malaria report, " + sample + " records", () -> in(p, () -> old.malaria(p, sample)));
        adminSql("create index episode_signal_link_episode on episode_signal_link(tenant_id,episode_id,seq)"); adminSql("create index episode_correction_episode on episode_correction(tenant_id,episode_id,seq)"); adminSql("create index malaria_reconciliation_record on malaria_reconciliation(tenant_id,record_id,seq)");
        var a = time(out, "before, with the new indexes, malaria report, " + full + " records", () -> in(p, () -> old.malaria(p, full)));
        time(out, "before, immunisation report, " + sample + " people", () -> in(p, () -> new RecordByRecord(db, surveillance).immunisation(immunisation, p, sample)));
        for (String round : List.of("before statistics", "after analyze")) {
            var b = time(out, "after, malaria report (" + round + ")", () -> in(p, () -> malaria.reportFor(p)));
            if (full == n) assertEquals(a, b);
            time(out, "after, malaria 12 months by facility (" + round + ")", () -> in(p, () -> malaria.monthly(p, from, to)));
            time(out, "after, malaria by age and sex (" + round + ")", () -> in(p, () -> malaria.peopleSlices(p, from, to, 28, null)));
            time(out, "after, episode report (" + round + ")", () -> in(p, () -> episodes.report(p)));
            time(out, "after, surveillance report (" + round + ")", () -> in(p, () -> surveillance.reportFor(p)));
            time(out, "after, immunisation report (" + round + ")", () -> in(p, () -> immunisation.reportFor(p)));
            time(out, "after, eligible episodes (" + round + ")", () -> in(p, () -> malaria.eligible(p)));
            adminSql("analyze");
        }
        Files.write(Path.of("build/report-benchmark.txt"), out);
    }
    private static <T> T time(List<String> out, String what, Supplier<T> work) {
        long start = System.nanoTime(); T v = work.get(); out.add(String.format(Locale.ROOT, "%-80s %10d ms", what, (System.nanoTime() - start) / 1_000_000)); return v;
    }
}
