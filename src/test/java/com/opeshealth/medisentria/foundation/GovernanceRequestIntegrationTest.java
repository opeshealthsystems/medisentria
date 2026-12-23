package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.audit.GovernanceRequestService;
import com.opeshealth.medisentria.foundation.audit.GovernanceRequestService.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-17: retention, legal hold, disclosure, correction and incident requests (X-N-P08-T1..T3). Synthetic references only. */
class GovernanceRequestIntegrationTest extends FoundationTestBase {
    @Autowired GovernanceRequestService svc;
    private record Ctx(UUID t, String aud, String po) { Principal as(String who) { return principal(t, who); } }
    private Ctx ctx() { Ctx c = new Ctx(UUID.randomUUID(), subject("aud"), subject("po")); grant(c.t, c.aud, "auditor", "audit_review"); grant(c.t, c.po, "privacy_officer", "audit_review"); return c; }
    private static OpenCommand cmd(String kind, String type, String ref) { return new OpenCommand(UUID.randomUUID(), kind, type, ref, null, "REVIEW_FINDING"); }
    private static final DecisionCommand APPLY = new DecisionCommand("APPLIED", "decision:1", "CLEARED", "EXPIRES"), REFUSE = new DecisionCommand("REFUSED", "decision:2", null, null);

    @Test void aSecondPersonDecidesAndStatesWhatHappensToCopiesAndBackups() { // X-N-P08-T1
        Ctx c = ctx(); var in = cmd("INCIDENT", "case_signal", "signal:1"); var r = svc.open(c.as(c.aud), in);
        assertEquals("OPEN", r.state()); assertEquals(r, svc.open(c.as(c.aud), in));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(c.as(c.aud), new OpenCommand(in.requestId(), "CORRECTION", "case_signal", "signal:1", null, "REVIEW_FINDING")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.aud), in.requestId(), APPLY)); assertEquals(1, denials(c.t, "SELF_DECISION"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.t, c.po, false), in.requestId(), APPLY), "a decision needs a fresh second factor");
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.po), in.requestId(), new DecisionCommand("APPLIED", "decision:1", "CLEARED", null)), "what happens to backups must be stated");
        var done = svc.decide(c.as(c.po), in.requestId(), APPLY);
        assertEquals("APPLIED", done.state()); assertEquals("CLEARED", done.copiesHandling()); assertEquals(done, svc.decide(c.as(c.po), in.requestId(), APPLY));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.po), in.requestId(), REFUSE));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='GOVERNANCE_DECIDE' and decision='ALLOW'", c.t));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.open(c.as(c.aud), new OpenCommand(UUID.randomUUID(), "INCIDENT", "case_signal", "signal:1", 999_999_999L, "X")), "an audit entry that is named must exist");
    }

    @Test void aLegalHoldPrevailsAndStatutoryRecordsAreNeverReleased() { // X-N-P08-T2
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.aud), cmd("RETENTION", "audit_event", "event:1"))); assertEquals(1, denials(c.t, "STATUTORY_RECORD"));
        var release = cmd("HOLD_RELEASE", "doc_document", "doc:1"); svc.open(c.as(c.aud), release);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.po), release.requestId(), APPLY)); assertEquals(1, denials(c.t, "NO_HOLD_TO_RELEASE"));
        var hold = cmd("LEGAL_HOLD", "doc_document", "doc:1"); svc.open(c.as(c.aud), hold);
        var end = cmd("RETENTION", "doc_document", "doc:1"); assertFalse(svc.open(c.as(c.aud), end).onHold(), "a hold counts only once decided");
        assertTrue(svc.decide(c.as(c.po), hold.requestId(), APPLY).onHold());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.po), end.requestId(), APPLY)); assertEquals(1, denials(c.t, "UNDER_LEGAL_HOLD"));
        assertFalse(svc.decide(c.as(c.po), release.requestId(), APPLY).onHold());
        assertEquals("APPLIED", svc.decide(c.as(c.po), end.requestId(), APPLY).state());
    }

    @Test void otherRolesAndOrganisationsAreRefusedAndTheListIsPaged() { // X-N-P08-T3
        Ctx c = ctx(), o = ctx(); OpenCommand a = cmd("DISCLOSURE", "case_signal", "signal:1"), b = cmd("CORRECTION", "case_signal", "signal:2"); svc.open(c.as(c.aud), a); svc.open(c.as(c.aud), b);
        var first = svc.page(c.as(c.po), null, 1); assertEquals(List.of(b.requestId()), first.items().stream().map(RequestView::requestId).toList());
        assertEquals(List.of(a.requestId()), svc.page(c.as(c.po), first.nextCursor(), 1).items().stream().map(RequestView::requestId).toList());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(o.as(o.po), a.requestId(), REFUSE)); assertTrue(svc.page(o.as(o.po), null, null).items().isEmpty());
        String none = subject("none"); assertThrows(FoundationExceptions.Denied.class, () -> svc.open(c.as(none), cmd("INCIDENT", "x", "y"))); assertThrows(FoundationExceptions.Denied.class, () -> svc.page(c.as(none), null, null));
    }
}
