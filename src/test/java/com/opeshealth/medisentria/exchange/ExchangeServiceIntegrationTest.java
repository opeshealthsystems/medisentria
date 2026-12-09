package com.opeshealth.medisentria.exchange;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.exchange.ExchangeService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-16-T01..T03 against PostgreSQL with the labelled TEST transport (no real partner). Synthetic data only. */
class ExchangeServiceIntegrationTest extends FoundationTestBase {
    @Autowired ExchangeService svc;

    private record Ctx(UUID tenant, String admin, String client, String officer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("cli"), subject("off"));
        grant(t, c.admin(), "integration_admin", "data_exchange"); grant(t, c.client(), "exchange_client", "data_exchange"); grant(t, c.officer(), "facility_integration_officer", "data_exchange");
        return c;
    }
    private Receipt send(Ctx c, String ns, String event, String ref, int version, String payload) { return svc.receive(c.as(c.client()), ns, event, ref, version, "v1", payload, ExchangeService.sha256(payload)); }

    @Test void inboundInOrderOutboundDeliveredAndAcknowledgedAsTransportOnly() { // CORE-16-T01
        Ctx c = ctx();
        var r1 = send(c, "lab-syn", "ev-1", "sample:1", 1, "{\"result\":\"negative\"}");
        assertEquals("APPLIED", r1.outcome()); assertFalse(r1.duplicate()); assertTrue(r1.acknowledgement());
        assertEquals("APPLIED", send(c, "lab-syn", "ev-2", "sample:1", 2, "{\"result\":\"corrected\"}").outcome());
        UUID out = UUID.randomUUID();
        var queued = svc.enqueue(c.as(c.admin()), out, "mock:ok", "case_notification", "v1", "{\"case\":\"syn-1\"}");
        assertEquals("PENDING", queued.state()); assertEquals(queued, svc.enqueue(c.as(c.admin()), out, "mock:ok", "case_notification", "v1", "{\"case\":\"syn-1\"}"), "queueing twice is one message");
        UUID attempt = UUID.randomUUID();
        var sent = svc.deliver(c.as(c.admin()), out, attempt);
        assertEquals("SENT", sent.state()); assertEquals(sent, svc.deliver(c.as(c.admin()), out, attempt), "a retried attempt is not sent twice");
        assertEquals(1, svc.deliver(c.as(c.admin()), out, UUID.randomUUID()).attempts(), "a message already sent is not sent again");
        assertEquals("ACKNOWLEDGED", svc.acknowledge(c.as(c.admin()), out, "receipt:partner-1").state());
        var rep = svc.report(c.as(c.officer()));
        assertEquals(2L, rep.appliedBySource().get("lab-syn")); assertEquals(2, rep.highestVersionBySource().get("lab-syn")); assertEquals(0, rep.outboxPending()); assertEquals(0, rep.quarantined());
    }

    @Test void replayGapsBadContentAndDeadLettersAreHandledWithoutDuplicateEffects() { // CORE-16-T02
        Ctx c = ctx();
        send(c, "lab-syn", "ev-1", "sample:9", 1, "{\"v\":1}");
        var again = send(c, "lab-syn", "ev-1", "sample:9", 1, "{\"v\":1}");
        assertTrue(again.duplicate()); assertEquals("APPLIED", again.outcome());
        assertEquals(1, adminCount("select count(*) from ix_applied where tenant_id=? and source_ref='sample:9'", c.tenant()), "a replay has no second effect");
        assertThrows(FoundationExceptions.Rejected.class, () -> send(c, "lab-syn", "ev-1", "sample:9", 1, "{\"v\":\"different\"}"), "same event id, different content");
        assertEquals(1, denials(c.tenant(), "EVENT_ID_REUSED_WITH_DIFFERENT_CONTENT"));
        var bad = svc.receive(c.as(c.client()), "lab-syn", "ev-bad", "sample:9", 2, "v1", "{\"v\":2}", ExchangeService.sha256("tampered"));
        assertEquals("REJECTED", bad.outcome()); assertEquals("HASH_MISMATCH", bad.reason());
        assertEquals("UNSUPPORTED_CONTRACT", svc.receive(c.as(c.client()), "lab-syn", "ev-c", "sample:9", 2, "v9", "{}", ExchangeService.sha256("{}")).reason());
        assertEquals("VERSION_ALREADY_APPLIED", send(c, "lab-syn", "ev-old", "sample:9", 1, "{\"v\":\"stale\"}").reason());
        // Version 3 arrives before version 2: quarantined, not applied out of order.
        var gap = send(c, "lab-syn", "ev-3", "sample:9", 3, "{\"v\":3}");
        assertEquals("QUARANTINED", gap.outcome()); assertEquals("VERSION_GAP", gap.reason());
        assertEquals(1, svc.report(c.as(c.admin())).quarantined()); assertEquals(0, svc.redriveInbox(c.as(c.admin())), "nothing to apply while the gap remains");
        assertEquals("APPLIED", send(c, "lab-syn", "ev-2", "sample:9", 2, "{\"v\":2}").outcome());
        assertEquals(1, svc.redriveInbox(c.as(c.admin())), "version 3 is applied after version 2 arrives");
        assertEquals(0, svc.redriveInbox(c.as(c.admin())), "redrive is safe to repeat");
        assertEquals(3, adminCount("select count(*) from ix_applied where tenant_id=? and source_ref='sample:9'", c.tenant()));
        assertEquals("APPLIED", send(c, "lab-syn", "ev-3", "sample:9", 3, "{\"v\":3}").outcome(), "a replay of the quarantined message now reports its applied state");
        // Outbound failures retry up to the limit, then dead-letter; only a person requeues.
        UUID out = UUID.randomUUID(); svc.enqueue(c.as(c.admin()), out, "mock:fail", "case_notification", "v1", "{\"case\":\"syn-2\"}");
        for (int i = 1; i < ExchangeService.MAX_ATTEMPTS; i++) assertEquals("FAILED", svc.deliver(c.as(c.admin()), out, UUID.randomUUID()).state());
        var dead = svc.deliver(c.as(c.admin()), out, UUID.randomUUID());
        assertEquals("DEAD_LETTERED", dead.state()); assertEquals(ExchangeService.MAX_ATTEMPTS, dead.attempts());
        assertEquals("DEAD_LETTERED", svc.deliver(c.as(c.admin()), out, UUID.randomUUID()).state(), "no further attempts without a person");
        assertEquals(1, svc.report(c.as(c.officer())).outboxDeadLettered());
        assertEquals("REQUEUED", svc.requeue(c.as(c.admin()), out).state());
        assertEquals(0, svc.report(c.as(c.officer())).outboxDeadLettered());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requeue(c.as(c.admin()), UUID.randomUUID().equals(out) ? out : queuedFresh(c)), "only a dead-lettered message can be requeued");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.acknowledge(c.as(c.admin()), out, "receipt:early"), "an unsent message cannot be acknowledged");
        var rep = svc.report(c.as(c.admin()));
        assertEquals(1L, rep.rejectedByReason().get("HASH_MISMATCH"));
    }
    private UUID queuedFresh(Ctx c) { UUID id = UUID.randomUUID(); svc.enqueue(c.as(c.admin()), id, "mock:ok", "p", "v1", "{}"); return id; }

    @Test void conflictingReuseIsRefusedAndTenantsAreIsolated() { // CORE-16-T03
        Ctx a = ctx(), b = ctx();
        send(a, "lab-syn", "ev-1", "sample:1", 1, "{\"v\":1}");
        UUID out = UUID.randomUUID(); svc.enqueue(a.as(a.admin()), out, "mock:ok", "p", "v1", "{\"a\":1}");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.enqueue(a.as(a.admin()), out, "mock:ok", "p", "v1", "{\"a\":2}"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.deliver(b.as(b.admin()), out, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.acknowledge(b.as(b.admin()), out, "receipt:x"));
        assertTrue(svc.inbox(b.as(b.officer())).isEmpty()); assertTrue(svc.outbox(b.as(b.officer())).isEmpty());
        assertEquals("APPLIED", send(b, "lab-syn", "ev-1", "sample:1", 1, "{\"v\":1}").outcome(), "the same source ids in another tenant are independent");
        assertEquals(1, svc.inbox(a.as(a.officer())).size());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(a.as(a.admin()), "lab-syn", "ev-9", "s", 1, "v1", "{}", ExchangeService.sha256("{}")), "an administrator is not the sending system");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.deliver(a.as(a.officer()), out, UUID.randomUUID()), "an officer reads, an administrator operates");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.inbox(a.as(a.client())), "the sending system does not browse the queue");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.inbox(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}
