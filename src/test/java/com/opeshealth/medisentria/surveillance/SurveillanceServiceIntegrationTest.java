package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-03-T01..T03 and MS-04-T01..T03 as component proofs against PostgreSQL (forced RLS, runtime login). Synthetic data only.
 * Scenario status stays PARTIAL until the browser journey, district scope and real partner routes are evidenced.
 */
class SurveillanceServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A00";

    private record Ctx(UUID tenant, String proposer, String approver, String officer, String district) {
        Principal as(String who) { return principal(tenant, who); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("pol"), subject("apr"), subject("off"), subject("dis"));
        grant(t, c.proposer(), "government_reviewer", "disease_surveillance");
        grant(t, c.approver(), "government_reviewer", "disease_surveillance");
        grant(t, c.officer(), "surveillance_officer", "disease_surveillance");
        grant(t, c.district(), "district_officer", "disease_surveillance");
        return c;
    }
    private UUID approvedPolicy(Ctx c, String code, int hours) {
        UUID id = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(id, SYSTEM, VERSION, code, hours, "synthetic-legal-basis", 21));
        assertEquals("APPROVED", svc.decidePolicy(c.as(c.approver()), id, "APPROVE", "approval:syn").state());
        return id;
    }
    private IngestCommand ingest(String code, Instant when) { return new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:syn-1", SYSTEM, VERSION, code, when); }

    @Test void signalToAcknowledgedNotification() { // MS-03-T01, MS-04-T01
        Ctx c = ctx(); approvedPolicy(c, CODE, 24);
        Instant when = Instant.now().minus(Duration.ofHours(2));
        var in = svc.ingest(c.as(c.officer()), ingest(CODE, when));
        assertEquals("CANDIDATE", in.state()); assertNull(in.classification());
        var cl = svc.classify(c.as(c.district()), in.signalId(), "CONFIRMED");
        assertEquals("CLASSIFIED", cl.state()); assertEquals("CONFIRMED", cl.classification());
        UUID nid = UUID.randomUUID();
        var n = svc.prepare(c.as(c.officer()), new PrepareCommand(nid, in.signalId(), "authority:district-1"));
        assertEquals("DRAFT", n.state()); assertEquals("synthetic-legal-basis", n.legalBasis());
        assertEquals(in.eventTime().plus(Duration.ofHours(24)), n.deadline(), "deadline comes from the approved policy");
        var sent = svc.send(c.as(c.officer()), nid, "FACILITY");
        assertEquals("SENT", sent.state()); assertNull(sent.receiptRef(), "sent is not success");
        assertEquals(1, svc.report(c.as(c.district())).notificationsAwaitingReceipt());
        var ack = svc.acknowledge(c.as(c.district()), nid, "receipt:syn-1");
        assertEquals("ACKNOWLEDGED", ack.state()); assertFalse(ack.overdue());
        var r = svc.report(c.as(c.district()));
        assertEquals(1, r.notificationsAcknowledgedOnTime()); assertEquals(0, r.signalsPendingClassification()); assertEquals(1, r.classified());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='NOTIFICATION_ACKNOWLEDGE' and decision='ALLOW'", c.tenant()));
    }

    @Test void unsafeActionsAreRejectedAndPriorStateKept() { // MS-03-T02, MS-04-T02
        Ctx c = ctx(); approvedPolicy(c, CODE, 24);
        // No broad positive match: another code, or another version of the same code system, never matches the approved policy.
        var other = svc.ingest(c.as(c.officer()), ingest("A01", Instant.now()));
        assertEquals("QUARANTINED", other.state()); assertEquals("NO_APPROVED_POLICY", other.reasonCode());
        var wrongVersion = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:syn-2", SYSTEM, "2016", CODE, Instant.now()));
        assertEquals("QUARANTINED", wrongVersion.state());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.classify(c.as(c.district()), other.signalId(), "CONFIRMED"), "no classification of a quarantined signal");
        // Policy created later: the quarantined signal can be evaluated again, never silently.
        approvedPolicy(c, "A01", 48);
        assertEquals("CANDIDATE", svc.reevaluate(c.as(c.officer()), other.signalId()).state());
        // Future-dated evidence and self-review are refused and audited.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.ingest(c.as(c.officer()), ingest(CODE, Instant.now().plus(Duration.ofDays(2)))));
        var mine = svc.ingest(c.as(c.officer()), ingest(CODE, Instant.now()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.classify(c.as(c.officer()), mine.signalId(), "CONFIRMED"));
        assertEquals("CANDIDATE", svc.signalDetail(c.as(c.district()), mine.signalId()).state());
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW"));
        // Policy proposer cannot approve their own policy.
        UUID p2 = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(p2, SYSTEM, VERSION, "B00", 24, "basis", 21));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decidePolicy(c.as(c.proposer()), p2, "APPROVE", "approval:self"));
        // Notification needs a classified signal; no double submission; missing receipt is overdue, not success.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.officer()), new PrepareCommand(UUID.randomUUID(), mine.signalId(), "authority:d1")));
        var old = svc.ingest(c.as(c.officer()), ingest(CODE, Instant.now().minus(Duration.ofHours(100))));
        svc.classify(c.as(c.district()), old.signalId(), "PROBABLE");
        UUID nid = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), new PrepareCommand(nid, old.signalId(), "authority:d1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(c.as(c.officer()), new PrepareCommand(UUID.randomUUID(), old.signalId(), "authority:d2")), "one notification per signal");
        assertTrue(svc.notificationDetail(c.as(c.district()), nid).overdue(), "a draft past its deadline is overdue");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.escalate(c.as(c.district()), nid, "NO_RECEIPT"), "only a sent notification can be escalated");
        svc.send(c.as(c.officer()), nid, "FACILITY");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.send(c.as(c.officer()), nid, "OHN"), "no second submission through another route");
        var overdue = svc.notificationDetail(c.as(c.district()), nid);
        assertEquals("SENT", overdue.state()); assertTrue(overdue.overdue()); assertNull(overdue.receiptRef());
        assertEquals(1, svc.report(c.as(c.district())).notificationsOverdue());
        assertEquals("ESCALATED", svc.escalate(c.as(c.district()), nid, "NO_RECEIPT").state());
        // Retraction recalculates projections and withdraws the unacknowledged notification.
        var after = svc.retract(c.as(c.district()), old.signalId(), "SOURCE_RETRACTED");
        assertEquals("RETRACTED", after.state());
        assertEquals("WITHDRAWN", svc.notificationDetail(c.as(c.district()), nid).state());
        var r = svc.report(c.as(c.district()));
        assertEquals(0, r.notificationsOverdue()); assertEquals(0, r.classified());
    }

    @Test void scopeReplayAndConflict() { // MS-03-T03, MS-04-T03
        Ctx a = ctx(), b = ctx(); approvedPolicy(a, CODE, 24); approvedPolicy(b, CODE, 24);
        var cmd = ingest(CODE, Instant.now().minus(Duration.ofHours(1)));
        var first = svc.ingest(a.as(a.officer()), cmd);
        assertEquals(first, svc.ingest(a.as(a.officer()), cmd), "identical replay has no extra effect");
        assertEquals(1, adminCount("select count(*) from case_signal where tenant_id=?", a.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.ingest(a.as(a.officer()), new IngestCommand(cmd.signalId(), cmd.evidenceRef(), "v2", cmd.patientLink(), SYSTEM, VERSION, CODE, cmd.eventTime())));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.ingest(a.as(a.officer()), new IngestCommand(UUID.randomUUID(), cmd.evidenceRef(), cmd.sourceVersion(), cmd.patientLink(), SYSTEM, VERSION, CODE, cmd.eventTime())), "same evidence is never a second signal");
        // Another tenant cannot see or act on the record, even with the exact identifier.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.signalDetail(b.as(b.district()), first.signalId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.classify(b.as(b.district()), first.signalId(), "CONFIRMED"));
        assertTrue(svc.signals(b.as(b.district()), null).isEmpty());
        assertEquals(0, svc.report(b.as(b.district())).signalsPendingClassification());
        // Actor without a grant, and an officer attempting a review-only or receipt-only action, are denied and audited.
        String nobody = subject("none");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.signals(a.as(nobody), null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.ingest(a.as(a.district()), ingest(CODE, Instant.now())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.acknowledge(a.as(a.officer()), UUID.randomUUID(), "receipt:x"));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
        // Classification is idempotent; a conflicting reclassification is refused.
        var cl = svc.classify(a.as(a.district()), first.signalId(), "PROBABLE");
        assertEquals(cl, svc.classify(a.as(a.district()), first.signalId(), "PROBABLE"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.classify(a.as(a.district()), first.signalId(), "CONFIRMED"));
        // Prepare replay is idempotent and a conflicting reuse of the id is refused.
        UUID nid = UUID.randomUUID();
        var n = svc.prepare(a.as(a.officer()), new PrepareCommand(nid, first.signalId(), "authority:d1"));
        assertEquals(n, svc.prepare(a.as(a.officer()), new PrepareCommand(nid, first.signalId(), "authority:d1")));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(a.as(a.officer()), new PrepareCommand(nid, first.signalId(), "authority:other")));
        svc.send(a.as(a.officer()), nid, "OHN");
        assertEquals(svc.send(a.as(a.officer()), nid, "OHN"), svc.notificationDetail(a.as(a.officer()), nid));
        svc.acknowledge(a.as(a.district()), nid, "receipt:1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.acknowledge(a.as(a.district()), nid, "receipt:2"), "a recorded receipt is never replaced");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.notificationDetail(b.as(b.district()), nid));
    }
}
