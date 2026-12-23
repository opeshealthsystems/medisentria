package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.DataQualityService.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-20-T01..T03 against PostgreSQL. Source records are privileged fixtures standing in for the owning modules. Synthetic data only. */
class DataQualityServiceIntegrationTest extends FoundationTestBase {
    @Autowired DataQualityService svc;

    private record Ctx(UUID tenant, String steward, String owner, String other) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("stw"), subject("own"), subject("oth"));
        grant(t, c.steward(), "data_steward", "data_quality"); grant(t, c.owner(), "facility_data_officer", "data_quality"); grant(t, c.other(), "facility_data_officer", "data_quality");
        return c;
    }
    private UUID facility(Ctx c, String code, String licenceExpirySql) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn'," + licenceExpirySql + ",'geo:syn','rep:syn','fixture')", c.tenant(), f, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.tenant(), f);
        return f;
    }
    private UUID overdue(Ctx c, UUID facility, String period, int expected) {
        UUID o = UUID.randomUUID();
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,?,now()-interval '2 days','fixture')", c.tenant(), o, facility, period, expected);
        return o;
    }
    private void receipt(Ctx c, UUID obligation, String ref) {
        adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,?,1,'COMPLETE','fixture')", c.tenant(), UUID.randomUUID(), obligation, ref);
    }

    @Test void shortenedReportsAndReplacedCaseDefinitionsAreFoundUntilFixed() { // SUR-N-P13-T1
        Ctx c = ctx(); UUID f = facility(c, "SYN-Q9", "current_date+100"), o = overdue(c, f, "2026-10", 1), receipt = UUID.randomUUID();
        adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by,stated_records,received_records) values (?,?,?,'report:s',3,'COMPLETE','fixture',40,25)", c.tenant(), receipt, o);
        UUID old = UUID.randomUUID(), now = UUID.randomUUID(), waiting = UUID.randomUUID();
        for (UUID pol : List.of(old, now)) {
            adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,episode_window_days,proposed_by,definition_version) values (?,?,'ICD-10-WHO','2019','A00',24,'basis:syn',21,'fixture',?)", c.tenant(), pol, pol.equals(old) ? 1 : 2);
            adminSql("insert into case_policy_event(tenant_id,policy_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:syn','fixture')", c.tenant(), pol);
        }
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,policy_id,ingested_by) values (?,?,?,'evidence:w','v1','link:syn','ICD-10-WHO','2019','A00',now()-interval '1 day',?,'fixture')", c.tenant(), waiting, f, old);
        adminSql("insert into case_signal_event(tenant_id,signal_id,state,policy_id,actor) values (?,?,'CANDIDATE',?,'fixture')", c.tenant(), waiting, old);
        assertEquals(2, svc.detect(c.as(c.steward())).newIssues());
        var cut = svc.list(c.as(c.steward())).stream().filter(i -> i.ruleCode().equals("COMPLETENESS_REPORT_SHORTENED")).findFirst().orElseThrow(); assertEquals("25/40", cut.observed());
        var stale = svc.list(c.as(c.steward())).stream().filter(i -> i.ruleCode().equals("VALIDITY_OUTDATED_DEFINITION")).findFirst().orElseThrow(); assertEquals("1<2", stale.observed()); assertEquals(waiting.toString(), stale.sourceRef());
        svc.assign(c.as(c.steward()), cut.issueId(), c.owner()); svc.reportCorrection(c.as(c.owner()), cut.issueId(), "fix:1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(c.steward()), cut.issueId(), true), "the shortened report is still the one in force");
        adminSql("insert into perf_receipt_revision(tenant_id,revision_id,receipt_id,report_ref,reported_cases,quality,stated_records,received_records,reason_code,recorded_by) values (?,?,?,'report:t',5,'COMPLETE',40,40,'FILE_CUT_SHORT','fixture')", c.tenant(), UUID.randomUUID(), receipt);
        assertEquals("RESOLVED", svc.verify(c.as(c.steward()), cut.issueId(), true).state());
        assertEquals(1, svc.figuresForFacilities(c.as(c.steward()), java.util.Set.of(f)).unresolved()); assertEquals(0, svc.figuresForFacilities(c.as(c.steward()), java.util.Set.of(UUID.randomUUID())).unresolved());
    }

    @Test void checksFindOverdueReportsAndExpiredLicencesWithoutDuplicatingOrOverwriting() { // CORE-20-T01
        Ctx c = ctx();
        UUID f1 = facility(c, "SYN-Q1", "current_date+100"), f2 = facility(c, "SYN-Q2", "current_date+100"), f3 = facility(c, "SYN-Q3", "current_date-5");
        UUID none = overdue(c, f1, "2026-10", 1), partial = overdue(c, f2, "2026-10", 2); receipt(c, partial, "report:p1");
        UUID done = overdue(c, f3, "2026-10", 1); receipt(c, done, "report:d1");
        var r = svc.detect(c.as(c.steward()));
        assertEquals(3, r.newIssues(), "no report, one of two reports, and an expired licence; the complete report is fine"); assertEquals(0, r.alreadyKnown());
        assertEquals(new DetectionResult(0, 3), svc.detect(c.as(c.steward())), "running the check again finds the same issues, not new ones");
        var issues = svc.list(c.as(c.owner()));
        assertEquals(3, issues.size());
        assertEquals("HIGH", issues.stream().filter(i -> i.sourceRef().equals(none.toString())).findFirst().get().severity());
        assertEquals("MEDIUM", issues.stream().filter(i -> i.sourceRef().equals(partial.toString())).findFirst().get().severity());
        assertEquals("0/1", issues.stream().filter(i -> i.sourceRef().equals(none.toString())).findFirst().get().observed());
        assertTrue(issues.stream().allMatch(i -> i.state().equals("OPEN")));
        assertEquals(0, adminCount("select count(*) from perf_receipt where tenant_id=? and obligation_id=?", c.tenant(), none), "detection never touches the source record");
        // A changed observation (a second report arrives but is still short) is a new issue, not a silent edit of the old one.
        UUID three = overdue(c, f1, "2026-09", 3); receipt(c, three, "report:t1");
        assertEquals(1, svc.detect(c.as(c.steward())).newIssues());
        var rep = svc.report(c.as(c.steward()));
        assertEquals(2L, rep.unresolvedByRule().get("TIMELINESS_REPORT_OVERDUE") - 1); assertEquals(1L, rep.unresolvedByRule().get("VALIDITY_LICENCE_EXPIRED"));
        assertEquals(0, rep.resolved());
    }

    @Test void anIssueIsResolvedOnlyAfterRecalculationAndByAnotherPerson() { // CORE-20-T02
        Ctx c = ctx();
        UUID f = facility(c, "SYN-R1", "current_date+100"); UUID o = overdue(c, f, "2026-10", 1);
        svc.detect(c.as(c.steward()));
        UUID issue = svc.list(c.as(c.steward())).getFirst().issueId();
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.reportCorrection(c.as(c.owner()), issue, "fix:1"), "nothing to correct before it is assigned");
        var assigned = svc.assign(c.as(c.steward()), issue, c.owner());
        assertEquals("ASSIGNED", assigned.state()); assertEquals(assigned, svc.assign(c.as(c.steward()), issue, c.owner()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reportCorrection(c.as(c.other()), issue, "fix:x"), "only the assigned owner reports the correction");
        assertEquals(1, denials(c.tenant(), "NOT_ISSUE_OWNER"));
        assertEquals("CORRECTED", svc.reportCorrection(c.as(c.owner()), issue, "fix:1").state());
        // The owner claims it is fixed but the source still fails the check: recalculation refuses.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(c.steward()), issue, true));
        assertEquals(1, denials(c.tenant(), "STILL_FAILING"));
        assertEquals("CORRECTED", svc.detail(c.as(c.steward()), issue).state(), "the prior state is retained");
        // The steward who also owns the correction cannot verify their own work.
        String both = subject("both"); grant(c.tenant(), both, "data_steward", "data_quality"); grant(c.tenant(), both, "facility_data_officer", "data_quality");
        UUID f2 = facility(c, "SYN-R2", "current_date+100"); overdue(c, f2, "2026-10", 1);
        svc.detect(c.as(c.steward()));
        UUID mine = svc.list(c.as(c.steward())).stream().filter(i -> !i.issueId().equals(issue)).findFirst().get().issueId();
        svc.assign(c.as(c.steward()), mine, both); svc.reportCorrection(c.as(both), mine, "fix:own");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(both), mine, true));
        assertEquals(1, denials(c.tenant(), "SELF_VERIFY"));
        // The source is corrected at source (the report arrives); only then does recalculation pass.
        receipt(c, o, "report:late");
        var resolved = svc.verify(c.as(c.steward()), issue, true);
        assertEquals("RESOLVED", resolved.state()); assertEquals(resolved, svc.verify(c.as(c.steward()), issue, true));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(c.as(c.steward()), issue, c.owner()));
        assertEquals("REOPENED", svc.verify(c.as(c.steward()), mine, false).state());
        assertEquals("ASSIGNED", svc.assign(c.as(c.steward()), mine, c.owner()).state());
        assertEquals(1, svc.report(c.as(c.owner())).resolved());
    }

    @Test void replayedChecksAreIdempotentAndTenantsAreIsolated() { // CORE-20-T03
        Ctx a = ctx(), b = ctx();
        UUID f = facility(a, "SYN-S1", "current_date-1"); 
        svc.detect(a.as(a.steward()));
        UUID issue = svc.list(a.as(a.steward())).getFirst().issueId();
        assertEquals(0, svc.list(b.as(b.steward())).size());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.steward()), issue));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.assign(b.as(b.steward()), issue, b.owner()));
        assertEquals(new DetectionResult(0, 0), svc.detect(b.as(b.steward())), "another tenant's data is never scanned");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detect(a.as(a.owner())), "a facility officer cannot run detection");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assign(a.as(a.owner()), issue, a.owner()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertEquals(List.of(issue), svc.list(a.as(a.owner())).stream().map(IssueView::issueId).toList());
    }
}
