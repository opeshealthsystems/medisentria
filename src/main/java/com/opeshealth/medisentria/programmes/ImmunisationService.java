package com.opeshealth.medisentria.programmes;

import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-11 immunisation. Invariants: the schedule is approved data, never invented in code; a person is never registered twice (the adapted
 * HealthCore Fellegi-Sunter matcher is the real caller here); a dose is never counted twice; unknown history is explicit and never counted
 * as zero doses; every record is append-only and a wrong dose is withdrawn by a void event, not edited.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ImmunisationService {
    static final Set<String> PURPOSE = Set.of("immunisation_programme");
    static final Set<String> SOURCES = Set.of("ADMINISTERED", "SOURCE_EVIDENCE");
    public static final Gate.Requirement SCHEDULE_PROPOSE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement SCHEDULE_DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("vaccinator", "epi_officer"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("vaccinator"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("epi_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("vaccinator", "epi_officer", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    public record DoseRule(String vaccineCode, int doseNumber, int minAgeDays, Integer minIntervalDays, int dueDays, int overdueGraceDays) {}
    public record ScheduleCommand(UUID scheduleId, String name, String versionLabel, List<DoseRule> doses) {}
    public record ScheduleView(UUID scheduleId, String name, String versionLabel, String state, String proposedBy, List<DoseRule> doses) {}
    public record PersonCommand(UUID requestId, String familyName, String givenName, LocalDate birthDate, String gender, String phone) {}
    public record PersonDecision(String type, UUID targetPersonId, String reasonCode) {}
    public record Candidate(UUID personId, double score, String classification, String familyName, String givenName, LocalDate birthDate) {}
    public record Registration(UUID personId, String outcome, double score) {}
    public record DoseView(UUID doseId, String vaccineCode, int doseNumber, Instant administeredAt, String batchRef, String facilityRef, String source, String evidenceRef, boolean voided, String recordedBy) {}
    public record FollowUp(String vaccineCode, int doseNumber, String status, Instant dueOn) {}
    public record PersonView(UUID personId, String familyName, String givenName, LocalDate birthDate, String gender, String scheduleVersion, List<DoseView> doses, List<String> unknownHistory, List<FollowUp> followUp) {}
    public record DoseCommand(UUID doseId, String vaccineCode, int doseNumber, Instant administeredAt, String batchRef, String facilityRef, String source, String evidenceRef) {}
    public record CoverageRow(String vaccineCode, int doseNumber, long given, long registered, String coveragePercent) {}
    public record Report(String scheduleVersion, long people, long activeDoses, long voidedDoses, long duplicateRegistrationsAbsorbed, long peopleWithOverdueDoses, long peopleWithUnknownHistory,
                         List<CoverageRow> coverage, Map<String, String> dropoutPercentByVaccine) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public ImmunisationService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    // ------------------------------------------------------------------ schedules
    private static final String SCHED_STATE = "coalesce((select e.state from imm_schedule_event e where e.tenant_id=s.tenant_id and e.schedule_id=s.schedule_id order by e.seq desc limit 1),'PROPOSED')";

    private ScheduleView schedule(Principal p, UUID id) {
        var rows = db.query("select s.name,s.version_label,s.proposed_by," + SCHED_STATE + " as state from imm_schedule s where s.tenant_id=? and s.schedule_id=?",
            (rs, i) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString("state") }, p.scope().tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        var doses = db.query("select vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days from imm_schedule_dose where tenant_id=? and schedule_id=? order by vaccine_code,dose_number",
            (rs, i) -> new DoseRule(rs.getString(1), rs.getInt(2), rs.getInt(3), (Integer) rs.getObject(4), rs.getInt(5), rs.getInt(6)), p.scope().tenantId(), id);
        String[] r = rows.getFirst();
        return new ScheduleView(id, r[0], r[1], r[3], r[2], doses);
    }

    @Transactional
    public ScheduleView proposeSchedule(Principal p, ScheduleCommand c) {
        gate.require(p, "IMMUNISATION_SCHEDULE_PROPOSE", SCHEDULE_PROPOSE);
        Check.required(c, "command"); Check.required(c.scheduleId(), "scheduleId"); Check.text(c.name(), 200, "name"); Check.text(c.versionLabel(), 80, "versionLabel");
        if (c.doses() == null || c.doses().isEmpty() || c.doses().size() > 200) throw new IllegalArgumentException("Invalid doses");
        Set<String> seen = new HashSet<>();
        for (DoseRule d : c.doses()) {
            Check.required(d, "dose"); Check.match(d.vaccineCode(), Check.CODE, "vaccineCode");
            if (d.doseNumber() < 1 || d.doseNumber() > 20 || d.minAgeDays() < 0 || d.dueDays() < 0 || d.overdueGraceDays() < 0 || (d.minIntervalDays() != null && d.minIntervalDays() < 0)) throw new IllegalArgumentException("Invalid dose rule");
            if (d.doseNumber() > 1 && d.minIntervalDays() == null) throw new IllegalArgumentException("Invalid dose rule");
            if (!seen.add(d.vaccineCode() + "#" + d.doseNumber())) throw new IllegalArgumentException("Invalid doses");
        }
        var existing = db.queryForList("select 1 from imm_schedule where tenant_id=? and schedule_id=?", Integer.class, p.scope().tenantId(), c.scheduleId());
        if (!existing.isEmpty()) {
            ScheduleView o = schedule(p, c.scheduleId());
            if (o.name().equals(c.name()) && o.versionLabel().equals(c.versionLabel()) && new HashSet<>(o.doses()).equals(new HashSet<>(c.doses()))) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from imm_schedule where tenant_id=? and version_label=?", Integer.class, p.scope().tenantId(), c.versionLabel()).isEmpty()) throw new FoundationExceptions.Conflict("VERSION_LABEL_EXISTS");
        db.update("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,?,?,?)", p.scope().tenantId(), c.scheduleId(), c.name(), c.versionLabel(), p.actor());
        for (DoseRule d : c.doses())
            db.update("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (?,?,?,?,?,?,?,?)",
                p.scope().tenantId(), c.scheduleId(), d.vaccineCode(), d.doseNumber(), d.minAgeDays(), d.minIntervalDays(), d.dueDays(), d.overdueGraceDays());
        audit.record(p, "IMMUNISATION_SCHEDULE_PROPOSE", "imm_schedule", c.scheduleId().toString(), "immunisation_programme", "PROPOSED");
        return schedule(p, c.scheduleId());
    }

    @Transactional
    public ScheduleView decideSchedule(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "scheduleId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "IMMUNISATION_SCHEDULE_" + decision, SCHEDULE_DECIDE);
        ScheduleView v = schedule(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "IMMUNISATION_SCHEDULE_" + decision, "imm_schedule", id.toString(), "immunisation_programme", "SELF_APPROVAL");
        db.update("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), id, target, p.actor(), approvalRef);
        audit.record(p, "IMMUNISATION_SCHEDULE_" + decision, "imm_schedule", id.toString(), "immunisation_programme", target);
        return schedule(p, id);
    }

    @Transactional(readOnly = true)
    public List<ScheduleView> schedules(Principal p) { return schedulesPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ScheduleView> schedulesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "IMMUNISATION_SCHEDULE_LIST", READ);
        return Keyset.ofIds(db, "imm_schedule", "schedule_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> schedule(p, id));
    }

    /** The most recently approved schedule: the one in force. */
    private Optional<ScheduleView> inForce(Principal p) {
        var ids = db.queryForList("select s.schedule_id from imm_schedule s where s.tenant_id=? and " + SCHED_STATE + "='APPROVED' order by (select max(e.occurred_at) from imm_schedule_event e where e.tenant_id=s.tenant_id and e.schedule_id=s.schedule_id and e.state='APPROVED') desc limit 1",
            UUID.class, p.scope().tenantId());
        return ids.isEmpty() ? Optional.empty() : Optional.of(schedule(p, ids.getFirst()));
    }

    public record GovernedVaccines(String versionLabel, Set<String> vaccineCodes) {}

    /** The vaccine identities of the approved schedule in force, for other modules (campaigns) to reuse. No access gate: the calling service enforces its own authorisation. Empty when no schedule is approved. */
    @Transactional(readOnly = true)
    public Optional<GovernedVaccines> governedVaccines(Principal p) {
        return inForce(p).map(s -> new GovernedVaccines(s.versionLabel(), s.doses().stream().map(DoseRule::vaccineCode).collect(java.util.stream.Collectors.toSet())));
    }

    /** Doses of the tracer vaccine (the vaccine with the most doses in the approved schedule; ties by code) recorded at exactly these facilities in one calendar year. */
    public record TracerDoses(String vaccineCode, int lastDoseNumber, Instant watermark, long firstDoses, long lastDoses) {}

    /** Age band of the approved denominator used for coverage: under five years. The schedule does not carry its own target group, so this is a stated proxy, not a clinical definition. */
    public static final String COVERAGE_BAND = "0-4";

    /**
     * For roll-up dashboards that enforce their own authorisation. A dose belongs to a facility when its facility reference is that registered facility's id (bare or as "facility:id"); doses with
     * any other reference belong to no facility. Null when no schedule is approved or no dose was ever recorded at these facilities (unknown, never zero). Voided doses are not counted.
     */
    @Transactional(readOnly = true)
    public TracerDoses tracerDosesForFacilities(Principal p, Set<UUID> facilities, int year) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        if (facilities == null || facilities.isEmpty()) return null;
        Optional<ScheduleView> sch = inForce(p);
        if (sch.isEmpty()) return null;
        Map<String, Integer> last = new TreeMap<>(), entries = new TreeMap<>();
        for (DoseRule d : sch.get().doses()) { last.merge(d.vaccineCode(), d.doseNumber(), Math::max); entries.merge(d.vaccineCode(), 1, Integer::sum); }
        // The tracer is the vaccine with the most scheduled doses (not the highest dose number: numbers need not be consecutive); ties by code. The last dose is its highest number.
        String vaccine = entries.entrySet().stream().max(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).thenComparing(Map.Entry::getKey, Comparator.reverseOrder())).orElseThrow().getKey();
        int lastNo = last.get(vaccine);
        String[] refs = facilities.stream().flatMap(f -> java.util.stream.Stream.of(f.toString(), "facility:" + f)).toArray(String[]::new);
        UUID t = p.scope().tenantId();
        java.sql.Timestamp mark = db.queryForObject("select max(created_at) from imm_dose where tenant_id=? and facility_ref = any(?::text[])", java.sql.Timestamp.class, t, refs);
        if (mark == null) return null;
        Instant from = java.time.LocalDate.of(year, 1, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant(), to = java.time.LocalDate.of(year + 1, 1, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
        long[] n = new long[2];
        int[] nos = { 1, lastNo };
        for (int i = 0; i < 2; i++) {
            n[i] = db.queryForObject("select count(*) from imm_dose d where d.tenant_id=? and d.facility_ref = any(?::text[]) and d.vaccine_code=? and d.dose_number=? and d.administered_at>=? and d.administered_at<?"
                + " and not exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id)", Long.class, t, refs, vaccine, nos[i], java.sql.Timestamp.from(from), java.sql.Timestamp.from(to));
        }
        return new TracerDoses(vaccine, lastNo, mark.toInstant(), n[0], n[1]);
    }

    // ------------------------------------------------------------------ people (HealthCore matcher is called here)
    private static final double CANDIDATE_FLOOR = 0.68;
    static final int CANDIDATE_BATCH = 500;

    private List<Candidate> candidates(Principal p, PersonCommand c) {
        String key = FellegiSunterMatcher.phoneticKey(c.familyName());
        // Every person in the block is scored: the block is read in stable batches, so a true duplicate is never missed behind a row cap.
        List<Object[]> rows = new ArrayList<>();
        for (int off = 0; ; off += CANDIDATE_BATCH) {
            var batch = db.query("select person_id,family_name,given_name,birth_date,gender,phone from imm_person where tenant_id=? and (family_key=? or birth_date=?) order by person_id limit ? offset ?",
                (rs, i) -> new Object[] { rs.getObject(1, UUID.class), new Person(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6)) },
                p.scope().tenantId(), key, c.birthDate(), CANDIDATE_BATCH, off);
            rows.addAll(batch);
            if (batch.size() < CANDIDATE_BATCH) break;
        }
        List<Candidate> out = new ArrayList<>();
        for (Object[] r : rows) {
            Person o = (Person) r[1];
            double s = FellegiSunterMatcher.score(c.familyName(), c.givenName(), c.birthDate(), c.gender(), c.phone(), o);
            if (s >= CANDIDATE_FLOOR) out.add(new Candidate((UUID) r[0], s, FellegiSunterMatcher.classify(s), o.familyName(), o.givenName(), o.birthDate()));
        }
        out.sort(Comparator.comparingDouble(Candidate::score).reversed());
        return out;
    }

    private static void validate(PersonCommand c) {
        Check.required(c, "command"); Check.required(c.requestId(), "requestId"); Check.text(c.familyName(), 120, "familyName"); Check.text(c.givenName(), 120, "givenName");
        Check.required(c.birthDate(), "birthDate"); Check.in(c.gender() == null ? null : c.gender().toLowerCase(Locale.ROOT), Set.of("female", "male", "other", "unknown"), "gender");
        if (c.phone() != null && !c.phone().isBlank() && !c.phone().matches("[0-9+ ]{6,20}")) throw new IllegalArgumentException("Invalid phone");
        if (c.birthDate().isAfter(LocalDate.now().plusDays(1)) || c.birthDate().isBefore(LocalDate.of(1900, 1, 1))) throw new IllegalArgumentException("Invalid birthDate");
    }
    private static String fingerprint(PersonCommand c) {
        String s = String.join("|", c.familyName().trim().toLowerCase(Locale.ROOT), c.givenName().trim().toLowerCase(Locale.ROOT), c.birthDate().toString(), c.gender().toLowerCase(Locale.ROOT), c.phone() == null ? "" : c.phone().trim());
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Possible matches for these details. The details travel in a request body, never in a URL. */
    @Transactional(readOnly = true)
    public List<Candidate> findCandidates(Principal p, PersonCommand c) {
        gate.require(p, "IMMUNISATION_PERSON_CANDIDATES", REGISTER);
        validate(c);
        return candidates(p, c);
    }

    @Transactional
    public Registration registerPerson(Principal p, PersonCommand c, PersonDecision decision) {
        gate.require(p, "IMMUNISATION_PERSON_REGISTER", REGISTER);
        validate(c);
        String fp = fingerprint(c);
        var prior = db.query("select fingerprint,outcome,person_id,score from imm_registration where tenant_id=? and request_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getDouble(4) }, p.scope().tenantId(), c.requestId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (!o[0].equals(fp)) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
            return new Registration((UUID) o[2], (String) o[1], (Double) o[3]);
        }
        List<Candidate> found = candidates(p, c);
        String outcome; UUID person; String decisionType = "NONE", reason = null; double score = found.isEmpty() ? 0.0 : found.getFirst().score();
        if (decision != null) {
            gate.require(p, "IMMUNISATION_PERSON_REVIEW", REVIEW); // a human decision about identity needs the reviewing role
            Check.in(decision.type(), Set.of("SAME", "DIFFERENT"), "decision"); Check.match(decision.reasonCode(), Check.CODE, "reasonCode");
            decisionType = decision.type(); reason = decision.reasonCode();
            if (decision.type().equals("SAME")) {
                Check.required(decision.targetPersonId(), "targetPersonId");
                var hit = found.stream().filter(x -> x.personId().equals(decision.targetPersonId())).findFirst();
                if (hit.isEmpty()) throw gate.reject(p, "IMMUNISATION_PERSON_REGISTER", "imm_person", decision.targetPersonId().toString(), "immunisation_programme", "NOT_A_CANDIDATE");
                outcome = "MATCHED"; person = hit.get().personId(); score = hit.get().score();
            } else { outcome = "CREATED"; person = null; }
        } else {
            List<Candidate> strong = found.stream().filter(x -> x.classification().equals("AUTO_MATCH")).toList();
            if (strong.size() > 1) throw gate.reject(p, "IMMUNISATION_PERSON_REGISTER", "imm_person", c.requestId().toString(), "immunisation_programme", "AMBIGUOUS_PERSON");
            if (strong.size() == 1) { outcome = "MATCHED"; person = strong.getFirst().personId(); score = strong.getFirst().score(); }
            else if (!found.isEmpty()) throw gate.reject(p, "IMMUNISATION_PERSON_REGISTER", "imm_person", c.requestId().toString(), "immunisation_programme", "POSSIBLE_DUPLICATE_PERSON");
            else { outcome = "CREATED"; person = null; }
        }
        if (person == null) {
            person = UUID.randomUUID();
            db.update("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,phone,family_key,created_by) values (?,?,?,?,?,?,?,?,?)",
                p.scope().tenantId(), person, c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender().toLowerCase(Locale.ROOT), c.phone() == null || c.phone().isBlank() ? null : c.phone().trim(),
                FellegiSunterMatcher.phoneticKey(c.familyName()), p.actor());
        }
        db.update("insert into imm_registration(tenant_id,request_id,fingerprint,outcome,person_id,score,decision,reason_code,actor) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.requestId(), fp, outcome, person, score, decisionType, reason, p.actor());
        audit.record(p, "IMMUNISATION_PERSON_REGISTER", "imm_person", person.toString(), "immunisation_programme", outcome);
        return new Registration(person, outcome, score);
    }

    // ------------------------------------------------------------------ doses
    private record PersonRow(String family, String given, LocalDate birth, String gender) {}
    private PersonRow personRow(Principal p, UUID id) {
        var r = db.query("select family_name,given_name,birth_date,gender from imm_person where tenant_id=? and person_id=?", (rs, i) -> new PersonRow(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }
    private List<DoseView> doses(Principal p, UUID person) {
        return db.query("select d.dose_id,d.vaccine_code,d.dose_number,d.administered_at,d.batch_ref,d.facility_ref,d.source,d.evidence_ref,d.recorded_by,"
            + "exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id) as voided from imm_dose d where d.tenant_id=? and d.person_id=? order by d.vaccine_code,d.dose_number,d.created_at",
            (rs, i) -> new DoseView(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant(), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBoolean("voided"), rs.getString(9)), p.scope().tenantId(), person);
    }
    private List<String> unknown(Principal p, UUID person) {
        return db.queryForList("select distinct vaccine_code from imm_unknown_history where tenant_id=? and person_id=? order by 1", String.class, p.scope().tenantId(), person);
    }

    @Transactional
    public PersonView recordDose(Principal p, UUID personId, DoseCommand c) {
        gate.require(p, "IMMUNISATION_DOSE_RECORD", RECORD);
        Check.required(c, "command"); Check.required(c.doseId(), "doseId"); Check.match(c.vaccineCode(), Check.CODE, "vaccineCode"); Check.in(c.source(), SOURCES, "source");
        Check.required(c.administeredAt(), "administeredAt"); Check.match(c.facilityRef(), Check.REF, "facilityRef"); Check.match(c.evidenceRef(), Check.REF, "evidenceRef");
        if (c.batchRef() != null && !c.batchRef().isBlank()) Check.match(c.batchRef(), Check.REF, "batchRef");
        if (c.doseNumber() < 1 || c.doseNumber() > 20) throw new IllegalArgumentException("Invalid doseNumber");
        PersonRow person = personRow(p, personId);
        var prior = db.query("select person_id,vaccine_code,dose_number,administered_at,evidence_ref from imm_dose where tenant_id=? and dose_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant(), rs.getString(5) }, p.scope().tenantId(), c.doseId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(personId) && o[1].equals(c.vaccineCode()) && o[2].equals(c.doseNumber()) && ((Instant) o[3]).equals(c.administeredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS)) && o[4].equals(c.evidenceRef())) return person(p, personId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        ScheduleView sch = inForce(p).orElseThrow(() -> gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "NO_APPROVED_SCHEDULE"));
        DoseRule rule = sch.doses().stream().filter(d -> d.vaccineCode().equals(c.vaccineCode()) && d.doseNumber() == c.doseNumber()).findFirst()
            .orElseThrow(() -> gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "NOT_IN_SCHEDULE"));
        if (c.administeredAt().isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "FUTURE_DATE");
        List<DoseView> existing = doses(p, personId).stream().filter(d -> !d.voided() && d.vaccineCode().equals(c.vaccineCode())).toList();
        if (existing.stream().anyMatch(d -> d.doseNumber() == c.doseNumber())) throw new FoundationExceptions.Conflict("DUPLICATE_DOSE"); // never count a dose twice
        long ageDays = Duration.between(person.birth().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant(), c.administeredAt()).toDays();
        if (ageDays < rule.minAgeDays()) throw gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "TOO_YOUNG");
        if (c.doseNumber() > 1) {
            var prev = existing.stream().filter(d -> d.doseNumber() == c.doseNumber() - 1).findFirst();
            if (prev.isPresent()) {
                if (Duration.between(prev.get().administeredAt(), c.administeredAt()).toDays() < rule.minIntervalDays()) throw gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "TOO_EARLY");
            } else if (!unknown(p, personId).contains(c.vaccineCode())) {
                throw gate.reject(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", "PREVIOUS_DOSE_MISSING");
            }
        }
        db.update("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,batch_ref,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.doseId(), personId, sch.scheduleId(), c.vaccineCode(), c.doseNumber(), java.sql.Timestamp.from(c.administeredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS)), c.batchRef() == null || c.batchRef().isBlank() ? null : c.batchRef(), c.facilityRef(), c.source(), c.evidenceRef(), p.actor());
        audit.record(p, "IMMUNISATION_DOSE_RECORD", "imm_person", personId.toString(), "immunisation_programme", c.vaccineCode() + "#" + c.doseNumber());
        return person(p, personId);
    }

    /** A wrong dose is withdrawn by a void event, by a different person than the one who recorded it. It stays in the history. */
    @Transactional
    public PersonView voidDose(Principal p, UUID doseId, String reasonCode) {
        gate.require(p, "IMMUNISATION_DOSE_VOID", REVIEW);
        Check.required(doseId, "doseId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        var d = db.query("select person_id,recorded_by from imm_dose where tenant_id=? and dose_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, p.scope().tenantId(), doseId);
        if (d.isEmpty()) throw new FoundationExceptions.Missing();
        UUID person = (UUID) d.getFirst()[0];
        if (!db.queryForList("select 1 from imm_dose_void where tenant_id=? and dose_id=?", Integer.class, p.scope().tenantId(), doseId).isEmpty()) return person(p, person);
        if (d.getFirst()[1].equals(p.actor())) throw gate.reject(p, "IMMUNISATION_DOSE_VOID", "imm_dose", doseId.toString(), "immunisation_programme", "SELF_REVIEW_DOSE");
        db.update("insert into imm_dose_void(tenant_id,dose_id,reason_code,actor) values (?,?,?,?)", p.scope().tenantId(), doseId, reasonCode, p.actor());
        audit.record(p, "IMMUNISATION_DOSE_VOID", "imm_dose", doseId.toString(), "immunisation_programme", "VOIDED");
        return person(p, person);
    }

    @Transactional
    public PersonView declareUnknownHistory(Principal p, UUID personId, UUID eventId, String vaccineCode, String reasonCode) {
        gate.require(p, "IMMUNISATION_HISTORY_UNKNOWN", REGISTER);
        Check.required(eventId, "eventId"); Check.match(vaccineCode, Check.CODE, "vaccineCode"); Check.match(reasonCode, Check.CODE, "reasonCode");
        personRow(p, personId);
        var prior = db.query("select person_id,vaccine_code from imm_unknown_history where tenant_id=? and event_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, p.scope().tenantId(), eventId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(personId) && prior.getFirst()[1].equals(vaccineCode)) return person(p, personId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (doses(p, personId).stream().anyMatch(d -> !d.voided() && d.vaccineCode().equals(vaccineCode))) throw gate.reject(p, "IMMUNISATION_HISTORY_UNKNOWN", "imm_person", personId.toString(), "immunisation_programme", "HISTORY_IS_KNOWN");
        db.update("insert into imm_unknown_history(tenant_id,event_id,person_id,vaccine_code,reason_code,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), eventId, personId, vaccineCode, reasonCode, p.actor());
        audit.record(p, "IMMUNISATION_HISTORY_UNKNOWN", "imm_person", personId.toString(), "immunisation_programme", vaccineCode);
        return person(p, personId);
    }

    @Transactional
    public PersonView detail(Principal p, UUID personId) {
        gate.require(p, "IMMUNISATION_PERSON_READ", READ);
        PersonView v = person(p, personId);
        audit.record(p, "IMMUNISATION_PERSON_READ", "imm_person", personId.toString(), "immunisation_programme", "READ"); // the person can see in the app who opened their record
        return v;
    }
    /** For the citizen app only: the caller has already proved that the record is the person's own or their child's. */
    @Transactional(readOnly = true)
    public PersonView linkedRecord(Principal p, UUID personId) { return person(p, personId); }

    @Transactional(readOnly = true)
    public List<PersonView> people(Principal p) { return peoplePage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<PersonView> peoplePage(Principal p, String cursor, Integer limit) {
        gate.require(p, "IMMUNISATION_PERSON_LIST", READ);
        return Keyset.ofIds(db, "imm_person", "person_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> person(p, id));
    }

    /** What a dose follow-up can be filtered by. */
    static final Set<String> FOLLOW_UP = Set.of("OVERDUE", "DUE", "NOT_YET_DUE", "GIVEN", "UNKNOWN_HISTORY", "WAITING_PREVIOUS_DOSE");

    /**
     * People narrowed by the day they were registered, a dose follow-up status (someone with at least one dose in that status) and a part of either name.
     * The filter holds a name, so it must reach the server in a request body, never in a URL.
     */
    @Transactional(readOnly = true)
    public Keyset.Page<PersonView> searchPeople(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "IMMUNISATION_PERSON_LIST", READ);
        if (filter.status() != null) Check.in(filter.status(), FOLLOW_UP, "status");
        List<Object> binds = new ArrayList<>(Arrays.asList(filter.search(), filter.search()));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        java.util.function.BiFunction<String, Integer, Keyset.Page<PersonView>> raw = (c, n) -> Keyset.ofIds(db, "imm_person", "person_id", "created_at",
            " and (?::text is null or position(? in lower(given_name||' '||family_name||' '||given_name))>0)" + ListFilter.period("created_at"), p.scope().tenantId(), binds.toArray(), c, n, id -> person(p, id));
        return filter.status() == null ? raw.apply(cursor, limit) : Keyset.filled(cursor, limit, raw, v -> v.followUp().stream().anyMatch(f -> f.status().equals(filter.status())));
    }

    /** Dose follow-up status of a registered person, for in-process composition (child health). The caller enforces its own authorisation. Empty when the person is unknown in this tenant. */
    @Transactional(readOnly = true)
    public Optional<List<FollowUp>> followUpFor(Principal p, UUID personId) {
        if (personId == null || db.queryForList("select 1 from imm_person where tenant_id=? and person_id=?", Integer.class, p.scope().tenantId(), personId).isEmpty()) return Optional.empty();
        return Optional.of(person(p, personId).followUp());
    }

    /** Children of the child-health register whose linked immunisation record has an overdue dose, in the whole area or one area code. In-process use; the caller enforces its own authorisation. */
    @Transactional(readOnly = true)
    public long childrenOverdue(Principal p, String areaCode) {
        Optional<ScheduleView> sch = inForce(p);
        if (sch.isEmpty()) return 0;
        UUID t = p.scope().tenantId();
        // The same rule as followUp and PEOPLE_OVERDUE, over the linked children only; the comparison test of the programme reports checks it.
        return com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject("with kids as materialized (select c.child_id,c.immunisation_person_id as person_id from ch_child c where c.tenant_id=? and c.immunisation_person_id is not null and (?::text is null or c.area_code=?)),"
            + " given as materialized (select distinct on (d.person_id,d.vaccine_code,d.dose_number) d.person_id,d.vaccine_code,d.dose_number,d.administered_at from imm_dose d where d.tenant_id=? and d.person_id in (select person_id from kids) and " + ACTIVE
            + " order by d.person_id,d.vaccine_code,d.dose_number,d.created_at)"
            + " select count(distinct k.child_id) from kids k join imm_person n on n.tenant_id=? and n.person_id=k.person_id join imm_schedule_dose s on s.tenant_id=n.tenant_id and s.schedule_id=?"
            + " left join given g on g.person_id=n.person_id and g.vaccine_code=s.vaccine_code and g.dose_number=s.dose_number"
            + " left join given b on b.person_id=n.person_id and b.vaccine_code=s.vaccine_code and b.dose_number=s.dose_number-1"
            + " where g.person_id is null and clock_timestamp() > case when s.dose_number=1 then n.birth_date::timestamp at time zone current_setting('TimeZone') else b.administered_at end + make_interval(hours => 24*(s.due_days+s.overdue_grace_days))"
            + " and not exists(select 1 from imm_unknown_history u where u.tenant_id=n.tenant_id and u.person_id=n.person_id and u.vaccine_code=s.vaccine_code)", Long.class, t, areaCode, areaCode, t, t, sch.get().scheduleId()));
    }

    private PersonView person(Principal p, UUID id) {
        PersonRow r = personRow(p, id);
        Optional<ScheduleView> sch = inForce(p);
        List<DoseView> all = doses(p, id);
        List<String> unk = unknown(p, id);
        return new PersonView(id, r.family(), r.given(), r.birth(), r.gender(), sch.map(ScheduleView::versionLabel).orElse(null), all, unk, sch.map(s -> followUp(r, all, unk, s)).orElse(List.of()));
    }

    private static final String ACTIVE = "not exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id)";
    /**
     * People with at least one dose that {@link #followUp} calls OVERDUE, for the whole register in one statement (binds: tenant, tenant, schedule, tenant). Keep the two in step:
     * the equivalence test compares them. Days are exact 24-hour days, as there.
     */
    private static final String PEOPLE_OVERDUE = "with given as materialized (select distinct on (d.person_id,d.vaccine_code,d.dose_number) d.person_id,d.vaccine_code,d.dose_number,d.administered_at from imm_dose d where d.tenant_id=? and " + ACTIVE
        + " order by d.person_id,d.vaccine_code,d.dose_number,d.created_at)"
        + " select count(distinct n.person_id) from imm_schedule_dose s join imm_person n on n.tenant_id=s.tenant_id"
        + " left join given g on g.person_id=n.person_id and g.vaccine_code=s.vaccine_code and g.dose_number=s.dose_number"
        + " left join given b on b.person_id=n.person_id and b.vaccine_code=s.vaccine_code and b.dose_number=s.dose_number-1"
        + " where s.tenant_id=? and s.schedule_id=? and g.person_id is null"
        + " and clock_timestamp() > case when s.dose_number=1 then n.birth_date::timestamp at time zone current_setting('TimeZone') else b.administered_at end + make_interval(hours => 24*(s.due_days+s.overdue_grace_days))"
        + " and not exists(select 1 from imm_unknown_history u where u.tenant_id=? and u.person_id=n.person_id and u.vaccine_code=s.vaccine_code)";

    /** Status of every dose in the schedule in force. Dates come only from the approved schedule; a missing earlier dose is stated, not assumed. */
    private List<FollowUp> followUp(PersonRow r, List<DoseView> all, List<String> unknown, ScheduleView s) {
        Instant now = Instant.now();
        List<FollowUp> out = new ArrayList<>();
        for (DoseRule d : s.doses()) {
            var given = all.stream().filter(x -> !x.voided() && x.vaccineCode().equals(d.vaccineCode()) && x.doseNumber() == d.doseNumber()).findFirst();
            if (given.isPresent()) { out.add(new FollowUp(d.vaccineCode(), d.doseNumber(), "GIVEN", given.get().administeredAt())); continue; }
            if (unknown.contains(d.vaccineCode())) { out.add(new FollowUp(d.vaccineCode(), d.doseNumber(), "UNKNOWN_HISTORY", null)); continue; }
            Instant base;
            if (d.doseNumber() == 1) base = r.birth().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
            else {
                var prev = all.stream().filter(x -> !x.voided() && x.vaccineCode().equals(d.vaccineCode()) && x.doseNumber() == d.doseNumber() - 1).findFirst();
                if (prev.isEmpty()) { out.add(new FollowUp(d.vaccineCode(), d.doseNumber(), "WAITING_PREVIOUS_DOSE", null)); continue; }
                base = prev.get().administeredAt();
            }
            Instant due = base.plus(Duration.ofDays(d.dueDays()));
            String status = now.isBefore(due) ? "NOT_YET_DUE" : now.isAfter(due.plus(Duration.ofDays(d.overdueGraceDays()))) ? "OVERDUE" : "DUE";
            out.add(new FollowUp(d.vaccineCode(), d.doseNumber(), status, due));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) { return report(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    /**
     * With a period: people registered, doses given, doses withdrawn and duplicates found in it. Overdue doses and unknown history are always as of now.
     * Coverage and drop-out compare doses with everyone registered, so they are left empty for a period instead of showing a misleading percentage.
     */
    @Transactional(readOnly = true)
    public Report report(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        gate.require(p, "IMMUNISATION_REPORT", READ);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "immunisation|" + Arrays.toString(period.periodBinds()), () -> reportFor(p, period));
    }

    /** The same figures for in-process composition by other modules (government reporting, performance, dashboard). The caller enforces its own authorisation. */
    @Transactional(readOnly = true)
    public Report reportFor(Principal p) { return reportFor(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    private Report reportFor(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        Object[] w = period.binds(p.scope().tenantId());
        boolean all = w[1] == null && w[3] == null;
        java.util.function.UnaryOperator<String> in = com.opeshealth.medisentria.foundation.ListFilter::period;
        Optional<ScheduleView> sch = inForce(p);
        UUID t = p.scope().tenantId();
        long people = db.queryForObject("select count(*) from imm_person where tenant_id=?" + in.apply("created_at"), Long.class, w);
        long withUnknown = db.queryForObject("select count(distinct person_id) from imm_unknown_history where tenant_id=?", Long.class, t);
        Map<String, Long> given = new TreeMap<>();
        db.query("select d.vaccine_code,d.dose_number,count(*) from imm_dose d where d.tenant_id=? and " + ACTIVE + in.apply("d.administered_at") + "group by 1,2", rs -> { given.put(rs.getString(1) + "#" + rs.getInt(2), rs.getLong(3)); }, w);
        long active = given.values().stream().mapToLong(Long::longValue).sum();
        long overdue = sch.isEmpty() ? 0 : com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject(PEOPLE_OVERDUE, Long.class, t, t, sch.get().scheduleId(), t));
        long voided = db.queryForObject("select count(*) from imm_dose_void where tenant_id=?" + in.apply("occurred_at"), Long.class, w);
        long absorbed = db.queryForObject("select count(*) from imm_registration where tenant_id=? and outcome='MATCHED'" + in.apply("occurred_at"), Long.class, w);
        List<CoverageRow> rows = new ArrayList<>();
        Map<String, String> dropout = new TreeMap<>();
        if (sch.isPresent()) {
            for (DoseRule d : sch.get().doses()) {
                long g = given.getOrDefault(d.vaccineCode() + "#" + d.doseNumber(), 0L);
                rows.add(new CoverageRow(d.vaccineCode(), d.doseNumber(), g, people, people == 0 || !all ? null : String.format(Locale.ROOT, "%.1f", 100.0 * g / people)));
            }
            for (String vac : sch.get().doses().stream().map(DoseRule::vaccineCode).distinct().toList()) {
                int last = sch.get().doses().stream().filter(d -> d.vaccineCode().equals(vac)).mapToInt(DoseRule::doseNumber).max().orElse(1);
                long first = given.getOrDefault(vac + "#1", 0L), end = given.getOrDefault(vac + "#" + last, 0L);
                dropout.put(vac, !all || first == 0 || last == 1 ? "" : String.format(Locale.ROOT, "%.1f", 100.0 * (first - end) / first)); // empty = cannot be computed, never shown as zero
            }
        }
        return new Report(sch.map(ScheduleView::versionLabel).orElse(null), people, active, voided, absorbed, overdue, withUnknown, rows, dropout);
    }

    /** Doses given (voided doses excluded) by month and facility, from and to inclusive. A dose whose facility reference is no facility id has a null facility. In-process use; the caller enforces authorisation and disclosure control. */
    @Transactional(readOnly = true)
    public List<PeriodCount> monthly(Principal p, java.time.YearMonth from, java.time.YearMonth to) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        return db.query("select to_char(d.administered_at at time zone current_setting('TimeZone'),'YYYY-MM'),d.facility_ref,count(*) from imm_dose d where d.tenant_id=? and d.administered_at>=? and d.administered_at<?"
            + " and not exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id) group by 1,2",
            (rs, i) -> new PeriodCount("IMMUNISATION_ACTIVE_DOSES", java.time.YearMonth.parse(rs.getString(1)), PeriodCount.facilityId(rs.getString(2)), rs.getLong(3)),
            p.scope().tenantId(), PeriodCount.start(from), PeriodCount.start(to.plusMonths(1)));
    }

    /** Facilities that ever recorded a dose. */
    @Transactional(readOnly = true)
    public Set<UUID> reportingFacilities(Principal p) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        Set<UUID> out = new HashSet<>();
        for (String r : db.queryForList("select distinct facility_ref from imm_dose where tenant_id=?", String.class, p.scope().tenantId())) { UUID f = PeriodCount.facilityId(r); if (f != null) out.add(f); }
        return out;
    }
}
