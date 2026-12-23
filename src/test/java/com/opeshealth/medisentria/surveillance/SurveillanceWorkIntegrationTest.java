package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.SurveillanceWorkService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Surveillance overview: deadlines, work items and missing sources (SUR-F-P01-T1..T3). Synthetic data only. */
class SurveillanceWorkIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceWorkService work;

    private UUID facility(UUID t, String code, String state) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", t, f, code);
        if (state != null) adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,?,'fixture')", t, f, state);
        return f;
    }
    private UUID signal(UUID t, UUID f) {
        UUID id = UUID.randomUUID();
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'v1','link:syn','ICD-10-WHO','2019','A00',now()-interval '1 hour','fixture')", t, id, f, "evidence:" + id);
        adminSql("insert into case_signal_event(tenant_id,signal_id,state,reason_code,actor) values (?,?,'QUARANTINED','NO_APPROVED_POLICY','fixture')", t, id);
        return id;
    }
    private UUID owed(UUID t, UUID f, String period, int days) {
        UUID id = UUID.randomUUID();
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,?,'fixture')", t, id, f, period, java.sql.Timestamp.from(Instant.now().plus(Duration.ofDays(days))));
        return id;
    }
    private static Principal at(UUID t, String who, UUID f) {
        Instant now = Instant.now();
        return new Principal(new com.opeshealth.medisentria.Scope(t, f, who), "jti-" + UUID.randomUUID(), now.minusSeconds(5), now, Set.of("pwd", "mfa"), null);
    }

    @Test void workLeadsWithTheNearestDeadlineAndPages() {
        UUID t = UUID.randomUUID(); String who = subject("off"); grant(t, who, "surveillance_officer", "disease_surveillance");
        UUID a = facility(t, "SYN-A", "ACTIVATED"), closed = facility(t, "SYN-X", "SUSPENDED");
        UUID late = owed(t, a, "2026-10", -5), next = owed(t, a, "2026-11", 5), received = owed(t, a, "2026-09", -9);
        owed(t, closed, "2026-10", -5);
        adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,'report:syn',0,'COMPLETE','fixture')", t, UUID.randomUUID(), received);
        var all = work.workPage(principal(t, who), null, null).items();
        assertEquals(List.of(late, next), all.stream().map(WorkItem::id).toList(), "received reports and closed facilities owe nothing");
        assertEquals(List.of(true, false), all.stream().map(WorkItem::overdue).toList());
        assertEquals("SYN-A", all.getFirst().officialCode());
        var first = work.workPage(principal(t, who), null, 1);
        assertEquals(List.of(late), first.items().stream().map(WorkItem::id).toList());
        var second = work.workPage(principal(t, who), first.nextCursor(), 1);
        assertEquals(List.of(next), second.items().stream().map(WorkItem::id).toList());
        assertNull(second.nextCursor());
    }

    @Test void aMissingSourceIsNamedAndNeverShownAsZero() {
        UUID t = UUID.randomUUID(); String who = subject("off"); grant(t, who, "surveillance_officer", "disease_surveillance");
        UUID good = facility(t, "SYN-A", "ACTIVATED"), silent = facility(t, "SYN-B", "ACTIVATED"), late = facility(t, "SYN-C", "ACTIVATED");
        facility(t, "SYN-D", null);
        signal(t, good); signal(t, late); owed(t, late, "2026-10", -5);
        var s = work.sources(principal(t, who));
        assertEquals(3, s.activeFacilities()); assertEquals(1, s.neverSent()); assertEquals(1, s.withReportsOverdue()); assertEquals(2, s.withGaps());
        assertEquals(List.of(silent, late), s.gaps().stream().map(Gap::facilityRef).toList());
        assertNull(s.gaps().getFirst().lastSignalAt()); assertNotNull(s.gaps().getLast().lastSignalAt());
        assertEquals(1, s.gaps().getLast().reportsOverdue());
    }

    @Test void scopeAndRoleAreEnforcedByTheServer() {
        UUID t = UUID.randomUUID(); String scoped = subject("scoped"), nobody = subject("nobody");
        UUID mine = facility(t, "SYN-A", "ACTIVATED"), other = facility(t, "SYN-B", "ACTIVATED");
        grant(t, scoped, "district_officer", "disease_surveillance", "facility:" + mine);
        UUID own = owed(t, mine, "2026-10", -5); owed(t, other, "2026-10", -5);
        assertEquals(List.of(own), work.workPage(at(t, scoped, mine), null, null).items().stream().map(WorkItem::id).toList());
        var s = work.sources(at(t, scoped, mine));
        assertEquals(1, s.activeFacilities(), "totals do not reveal other facilities"); assertEquals(List.of(mine), s.gaps().stream().map(Gap::facilityRef).toList());
        assertThrows(FoundationExceptions.Denied.class, () -> work.workPage(principal(t, nobody), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> work.sources(principal(t, nobody)));
        assertThrows(IllegalArgumentException.class, () -> work.workPage(at(t, scoped, mine), "not-a-cursor", null));
        UUID elsewhere = UUID.randomUUID(); grant(elsewhere, scoped, "surveillance_officer", "disease_surveillance");
        assertTrue(work.workPage(principal(elsewhere, scoped), null, null).items().isEmpty()); assertEquals(0, work.sources(principal(elsewhere, scoped)).activeFacilities());
    }
}
