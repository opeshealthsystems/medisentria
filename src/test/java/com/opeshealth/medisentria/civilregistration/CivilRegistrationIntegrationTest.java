package com.opeshealth.medisentria.civilregistration;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.civilregistration.CivilRegistrationService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.MortalityRules.Line;
import com.opeshealth.medisentria.surveillance.MortalityService;
import com.opeshealth.medisentria.surveillance.MortalityService.RecordView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-25-T01..T03 against PostgreSQL, with the labelled TEST transport. Deaths come from MS-24 through its own service; episodes are privileged fixtures. Synthetic data only. */
class CivilRegistrationIntegrationTest extends FoundationTestBase {
    @Autowired CivilRegistrationService svc;
    @Autowired MortalityService mortality;

    private record Ctx(UUID tenant, String preparer, String preparer2, String steward, String officer, String certifier, String outsider, String mortalityOfficer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("prep"), subject("prep"), subject("stew"), subject("off"), subject("cer"), subject("out"), subject("mof"));
        grant(t, c.preparer(), "civil_liaison", "civil_registration"); grant(t, c.preparer2(), "civil_registry_officer", "civil_registration"); grant(t, c.steward(), "registry_steward", "civil_registration"); grant(t, c.officer(), "civil_registry_officer", "civil_registration");
        grant(t, c.certifier(), "death_certifier", "mortality_surveillance"); grant(t, c.mortalityOfficer(), "mortality_officer", "mortality_surveillance"); grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private static final Instant DIED_AT = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static final LocalDate DIED_ON = DIED_AT.atZone(ZoneOffset.UTC).toLocalDate();
    private static String ref() { return "CN-" + UUID.randomUUID().toString().substring(0, 8); }
    private RecordView death(Ctx c, boolean certify) {
        UUID ep = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'http://hl7.org/fhir/sid/icd-10','2019','A41.9','fixture')", c.tenant(), ep, "link:" + ep.toString().substring(0, 8));
        var r = mortality.receive(c.as(c.mortalityOfficer()), UUID.randomUUID(), "MR-" + ep.toString().substring(0, 8), ep, UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 1);
        return certify ? mortality.certify(c.as(c.certifier()), r.recordId(), UUID.randomUUID(), null, null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", List.of(new Line("PART1", 1, "Septic shock", 2, "DAYS"))) : r;
    }
    private NoticeView deathNotice(Ctx c, RecordView r, String recipient) {
        return svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, r.patientLink(), r.recordId(), "evidence:cert-1", recipient, null);
    }
    private NoticeView birth(Ctx c, String link) { return svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", LocalDate.now(ZoneOffset.UTC).minusDays(3), link, null, "evidence:birth-1", "mock:registry", null); }
    private NoticeView sent(Ctx c, NoticeView n) {
        svc.validate(c.as(c.steward()), n.noticeId(), "issuer:facility-1");
        return svc.send(c.as(c.preparer()), n.noticeId(), UUID.randomUUID());
    }

    @Test void prepareValidateSendAndReconcileReceiptsWithReport() { // MS-25-T01
        Ctx c = ctx();
        RecordView rec = death(c, true);
        var n = deathNotice(c, rec, "mock:registry");
        assertEquals("PREPARED", n.state()); assertFalse(n.officialRegistration()); assertNull(n.registrationReference()); assertEquals(rec.patientLink(), n.personLink()); assertEquals(c.preparer(), n.preparedBy());
        assertEquals(0, adminCount("select count(*) from civil_notice_event where tenant_id=? and state='REGISTERED'", c.tenant()), "nothing in this system can create a registration");
        var v = svc.validate(c.as(c.steward()), n.noticeId(), "issuer:facility-1");
        assertEquals("VALIDATED", v.state()); assertEquals(c.steward(), v.validatedBy()); assertEquals("issuer:facility-1", v.issuerRef());
        var s = svc.send(c.as(c.preparer()), n.noticeId(), UUID.randomUUID());
        assertEquals("SENT", s.state()); assertFalse(s.officialRegistration(), "accepted by the endpoint is a notification, not a registration"); assertEquals(1, s.attempts());
        // The registry's receipt is the only way a registration reference arrives.
        UUID rid = UUID.randomUUID();
        var r = svc.receive(c.as(c.preparer2()), rid, n.noticeRef(), "REGISTERED", "CRA-0001", null, "DEATH", DIED_ON, "registry-link:77");
        assertEquals("MATCHED", r.matchStatus()); assertNull(r.matchReason()); assertEquals(n.noticeId(), r.noticeId()); assertEquals("REGISTERED", r.noticeState());
        var done = svc.detail(c.as(c.steward()), n.noticeId());
        assertEquals("REGISTERED", done.state()); assertTrue(done.officialRegistration()); assertEquals("CRA-0001", done.registrationReference()); assertEquals(1, done.receipts().size()); assertEquals("registry-link:77", done.receipts().getFirst().registryPersonLink());
        assertEquals(done.personLink(), rec.patientLink(), "the person link stays the local opaque link; the registry's link is stored beside it and never merged");
        // A birth notice rejected by the registry, then corrected by a new notice rather than an edit.
        var b = birth(c, "link:baby-1");
        sent(c, b);
        var rej = svc.receive(c.as(c.preparer()), UUID.randomUUID(), b.noticeRef(), "REJECTED", null, "evidence_incomplete", "BIRTH", b.eventDate(), null);
        assertEquals("MATCHED", rej.matchStatus()); assertEquals("REJECTED", svc.detail(c.as(c.steward()), b.noticeId()).state()); assertFalse(svc.detail(c.as(c.steward()), b.noticeId()).officialRegistration());
        var fix = svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", b.eventDate(), "link:baby-1", null, "evidence:birth-2", "mock:registry", b.noticeId());
        assertEquals(b.noticeId(), fix.correctsNoticeId()); assertEquals(fix.noticeId(), svc.detail(c.as(c.steward()), b.noticeId()).supersededBy()); assertEquals(1, adminCount("select count(*) from civil_notice where tenant_id=? and event_type='BIRTH' and corrects_notice_id is null", c.tenant()));
        // Lists show no person link; listing and opening are audited.
        var list = svc.notices(c.as(c.steward()), null);
        assertEquals(3, list.size()); assertTrue(list.stream().anyMatch(x -> x.noticeId().equals(b.noticeId()) && x.superseded())); assertEquals(1, svc.notices(c.as(c.steward()), "REGISTERED").size());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='CIVIL_VIEW' and decision='ALLOW' and resource_ref=?", c.tenant(), n.noticeId().toString()) >= 1);
        // Report: pending and rejected notices, with the superseded one left out; death completeness is suppressed while it is a small count.
        var rep = svc.report(c.as(c.officer()));
        assertEquals(1, rep.registered()); assertEquals(0, rep.pendingRegistration()); assertEquals(0, rep.rejected(), "the rejected notice was corrected"); assertEquals(1, rep.prepared()); assertNull(rep.oldestPendingSeconds(), "no pending notice: no age, not zero");
        assertEquals("SUPPRESSED", rep.deathCompleteness().stream().filter(f -> f.key().equals("CIVIL_DEATHS_REGISTERED")).findFirst().orElseThrow().status()); assertNull(rep.registeredCompletenessPercent());
        assertEquals(0, rep.unmatchedReceipts()); assertEquals("FRESH", rep.freshness());
    }

    @Test void completenessIsReportedFromAggregatesAndMissingIsNeverZero() { // MS-25-T01 (completeness)
        Ctx c = ctx();
        var none = svc.report(c.as(c.steward()));
        assertTrue(none.deathCompleteness().stream().allMatch(f -> f.status().equals("NOT_CONFIGURED") && f.value() == null), "no deaths reported: unknown, not zero");
        assertNull(none.registeredCompletenessPercent()); assertNull(none.sourceWatermark()); assertEquals("NO_DATA", none.freshness());
        for (int i = 0; i < 6; i++) { var r = death(c, true); var n = deathNotice(c, r, "mock:registry"); sent(c, n); svc.receive(c.as(c.preparer()), UUID.randomUUID(), n.noticeRef(), "REGISTERED", "CRA-" + i, null, "DEATH", DIED_ON, null); }
        for (int i = 0; i < 2; i++) { var r = death(c, true); var n = deathNotice(c, r, "mock:registry"); sent(c, n); }
        var rep = svc.report(c.as(c.steward()));
        java.util.function.Function<String, Object[]> fig = k -> rep.deathCompleteness().stream().filter(f -> f.key().equals(k)).map(f -> new Object[] { f.value(), f.status() }).findFirst().orElseThrow();
        assertEquals(8L, fig.apply("CIVIL_DEATHS_REPORTED")[0]); assertEquals(8L, fig.apply("CIVIL_DEATHS_NOTIFIED")[0]); assertEquals(6L, fig.apply("CIVIL_DEATHS_REGISTERED")[0]);
        assertEquals(75.0, rep.registeredCompletenessPercent()); assertEquals(2, rep.pendingRegistration()); assertEquals(6, rep.registered()); assertNotNull(rep.oldestPendingSeconds());
        var r9 = death(c, true); deathNotice(c, r9, "mock:registry");
        var more = svc.report(c.as(c.steward()));
        assertEquals(9L, more.deathCompleteness().stream().filter(f -> f.key().equals("CIVIL_DEATHS_REPORTED")).findFirst().orElseThrow().value(), "a death with only a prepared notice counts as reported, not notified");
        assertEquals(8L, more.deathCompleteness().stream().filter(f -> f.key().equals("CIVIL_DEATHS_NOTIFIED")).findFirst().orElseThrow().value());
    }

    @Test void aNotificationIsNotARegistrationAndNoIdentityIsInvented() { // MS-25-T02
        Ctx c = ctx();
        RecordView rec = death(c, true), uncert = death(c, false);
        UUID lostEp = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,'link:lost-1','http://hl7.org/fhir/sid/icd-10','2019','A41.9','fixture')", c.tenant(), lostEp);
        var lost = mortality.receive(c.as(c.mortalityOfficer()), UUID.randomUUID(), "MR-LOST1", lostEp, UUID.randomUUID(), "LOST_TO_FOLLOW_UP", DIED_AT, "FOLLOW_UP_ATTEMPT_LOG", "evidence:visits", 1);
        // A death notice rests on an established, certified death with the same opaque link and date.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, lost.patientLink(), lost.recordId(), "evidence:x", "mock:registry", null));
        assertEquals(1, denials(c.tenant(), "DEATH_NOT_ESTABLISHED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, uncert.patientLink(), uncert.recordId(), "evidence:x", "mock:registry", null));
        assertEquals(1, denials(c.tenant(), "DEATH_NOT_CERTIFIED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, "link:someone-else", rec.recordId(), "evidence:x", "mock:registry", null), "identity is not guessed or replaced");
        assertEquals(1, denials(c.tenant(), "PERSON_LINK_MISMATCH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON.minusDays(5), rec.patientLink(), rec.recordId(), "evidence:x", "mock:registry", null));
        assertEquals(1, denials(c.tenant(), "EVENT_DATE_MISMATCH"));
        assertThrows(IllegalArgumentException.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, rec.patientLink(), null, "evidence:x", "mock:registry", null));
        assertThrows(IllegalArgumentException.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", DIED_ON, "link:b", rec.recordId(), "evidence:x", "mock:registry", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", LocalDate.now(ZoneOffset.UTC).plusDays(10), "link:b", null, "evidence:x", "mock:registry", null));
        assertEquals(1, denials(c.tenant(), "EVENT_IN_FUTURE"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, "link:x", UUID.randomUUID(), "evidence:x", "mock:registry", null));
        assertEquals(0, adminCount("select count(*) from civil_notice where tenant_id=?", c.tenant()), "every refusal leaves no notice");
        var n = deathNotice(c, rec, "mock:registry");
        assertThrows(FoundationExceptions.Rejected.class, () -> deathNotice(c, rec, "mock:registry"), "one live notice per person and event");
        assertEquals(1, denials(c.tenant(), "NOTICE_ALREADY_EXISTS"));
        // Separation of duties and ordering.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.send(c.as(c.preparer()), n.noticeId(), UUID.randomUUID()), "not validated yet");
        assertEquals(1, denials(c.tenant(), "VALIDATION_REQUIRED"));
        grant(c.tenant(), c.preparer(), "registry_steward", "civil_registration");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.preparer()), n.noticeId(), "issuer:self"), "the preparer cannot validate their own notice");
        assertEquals(1, denials(c.tenant(), "VALIDATOR_IS_PREPARER"));
        // A death taken back by MS-24 can no longer be validated or sent.
        var back = mortality.correctOutcome(c.as(c.mortalityOfficer()), rec.recordId(), UUID.randomUUID(), rec.outcomes().getLast().outcomeId(), "DISCHARGED_ALIVE", DIED_AT, "FACILITY_DISCHARGE_RECORD", "evidence:fix", 2, "entered_in_error");
        assertEquals("DISCHARGED_ALIVE", back.outcome());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.steward()), n.noticeId(), "issuer:facility-1"));
        assertEquals(1, denials(c.tenant(), "DEATH_NO_LONGER_ESTABLISHED"));
        assertEquals("PREPARED", svc.detail(c.as(c.steward()), n.noticeId()).state());
        // Transport: an unknown recipient is refused; a failing one leaves the notice unsent and cannot be turned into a registration.
        var bad = birth(c, "link:baby-9");
        var other = svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", LocalDate.now(ZoneOffset.UTC).minusDays(1), "link:baby-8", null, "evidence:b8", "https://example.invalid/registry", null);
        svc.validate(c.as(c.steward()), other.noticeId(), "issuer:f1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.send(c.as(c.preparer()), other.noticeId(), UUID.randomUUID()));
        assertEquals(1, denials(c.tenant(), "UNKNOWN_RECIPIENT"));
        var failing = svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", LocalDate.now(ZoneOffset.UTC).minusDays(1), "link:baby-7", null, "evidence:b7", "mock:fail", null);
        svc.validate(c.as(c.steward()), failing.noticeId(), "issuer:f1");
        var f1 = svc.send(c.as(c.preparer()), failing.noticeId(), UUID.randomUUID());
        assertEquals("SEND_FAILED", f1.state()); assertEquals(1, f1.attempts()); assertEquals("SEND_FAILED", svc.send(c.as(c.preparer()), failing.noticeId(), UUID.randomUUID()).state()); assertEquals(2, svc.detail(c.as(c.steward()), failing.noticeId()).attempts());
        var cf = svc.receive(c.as(c.preparer()), UUID.randomUUID(), failing.noticeRef(), "REGISTERED", "CRA-X", null, "BIRTH", failing.eventDate(), null);
        assertEquals("CONFLICT", cf.matchStatus()); assertEquals("NOTICE_NOT_SENT", cf.matchReason()); assertEquals("SEND_FAILED", svc.detail(c.as(c.steward()), failing.noticeId()).state(), "a receipt for an unsent notice changes nothing");
        // Receipts: matched only by the reference this system issued.
        var s = sent(c, bad);
        var um = svc.receive(c.as(c.preparer()), UUID.randomUUID(), "CN-NOSUCH", "REGISTERED", "CRA-Y", null, "BIRTH", s.eventDate(), null);
        assertEquals("UNMATCHED", um.matchStatus()); assertEquals("NO_SUCH_NOTICE", um.matchReason()); assertNull(um.noticeId());
        var mm = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-Z", null, "BIRTH", s.eventDate().minusDays(1), null);
        assertEquals("CONFLICT", mm.matchStatus()); assertEquals("EVENT_MISMATCH", mm.matchReason()); assertEquals("SENT", svc.detail(c.as(c.steward()), s.noticeId()).state());
        var kind = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-Z", null, "DEATH", s.eventDate(), null);
        assertEquals("EVENT_MISMATCH", kind.matchReason());
        assertEquals(4, svc.quarantined(c.as(c.steward())).size(), "the unmatched and conflicting receipts are kept for people to resolve");
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", null, null, "BIRTH", s.eventDate(), null), "a registration needs the authority's reference");
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-Q", "oops", "BIRTH", s.eventDate(), null));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REJECTED", "CRA-Q", "bad", "BIRTH", s.eventDate(), null));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "ACCEPTED", "CRA-Q", null, "BIRTH", s.eventDate(), null));
        var ok = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-OK", null, "BIRTH", s.eventDate(), null);
        assertEquals("MATCHED", ok.matchStatus());
        int events = svc.detail(c.as(c.steward()), s.noticeId()).events().size();
        var dup = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-OK", null, "BIRTH", s.eventDate(), null);
        assertEquals("MATCHED", dup.matchStatus()); assertEquals("DUPLICATE_RECEIPT", dup.matchReason()); assertEquals(events, svc.detail(c.as(c.steward()), s.noticeId()).events().size(), "a duplicate adds no event");
        var clash = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REGISTERED", "CRA-OTHER", null, "BIRTH", s.eventDate(), null);
        assertEquals("CONFLICT", clash.matchStatus()); assertEquals("RECEIPT_CONFLICTS_WITH_RECORDED", clash.matchReason()); assertEquals("CRA-OK", svc.detail(c.as(c.steward()), s.noticeId()).registrationReference(), "the recorded reference is never overwritten");
        var late = svc.receive(c.as(c.preparer()), UUID.randomUUID(), s.noticeRef(), "REJECTED", null, "changed_mind", "BIRTH", s.eventDate(), null);
        assertEquals("CONFLICT", late.matchStatus()); assertEquals("REGISTERED", svc.detail(c.as(c.steward()), s.noticeId()).state());
        var rep = svc.report(c.as(c.steward()));
        assertEquals(1, rep.unmatchedReceipts()); assertEquals(5, rep.conflictingReceipts());
        assertThrows(Exception.class, () -> adminSql("update civil_receipt set match_status='MATCHED' where tenant_id=?", c.tenant()), "the evidence tables refuse updates");
        assertThrows(Exception.class, () -> adminSql("delete from civil_notice_event where tenant_id=?", c.tenant()));
        assertNotNull(lost); assertNotNull(back);
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-25-T03
        Ctx a = ctx(), b = ctx();
        RecordView rec = death(a, true);
        UUID nid = UUID.randomUUID(); String nref = ref();
        var n = svc.prepare(a.as(a.preparer()), nid, nref, "DEATH", DIED_ON, rec.patientLink(), rec.recordId(), "evidence:cert-1", "mock:registry", null);
        assertEquals(n, svc.prepare(a.as(a.preparer()), nid, nref, "DEATH", DIED_ON, rec.patientLink(), rec.recordId(), "evidence:cert-1", "mock:registry", null), "prepare replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(a.as(a.preparer()), nid, nref, "DEATH", DIED_ON, rec.patientLink(), rec.recordId(), "evidence:other", "mock:registry", null), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(a.as(a.preparer()), UUID.randomUUID(), nref, "BIRTH", DIED_ON, "link:b", null, "evidence:x", "mock:registry", null), "a reference is never reused");
        var v = svc.validate(a.as(a.steward()), nid, "issuer:f1");
        assertEquals(v, svc.validate(a.as(a.steward()), nid, "issuer:f1"), "validation replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.validate(a.as(a.steward()), nid, "issuer:other"));
        UUID attempt = UUID.randomUUID();
        var s = svc.send(a.as(a.preparer()), nid, attempt);
        assertEquals(s, svc.send(a.as(a.preparer()), nid, attempt), "send replay"); assertEquals(1, s.attempts()); assertEquals(s.attempts(), svc.send(a.as(a.preparer2()), nid, UUID.randomUUID()).attempts(), "an already sent notice is not sent again");
        assertEquals(1, adminCount("select count(*) from civil_notice_attempt where tenant_id=?", a.tenant()));
        var second = svc.prepare(a.as(a.preparer()), UUID.randomUUID(), ref(), "BIRTH", DIED_ON, "link:baby-2", null, "evidence:b2", "mock:registry", null);
        svc.validate(a.as(a.steward()), second.noticeId(), "issuer:f1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.send(a.as(a.preparer()), second.noticeId(), attempt), "the attempt id already belongs to another notice");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.send(a.as(a.preparer()), UUID.randomUUID(), UUID.randomUUID()), "an unknown notice");
        UUID rid = UUID.randomUUID();
        var r = svc.receive(a.as(a.preparer()), rid, nref, "REGISTERED", "CRA-1", null, "DEATH", DIED_ON, null);
        assertEquals(r, svc.receive(a.as(a.preparer()), rid, nref, "REGISTERED", "CRA-1", null, "DEATH", DIED_ON, null), "receipt replay adds nothing"); assertEquals(1, adminCount("select count(*) from civil_receipt where tenant_id=?", a.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.preparer()), rid, nref, "REGISTERED", "CRA-2", null, "DEATH", DIED_ON, null), "same receipt id, different content");
        // Roles: nothing is implied.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.prepare(a.as(a.steward()), UUID.randomUUID(), ref(), "BIRTH", DIED_ON, "link:b", null, "evidence:x", "mock:registry", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.validate(a.as(a.preparer2()), nid, "issuer:f1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.send(a.as(a.steward()), nid, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(a.as(a.steward()), UUID.randomUUID(), nref, "REGISTERED", "CRA-9", null, "DEATH", DIED_ON, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(a.as(a.certifier()), nid), "a death certifier does not read civil notices");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(a.as(a.outsider()), nid));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.notices(a.as(a.outsider()), null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.quarantined(a.as(a.outsider())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.outsider())));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 7, "every denial is audited");
        // Tenant isolation.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(principal(b.tenant(), a.steward()), nid));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.steward()), nid));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.validate(b.as(b.steward()), nid, "issuer:f1"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.prepare(b.as(b.preparer()), UUID.randomUUID(), ref(), "DEATH", DIED_ON, rec.patientLink(), rec.recordId(), "evidence:x", "mock:registry", null), "a death record of another tenant");
        var stray = svc.receive(b.as(b.preparer()), UUID.randomUUID(), nref, "REGISTERED", "CRA-B", null, "DEATH", DIED_ON, null);
        assertEquals("UNMATCHED", stray.matchStatus(), "a notice reference of another tenant matches nothing");
        assertEquals("REGISTERED", svc.detail(a.as(a.steward()), nid).state()); assertEquals("CRA-1", svc.detail(a.as(a.steward()), nid).registrationReference());
        assertEquals(2, svc.notices(a.as(a.steward()), null).size()); assertEquals(0, svc.notices(b.as(b.steward()), null).size()); assertEquals(1, svc.quarantined(b.as(b.steward())).size()); assertEquals(0, svc.quarantined(a.as(a.steward())).size());
    }

    @Test void staleDeathDateConcurrentReceiptsAndReferenceLength() { // Codex review findings
        Ctx c = ctx();
        RecordView rec = death(c, true);
        var n = deathNotice(c, rec, "mock:registry");
        mortality.correctOutcome(c.as(c.mortalityOfficer()), rec.recordId(), UUID.randomUUID(), rec.outcomes().getLast().outcomeId(), "DIED", DIED_AT.minus(3, ChronoUnit.DAYS), "FACILITY_DEATH_RECORD", "evidence:fix", 2, "entered_in_error");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.steward()), n.noticeId(), "issuer:facility-1"), "a notice with a superseded death date is stale");
        assertEquals(1, denials(c.tenant(), "EVENT_DATE_MISMATCH"));
        var b = sent(c, birth(c, "link:race-1"));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.preparer()), UUID.randomUUID(), b.noticeRef(), "REGISTERED", "R".repeat(121), null, "BIRTH", b.eventDate(), null));
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            var f1 = ex.submit(() -> { go.await(); return svc.receive(c.as(c.preparer()), UUID.randomUUID(), b.noticeRef(), "REGISTERED", "CRA-RACE-1", null, "BIRTH", b.eventDate(), null); });
            var f2 = ex.submit(() -> { go.await(); return svc.receive(c.as(c.preparer2()), UUID.randomUUID(), b.noticeRef(), "REJECTED", null, "evidence_incomplete", "BIRTH", b.eventDate(), null); });
            go.countDown();
            var r1 = f1.get(60, java.util.concurrent.TimeUnit.SECONDS); var r2 = f2.get(60, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(1, (r1.matchStatus().equals("MATCHED") ? 1 : 0) + (r2.matchStatus().equals("MATCHED") ? 1 : 0), "exactly one receipt applies; the other is a conflict");
        } catch (Exception e) { throw new AssertionError(e); } finally { ex.shutdownNow(); }
        assertEquals(1, adminCount("select count(*) from civil_notice_event where tenant_id=? and notice_id=? and state in ('REGISTERED','REJECTED')", c.tenant(), b.noticeId()));
    }

    private UUID activeFacility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'CM-SYN','rep:syn','fixture')",
            t, f, "SYN-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }

    @Test void aFacilityScopedLiaisonPreparesSendsAndSeesOnlyTheirFacilityNotices() { // MS-25 facility scope
        Ctx c = ctx();
        UUID mine = activeFacility(c.tenant()), other = activeFacility(c.tenant());
        String local = subject("cvl");
        grant(c.tenant(), local, "civil_liaison", "civil_registration", "facility:" + mine);
        LocalDate born = LocalDate.now(ZoneOffset.UTC).minusDays(2);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(local), UUID.randomUUID(), ref(), "BIRTH", born, "link:sc-0", null, "evidence:b", "mock:registry", null), "a facility-scoped liaison must name one of their facilities");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(local), UUID.randomUUID(), ref(), "BIRTH", born, "link:sc-0", null, "evidence:b", "mock:registry", null, other));
        UUID ownId = UUID.randomUUID(); String ownRef = ref();
        var own = svc.prepare(c.as(local), ownId, ownRef, "BIRTH", born, "link:sc-1", null, "evidence:b", "mock:registry", null, mine);
        assertEquals(own.noticeId(), svc.prepare(c.as(local), ownId, ownRef, "BIRTH", born, "link:sc-1", null, "evidence:b", "mock:registry", null, mine).noticeId(), "an in-scope replay is idempotent");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(c.as(c.preparer()), ownId, ownRef, "BIRTH", born, "link:sc-1", null, "evidence:b", "mock:registry", null, other), "a replay naming another facility is a conflict");
        String narrowed = subject("cvn"); // same request replayed by a liaison whose access covers only the other facility
        grant(c.tenant(), narrowed, "civil_liaison", "civil_registration", "facility:" + other);
        assertThrows(FoundationExceptions.Missing.class, () -> svc.prepare(c.as(narrowed), ownId, ownRef, "BIRTH", born, "link:sc-1", null, "evidence:b", "mock:registry", null, mine), "a replay never reads back a notice outside the caller's facilities");
        var theirs = svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", born, "link:sc-2", null, "evidence:b", "mock:registry", null, other);
        var plain = birth(c, "link:sc-3");
        assertEquals(java.util.List.of(own.noticeId()), svc.notices(c.as(local), null).stream().map(Summary::noticeId).toList());
        assertEquals(3, svc.notices(c.as(c.steward()), null).size(), "a tenant-wide grant is unrestricted");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), theirs.noticeId()));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "CIVIL_ACCESS") >= 1, "a cross-facility read is refused and audited: CIVIL_ACCESS");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), plain.noticeId()), "a notice without a facility is tenant-only");
        svc.validate(c.as(c.steward()), own.noticeId(), "issuer:facility-1"); svc.validate(c.as(c.steward()), theirs.noticeId(), "issuer:facility-1");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.send(c.as(local), theirs.noticeId(), UUID.randomUUID()));
        assertEquals("SENT", svc.send(c.as(local), own.noticeId(), UUID.randomUUID()).state());
        var rep = svc.report(c.as(local));
        assertEquals(1, rep.pendingRegistration());
        assertTrue(rep.deathCompleteness().stream().allMatch(f -> f.value() == null) && rep.registeredCompletenessPercent() == null, "death completeness is tenant-wide: withheld from a facility-scoped report, never zero");
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,2,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date-1,'CM-SYN','rep:syn','fixture')",
            c.tenant(), other, "SYN-" + other.toString().substring(0, 8)); // activated, but its latest licence has expired: not eligible
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.preparer()), UUID.randomUUID(), ref(), "BIRTH", born, "link:sc-4", null, "evidence:b", "mock:registry", null, other));
        assertEquals(1, denials(c.tenant(), "FACILITY_NOT_ACTIVE"));
    }

    @Test void stateFilterFindsAnOlderMatchingNoticeBeyondTheListCap() { // list cap applied after the filter
        Ctx c = ctx();
        var old = birth(c, "link:baby-old");
        svc.validate(c.as(c.steward()), old.noticeId(), "issuer:facility-1");
        for (int i = 0; i < 305; i++)
            adminSql("insert into civil_notice(tenant_id,notice_id,notice_ref,event_type,event_date,person_link,evidence_ref,recipient_ref,prepared_by,created_at) values (?,?,?,'BIRTH',current_date-3,?,'evidence:x','mock:registry','fixture',clock_timestamp()+interval '1 minute')",
                c.tenant(), UUID.randomUUID(), "CAP-" + i + "-" + UUID.randomUUID().toString().substring(0, 6), "link:cap-" + i);
        var validated = svc.notices(c.as(c.steward()), "VALIDATED");
        assertEquals(1, validated.size()); assertEquals(old.noticeId(), validated.getFirst().noticeId());
        var first = svc.noticesPage(c.as(c.steward()), null, null, null);
        assertEquals(200, first.items().size()); assertNotNull(first.nextCursor(), "the page is 200 and says there is more");
        assertEquals(306, svc.notices(c.as(c.steward()), null).size(), "the array method walks every page");
        assertEquals(305, svc.notices(c.as(c.steward()), "PREPARED").size(), "the filtered list is complete after filtering");
        var filteredFirst = svc.noticesPage(c.as(c.steward()), "PREPARED", null, 50);
        assertTrue(filteredFirst.items().size() >= 50 && filteredFirst.nextCursor() != null);
    }
}
