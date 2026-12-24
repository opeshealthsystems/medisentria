package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The reports and list filters that are counted in the database give exactly what reading the records one by one gives. Random synthetic data. */
class ReportingListsIntegrationTest extends FoundationTestBase {
    @Autowired DataQualityService quality;
    @Autowired ExportService exports;
    @Autowired PerformanceService performance;

    private static <T> T any(Random r, List<T> l) { return l.get(r.nextInt(l.size())); }
    private UUID facility(UUID t, String code, boolean active) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+100,'geo:syn','rep:syn','fixture')", t, f, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor,occurred_at) values (?,?,1,'ACTIVATED','fixture','2024-01-01')", t, f);
        if (!active) adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor,occurred_at) values (?,?,1,'SUSPENDED','fixture','2024-02-01')", t, f);
        return f;
    }

    @Test void dataQualityIsCountedAsReadingEveryIssue() {
        UUID t = UUID.randomUUID(); String s = subject("dq"); grant(t, s, "data_steward", "data_quality"); Principal p = principal(t, s); Random r = new Random(7);
        UUID f = facility(t, "SYN-L1", true), o = UUID.randomUUID();
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,'2026-05',2,now()-interval '2 days','fixture')", t, o, f);
        List<String> rules = List.of("TIMELINESS_REPORT_OVERDUE", "VALIDITY_LICENCE_EXPIRED", "COMPLETENESS_REPORT_SHORTENED", "VALIDITY_OUTDATED_DEFINITION");
        for (int i = 0; i < 230; i++) { // more than one page
            UUID id = UUID.randomUUID(); String rule = i == 0 ? rules.getFirst() : any(r, rules);
            adminSql("insert into dq_issue(tenant_id,issue_id,rule_code,source_ref,severity,observed,detected_by,created_at) values (?,?,?,?,?,?,'fixture',now()-make_interval(hours=>?))", t, id, rule, i == 0 ? o.toString() : "syn:record-" + i, r.nextBoolean() ? "HIGH" : "MEDIUM", "seen-" + i, r.nextInt(9000));
            for (int k = r.nextInt(5); k > 0; k--) adminSql("insert into dq_issue_event(tenant_id,issue_id,state,owner_subject,actor) values (?,?,?,'own','fixture')", t, id, any(r, List.of("ASSIGNED", "CORRECTED", "RESOLVED", "REOPENED")));
        }
        List<DataQualityService.IssueView> all = quality.list(p);
        assertEquals(230, all.size());
        var open = all.stream().filter(v -> !v.state().equals("RESOLVED")).toList();
        assertEquals(new DataQualityService.Report(open.stream().collect(Collectors.groupingBy(DataQualityService.IssueView::ruleCode, TreeMap::new, Collectors.counting())), open.stream().collect(Collectors.groupingBy(DataQualityService.IssueView::severity, TreeMap::new, Collectors.counting())),
            all.size() - open.size(), all.stream().collect(Collectors.groupingBy(v -> v.createdAt().toString().substring(0, 7), TreeMap::new, Collectors.counting()))), quality.report(p));
        for (String state : List.of("OPEN", "ASSIGNED", "CORRECTED", "RESOLVED", "REOPENED")) {
            var got = Keyset.all((c, n) -> quality.listPage(p, new ListFilter(null, null, state, null), null, c, n));
            assertEquals(all.stream().filter(v -> v.state().equals(state)).toList(), got, state);
        }
        assertEquals(all.stream().filter(v -> v.ruleCode().equals(rules.getLast()) && v.observed().contains("seen-1")).toList(), Keyset.all((c, n) -> quality.listPage(p, new ListFilter(null, null, null, "seen-1"), rules.getLast(), c, n)));
        var about = all.stream().filter(v -> v.sourceRef().equals(o.toString())).findFirst().orElseThrow();
        assertEquals(f, about.facilityRef()); assertEquals("SYN-L1", about.facilityName()); assertEquals("2026-05", about.period());
        assertNull(all.stream().filter(v -> v.sourceRef().startsWith("syn:")).findFirst().orElseThrow().facilityName(), "an unknown source names no facility");
        UUID other = UUID.randomUUID(); grant(other, s, "data_steward", "data_quality");
        assertEquals(0, quality.list(principal(other, s)).size(), "another tenant sees none of it");
    }
    @Test void exportsAreCountedAsReadingEveryExport() {
        UUID t = UUID.randomUUID(); String s = subject("ex"); grant(t, s, "analyst", "report_export"); Principal p = principal(t, s); Random r = new Random(11);
        for (int m = 1; m <= 12; m++) for (String to : List.of("mock:ok", "mock:down")) {
            UUID before = null;
            for (int rev = 1; rev <= 1 + r.nextInt(3); rev++) {
                UUID id = UUID.randomUUID();
                adminSql("insert into ex_export(tenant_id,export_id,period,recipient_ref,indicator_set,definition_hash,revision,supersedes,created_by) values (?,?,?,?,'syn',repeat('a',64),?,?,'fixture')", t, id, "2026-%02d".formatted(m), to, rev, before);
                for (int k = r.nextInt(4); k > 0; k--) adminSql("insert into ex_export_event(tenant_id,export_id,state,reference,actor) values (?,?,?,'ref:1','fixture')", t, id, any(r, List.of("APPROVED", "REJECTED", "SENT", "SEND_FAILED", "RECONCILED")));
                before = id;
            }
        }
        List<ExportService.ExportView> all = exports.list(p), live = all.stream().filter(x -> !x.superseded()).toList();
        java.util.function.ToLongFunction<String> in = st -> live.stream().filter(x -> x.state().equals(st)).count();
        assertTrue(all.size() > live.size());
        assertEquals(new ExportService.Report(in.applyAsLong("DRAFT"), in.applyAsLong("APPROVED"), in.applyAsLong("SENT"), in.applyAsLong("RECONCILED"), in.applyAsLong("SEND_FAILED"), in.applyAsLong("REJECTED"), all.size() - live.size(),
            live.stream().collect(Collectors.groupingBy(ExportService.ExportView::recipientRef, TreeMap::new, Collectors.counting()))), exports.report(p));
    }

    @Test void thePerformanceOverviewAndTheListFiltersAgreeWithTheReport() {
        UUID t = UUID.randomUUID(); String s = subject("pf"); grant(t, s, "analyst", "facility_performance"); Principal p = principal(t, s); Random r = new Random(5);
        YearMonth now = YearMonth.now(ZoneId.of("UTC"));
        for (int i = 0; i < 20; i++) {
            UUID f = facility(t, "SYN-P" + (i < 10 ? "0" : "") + i, i != 19);
            if (i == 0) adminSql("insert into mh_centre(tenant_id,facility_id,name,place,days,opens,closes,vaccines,listed,actor) values (?,?,'Invented Hill Centre','Hill','MON','08:00','12:00','YF',true,'fixture')", t, f);
            for (int m = 0; m < 6; m++) {
                if (r.nextInt(8) == 0) continue;
                UUID o = UUID.randomUUID(); int expected = 1 + r.nextInt(3); boolean due = m > 0;
                adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,?,now()+make_interval(days=>?),'fixture')", t, o, f, now.minusMonths(m).toString(), expected, due ? -10 * m : 9);
                for (int k = 0; k < Math.min(expected, r.nextInt(5)); k++) adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,received_at,recorded_by) values (?,?,?,?,3,?,now()-make_interval(days=>?),'fixture')", t, UUID.randomUUID(), o, "report:" + k, r.nextInt(6) == 0 ? "INCOMPLETE" : "COMPLETE", 10 * m + (r.nextInt(4) == 0 ? -5 * Math.min(m, 1) : 5));
                if (r.nextInt(4) == 0) adminSql("insert into perf_task(tenant_id,task_id,obligation_id,reason_code,assigned_to,created_by) values (?,?,?,'MISSING_REPORT','x','fixture')", t, UUID.randomUUID(), o);
            }
        }
        String from = now.minusMonths(5).toString(), to = now.toString();
        var report = performance.report(p, from, to); var o = performance.overview(p, from, to);
        assertEquals(report.overallCompletenessPercent(), o.completenessPercent()); assertEquals(report.facilitiesNoReport(), o.noReport());
        assertEquals(report.rows().stream().mapToLong(PerformanceService.Row::openTasks).sum(), o.openTasks());
        for (var m : o.months()) {
            var rows = report.rows().stream().filter(x -> x.month().equals(m.month())).toList();
            assertEquals(new PerformanceService.MonthFigures(m.month(), rows.size(), rows.stream().mapToLong(PerformanceService.Row::expected).sum(), rows.stream().mapToLong(PerformanceService.Row::received).sum(), rows.stream().mapToLong(PerformanceService.Row::onTime).sum(),
                rows.stream().filter(x -> x.status().equals("NO_REPORT_RECEIVED")).count()), m);
        }
        assertEquals(PerformanceService.PLACES, o.places().size(), "only those furthest behind are named"); assertEquals(19, o.placesTotal(), "the closed facility is not compared");
        List<Double> shares = o.places().stream().filter(x -> x.completenessPercent() != null).map(x -> Double.valueOf(x.completenessPercent())).toList();
        assertEquals(shares.stream().sorted().toList(), shares, "furthest behind first");
        for (var place : o.places()) for (var cell : place.months()) {
            var row = report.rows().stream().filter(x -> x.facilityRef().equals(place.facilityRef()) && x.month().equals(cell.month())).findFirst().orElseThrow();
            assertEquals(row.received(), cell.received()); assertEquals(row.expected(), cell.expected());
        }
        var year = performance.overview(p, null, null); assertEquals(now.minusMonths(11).toString(), year.from()); assertEquals(o.received(), year.received(), "twelve months unless a period is given");
        assertThrows(IllegalArgumentException.class, () -> performance.overview(p, "2024-01", to));
        assertThrows(FoundationExceptions.Denied.class, () -> performance.overview(principal(t, subject("none")), null, null));

        var all = performance.list(p);
        for (String state : List.of("NO_REPORT_RECEIVED", "NOT_YET_DUE", "INCOMPLETE", "COMPLETE_BUT_LATE_OR_POOR", "ON_TRACK")) {
            var want = all.stream().filter(v -> v.status().equals(state)).toList();
            assertFalse(want.isEmpty(), state);
            assertEquals(want, performance.listPage(p, new ListFilter(null, null, state, null), null, null).items(), state);
        }
        assertEquals(List.of(), performance.listPage(p, new ListFilter(null, null, "NO_SUCH", null), null, null).items());
        var hill = performance.listPage(p, new ListFilter(null, null, null, "hill"), null, null).items();
        assertFalse(hill.isEmpty()); assertTrue(hill.stream().allMatch(v -> v.officialCode().equals("SYN-P00") && v.facilityName().equals("Invented Hill Centre")), "found by the name people know");
        assertEquals(all.stream().filter(v -> v.period().equals(to)).toList(), performance.listPage(p, new ListFilter(null, null, null, to), null, null).items());
    }
}
