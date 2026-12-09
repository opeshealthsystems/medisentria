package com.opeshealth.medisentria.notifications;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.notifications.NotificationService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-12-T01..T03 against PostgreSQL with the labelled TEST transport (no real SMS, email or push). Synthetic data only. */
class NotificationServiceIntegrationTest extends FoundationTestBase {
    @Autowired NotificationService svc;

    private record Ctx(UUID tenant, String admin, String reviewer, String officer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("rev"), subject("off"));
        grant(t, c.admin(), "notification_admin", "communication"); grant(t, c.reviewer(), "communications_reviewer", "communication"); grant(t, c.officer(), "assigned_officer", "communication");
        return c;
    }
    private UUID approved(Ctx c, String key, String cls, String en, String fr) {
        UUID id = UUID.randomUUID();
        svc.proposeTemplate(c.as(c.admin()), id, key, 1, cls, en, fr);
        svc.decideTemplate(c.as(c.reviewer()), id, "APPROVE", "approval:tpl");
        return id;
    }
    private UUID queue(Ctx c, UUID tpl, String channel, String address, Instant ackBy) {
        UUID m = UUID.randomUUID();
        svc.queue(c.as(c.admin()), m, tpl, c.officer(), address, channel, Instant.now().plus(Duration.ofHours(2)), ackBy, Map.of("facility", "SYN-001", "date", "2026-12-09"));
        return m;
    }
    private static final String EN = "Report due for {facility} on {date}.", FR = "Rapport attendu pour {facility} le {date}.";

    @Test void approvedTemplateConsentSendReceiptAndAcknowledgementAreSeparateFacts() { // CORE-12-T01
        Ctx c = ctx();
        UUID tpl = approved(c, "REPORT_DUE", "PUBLIC", EN, FR);
        svc.recordConsent(c.as(c.admin()), c.officer(), "SMS", "GRANTED", "evidence:form-1");
        UUID m = queue(c, tpl, "SMS", "mock:ok", Instant.now().plus(Duration.ofHours(1)));
        assertEquals("QUEUED", svc.detail(c.as(c.admin()), m, "en").state());
        assertEquals("Report due for SYN-001 on 2026-12-09.", svc.detail(c.as(c.admin()), m, "en").body());
        assertEquals("Rapport attendu pour SYN-001 le 2026-12-09.", svc.detail(c.as(c.admin()), m, "fr").body());
        UUID attempt = UUID.randomUUID();
        var sent = svc.dispatch(c.as(c.admin()), m, attempt);
        assertEquals("SENT", sent.state(), "accepted by the transport is only sent");
        assertEquals(sent, svc.dispatch(c.as(c.admin()), m, attempt), "the same attempt is not sent twice");
        assertEquals(1, svc.dispatch(c.as(c.admin()), m, UUID.randomUUID()).attempts().size(), "a message already sent is never sent again");
        assertEquals("DELIVERED", svc.recordReceipt(c.as(c.admin()), m, "receipt:gw-1").state());
        assertEquals(1, svc.inbox(c.as(c.officer()), "fr").size());
        assertEquals("ACKNOWLEDGED", svc.acknowledge(c.as(c.officer()), m).state());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.acknowledgedOnTime()); assertEquals(0, rep.overdueUnacknowledged()); assertEquals(0, rep.deliveryFailures());
    }

    @Test void unsafeSendsAreRefusedRetriesAreSafeAndSlaMissesEscalate() throws Exception { // CORE-12-T02
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeTemplate(c.as(c.admin()), id, "BAD", 1, "PUBLIC", "Patient has {diagnosis}", "Le patient a {diagnosis}"), "no diagnosis wording in a public template");
        assertEquals(1, denials(c.tenant(), "SENSITIVE_PLACEHOLDER_IN_PUBLIC_TEMPLATE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeTemplate(c.as(c.admin()), UUID.randomUUID(), "MISM", 1, "PUBLIC", "Hello {facility}", "Bonjour {date}"));
        UUID secure = approved(c, "CASE_DETAIL", "SECURE", "Case for {facility}", "Cas pour {facility}");
        UUID pub = approved(c, "REPORT_DUE", "PUBLIC", EN, FR);
        svc.recordConsent(c.as(c.admin()), c.officer(), "SMS", "GRANTED", "evidence:1"); svc.recordConsent(c.as(c.admin()), c.officer(), "IN_APP", "GRANTED", "evidence:2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.queue(c.as(c.admin()), UUID.randomUUID(), secure, c.officer(), "mock:ok", "SMS", Instant.now().plus(Duration.ofHours(1)), null, Map.of("facility", "X")), "a secure template never goes to SMS");
        assertEquals(1, denials(c.tenant(), "SECURE_TEMPLATE_ON_PUBLIC_CHANNEL"));
        UUID draft = UUID.randomUUID(); svc.proposeTemplate(c.as(c.admin()), draft, "DRAFT_ONE", 1, "PUBLIC", EN, FR);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.queue(c.as(c.admin()), UUID.randomUUID(), draft, c.officer(), "mock:ok", "SMS", Instant.now().plus(Duration.ofHours(1)), null, Map.of("facility", "X", "date", "d")));
        assertEquals(1, denials(c.tenant(), "TEMPLATE_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideTemplate(c.as(c.admin()), draft, "APPROVE", "approval:x"), "a proposer is not a reviewer");
        String both = subject("both"); grant(c.tenant(), both, "notification_admin", "communication"); grant(c.tenant(), both, "communications_reviewer", "communication");
        UUID mine = UUID.randomUUID(); svc.proposeTemplate(c.as(both), mine, "MINE", 1, "PUBLIC", EN, FR);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideTemplate(c.as(both), mine, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_TEMPLATE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.queue(c.as(c.admin()), UUID.randomUUID(), pub, c.officer(), "mock:ok", "EMAIL", Instant.now().plus(Duration.ofHours(1)), null, Map.of("facility", "X", "date", "d")), "no consent for email");
        assertEquals(1, denials(c.tenant(), "NO_CHANNEL_CONSENT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.queue(c.as(c.admin()), UUID.randomUUID(), pub, c.officer(), "mock:ok", "SMS", Instant.now().plus(Duration.ofHours(1)), null, Map.of("facility", "X")), "parameters must match the template");
        // Failures retry, are counted, and stop after the limit; each attempt id is idempotent.
        UUID failing = queue(c, pub, "SMS", "mock:fail", Instant.now().minus(Duration.ofHours(1)));
        UUID a1 = UUID.randomUUID();
        assertEquals("FAILED", svc.dispatch(c.as(c.admin()), failing, a1).state()); assertEquals(1, svc.dispatch(c.as(c.admin()), failing, a1).attempts().size(), "a retry with the same attempt id does nothing");
        svc.dispatch(c.as(c.admin()), failing, UUID.randomUUID());
        assertEquals("FAILED_FINAL", svc.dispatch(c.as(c.admin()), failing, UUID.randomUUID()).state());
        assertEquals(3, svc.detail(c.as(c.admin()), failing, "en").attempts().size());
        assertEquals("FAILED_FINAL", svc.dispatch(c.as(c.admin()), failing, UUID.randomUUID()).state(), "no fourth attempt");
        // Overdue and unacknowledged: escalated by a person; a message not yet due cannot be escalated.
        assertEquals("ESCALATED", svc.escalate(c.as(c.admin()), failing, "supervisor.synthetic").state());
        assertEquals(svc.detail(c.as(c.admin()), failing, "en"), svc.escalate(c.as(c.admin()), failing, "supervisor.synthetic"));
        UUID fine = queue(c, pub, "SMS", "mock:ok", Instant.now().plus(Duration.ofHours(1)));
        svc.dispatch(c.as(c.admin()), fine, UUID.randomUUID());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.escalate(c.as(c.admin()), fine, "supervisor.synthetic"));
        assertEquals(1, denials(c.tenant(), "NOT_OVERDUE"));
        // Only the recipient acknowledges; withdrawn consent stops a send; an expired message is not sent.
        String otherOfficer = subject("off2"); grant(c.tenant(), otherOfficer, "assigned_officer", "communication");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.acknowledge(c.as(otherOfficer), fine), "not the recipient");
        assertEquals(1, denials(c.tenant(), "NOT_RECIPIENT"));
        UUID withdrawn = queue(c, pub, "SMS", "mock:ok", null);
        svc.recordConsent(c.as(c.admin()), c.officer(), "SMS", "WITHDRAWN", "evidence:3");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispatch(c.as(c.admin()), withdrawn, UUID.randomUUID()));
        assertEquals(1, denials(c.tenant(), "CONSENT_WITHDRAWN"));
        svc.recordConsent(c.as(c.admin()), c.officer(), "SMS", "GRANTED", "evidence:4");
        UUID shortLived = UUID.randomUUID();
        svc.queue(c.as(c.admin()), shortLived, pub, c.officer(), "mock:ok", "SMS", Instant.now().plusMillis(800), null, Map.of("facility", "X", "date", "d"));
        Thread.sleep(1200);
        assertEquals("EXPIRED", svc.dispatch(c.as(c.admin()), shortLived, UUID.randomUUID()).state());
        var rep = svc.report(c.as(c.admin()));
        assertTrue(rep.deliveryFailures() >= 1); assertEquals(1, rep.byState().get("EXPIRED"));
    }

    @Test void replayedQueueIsIdempotentAndTenantsAreIsolated() { // CORE-12-T03
        Ctx a = ctx(), b = ctx();
        UUID tpl = approved(a, "REPORT_DUE", "PUBLIC", EN, FR);
        svc.recordConsent(a.as(a.admin()), a.officer(), "SMS", "GRANTED", "evidence:1");
        UUID m = UUID.randomUUID(); Instant exp = Instant.now().plus(Duration.ofHours(2)); Map<String, String> params = Map.of("facility", "SYN-001", "date", "2026-12-09");
        var first = svc.queue(a.as(a.admin()), m, tpl, a.officer(), "mock:ok", "SMS", exp, null, params);
        assertEquals(first, svc.queue(a.as(a.admin()), m, tpl, a.officer(), "mock:ok", "SMS", exp, null, params));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.queue(a.as(a.admin()), m, tpl, a.officer(), "mock:fail", "SMS", exp, null, params));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.admin()), m, "en"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.dispatch(b.as(b.admin()), m, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.queue(b.as(b.admin()), UUID.randomUUID(), tpl, b.officer(), "mock:ok", "SMS", exp, null, params), "another tenant's template is not usable");
        assertTrue(svc.list(b.as(b.admin())).isEmpty()); assertTrue(svc.inbox(b.as(b.officer()), "en").isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dispatch(a.as(a.officer()), m, UUID.randomUUID()), "an officer acknowledges, not sends");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(a.officer())), "recipients see only their own inbox");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordConsent(a.as(a.reviewer()), a.officer(), "SMS", "GRANTED", "evidence:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}
