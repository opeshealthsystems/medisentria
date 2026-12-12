package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.LaboratoryService.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-09-T01..T03 against PostgreSQL. The episode is a privileged fixture standing in for MS-05 flows. Synthetic data only. */
class LaboratoryServiceIntegrationTest extends FoundationTestBase {
    @Autowired LaboratoryService svc;
    static final String SYSTEM = "https://synthetic.example/lab-tests", PURPOSE = "laboratory_surveillance";

    private record Ctx(UUID tenant, String officer, String verifier, String reviewer, String other) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("off"), subject("ver"), subject("rev"), subject("oth"));
        grant(t, c.officer(), "surveillance_officer", PURPOSE); grant(t, c.verifier(), "lab_verifier", PURPOSE); grant(t, c.reviewer(), "government_reviewer", PURPOSE); grant(t, c.other(), "lab_verifier", PURPOSE);
        return c;
    }
    private UUID episode(Ctx c) {
        UUID e = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019','B50','fixture')", c.tenant(), e, "link:" + e);
        return e;
    }
    private ReceiveCommand cmd(String specimen, String interp, String kind, int version) {
        return new ReceiveCommand(UUID.randomUUID(), specimen, "MAL-RDT", SYSTEM, "RDT", interp.equals("POSITIVE") ? "positive" : "negative", interp, kind, version);
    }
    private UUID denominator(Ctx c, int tests, String period) {
        UUID d = UUID.randomUUID(); svc.proposeDenominator(c.as(c.officer()), d, "MAL-RDT", period, tests, "basis:lab-register");
        svc.decideDenominator(c.as(c.reviewer()), d, "APPROVE", "approval:den"); return d;
    }
    private String period() { return java.time.YearMonth.now(java.time.ZoneOffset.UTC).toString(); }

    @Test void receivedResultIsVerifiedByAnotherPersonLinkedToAnEpisodeAndCountedInPositivity() { // MS-09-T01
        Ctx c = ctx(); UUID ep = episode(c);
        var r = svc.receive(c.as(c.officer()), cmd("spec:001", "POSITIVE", "FINAL", 1));
        assertEquals("UNVERIFIED", r.state()); assertFalse(r.effective()); assertFalse(r.confirmsCase());
        assertNull(svc.report(c.as(c.officer()), null).rows().stream().filter(x -> x.verifiedEffective() > 0).findFirst().orElse(null), "an unverified result is not counted");
        var v = svc.verify(c.as(c.verifier()), r.resultId(), "VERIFY", null);
        assertEquals("VERIFIED", v.state()); assertTrue(v.effective()); assertTrue(v.confirmsCase()); assertEquals(c.verifier(), v.verifiedBy()); assertNotNull(v.verifiedAt());
        var l = svc.link(c.as(c.officer()), r.resultId(), ep);
        assertEquals(ep, l.episodeId()); assertTrue(l.linkStillConfirms());
        var neg = svc.receive(c.as(c.officer()), cmd("spec:002", "NEGATIVE", "FINAL", 1)); svc.verify(c.as(c.verifier()), neg.resultId(), "VERIFY", null);
        var before = svc.report(c.as(c.reviewer()), null).rows().getFirst();
        assertEquals(2, before.verifiedEffective()); assertEquals(1, before.positive()); assertNull(before.positivityPercent(), "no approved denominator: no figure, not zero"); assertEquals("DENOMINATOR_NOT_APPROVED", before.note());
        denominator(c, 10, period());
        var row = svc.report(c.as(c.reviewer()), null).rows().getFirst();
        assertEquals("10.0", row.positivityPercent().toPlainString()); assertEquals(10, row.denominator()); assertEquals("APPROVED_DENOMINATOR", row.note());
        assertEquals(2, svc.results(c.as(c.verifier())).size()); assertEquals(1, svc.denominators(c.as(c.verifier())).size());
    }

    @Test void unverifiedResultsCannotConfirmAndAVerifiedAmendedNegativeInvalidatesTheEarlierPositive() { // MS-09-T02
        Ctx c = ctx(); UUID ep = episode(c);
        var r = svc.receive(c.as(c.officer()), cmd("spec:100", "POSITIVE", "FINAL", 1));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.link(c.as(c.officer()), r.resultId(), ep), "an unverified result cannot confirm a case");
        assertEquals(1, denials(c.tenant(), "UNVERIFIED_RESULT_CANNOT_CONFIRM"));
        String both = subject("both"); grant(c.tenant(), both, "surveillance_officer", PURPOSE); grant(c.tenant(), both, "lab_verifier", PURPOSE);
        var mine = svc.receive(c.as(both), cmd("spec:101", "POSITIVE", "FINAL", 1));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(both), mine.resultId(), "VERIFY", null), "the receiver cannot verify their own result");
        assertEquals(1, denials(c.tenant(), "SELF_VERIFICATION"));
        assertThrows(IllegalArgumentException.class, () -> svc.verify(c.as(c.verifier()), mine.resultId(), "REJECT", null), "rejection needs a reason");
        assertEquals("REJECTED", svc.verify(c.as(c.verifier()), mine.resultId(), "REJECT", "SPECIMEN_MISMATCH").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.link(c.as(c.officer()), mine.resultId(), ep), "a rejected result cannot confirm either");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.verify(c.as(c.verifier()), mine.resultId(), "VERIFY", null));
        svc.verify(c.as(c.verifier()), r.resultId(), "VERIFY", null); svc.link(c.as(c.officer()), r.resultId(), ep);
        denominator(c, 4, period());
        assertEquals("25.0", svc.report(c.as(c.reviewer()), null).rows().getFirst().positivityPercent().toPlainString());
        var amend = svc.receive(c.as(c.officer()), cmd("spec:100", "NEGATIVE", "AMENDED", 2));
        assertTrue(svc.detail(c.as(c.verifier()), r.resultId()).effective(), "until the amendment is verified the earlier verified result stays effective");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.link(c.as(c.officer()), amend.resultId(), ep), "the unverified amendment cannot be linked");
        svc.verify(c.as(c.verifier()), amend.resultId(), "VERIFY", null);
        var old = svc.detail(c.as(c.verifier()), r.resultId());
        assertEquals("SUPERSEDED", old.state()); assertFalse(old.effective()); assertFalse(old.confirmsCase()); assertFalse(old.linkStillConfirms(), "the episode link no longer confirms the case"); assertEquals(2, old.supersededByVersion());
        assertTrue(svc.detail(c.as(c.verifier()), amend.resultId()).effective());
        var row = svc.report(c.as(c.reviewer()), null).rows().getFirst();
        assertEquals(0, row.positive()); assertEquals(1, row.negative()); assertEquals("0.0", row.positivityPercent().toPlainString()); assertEquals(1, row.corrected());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.link(c.as(c.officer()), svc.receive(c.as(c.officer()), cmd("spec:102", "POSITIVE", "FINAL", 1)).resultId(), ep));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.officer()), cmd("spec:100", "POSITIVE", "AMENDED", 2)), "a source version that is not newer is refused");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.officer()), cmd("spec:100", "POSITIVE", "FINAL", 3)), "a second FINAL is refused");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.officer()), cmd("spec:new", "POSITIVE", "AMENDED", 2)), "nothing to amend");
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.officer()), new ReceiveCommand(UUID.randomUUID(), "spec:bad", "MAL-RDT", "not a uri", "RDT", "x", "POSITIVE", "FINAL", 1)));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.officer()), new ReceiveCommand(UUID.randomUUID(), "spec:bad", "MAL-RDT", SYSTEM, "RDT", "x", "MAYBE", "FINAL", 1)));
        String own = subject("own"); grant(c.tenant(), own, "surveillance_officer", PURPOSE); grant(c.tenant(), own, "government_reviewer", PURPOSE);
        UUID d2 = UUID.randomUUID(); svc.proposeDenominator(c.as(own), d2, "MAL-RDT", "2020-01", 1, "basis:x");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideDenominator(c.as(own), d2, "APPROVE", "approval:self"), "nobody approves their own denominator");
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_DENOMINATOR"));
        assertThrows(IllegalStateException.class, () -> adminSql("update lab_result set interpretation='NEGATIVE' where tenant_id=?", c.tenant()), "evidence is append-only");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-09-T03
        Ctx a = ctx(), b = ctx(); UUID epA = episode(a);
        var cmd = cmd("spec:200", "POSITIVE", "FINAL", 1);
        var r = svc.receive(a.as(a.officer()), cmd);
        assertEquals(r, svc.receive(a.as(a.officer()), cmd), "same id and content: replay returns the stored result");
        assertEquals(1, adminCount("select count(*) from lab_result where tenant_id=?", a.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.officer()), new ReceiveCommand(cmd.resultId(), "spec:200", "MAL-RDT", SYSTEM, "RDT", "positive", "NEGATIVE", "FINAL", 1)), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.officer()), cmd("spec:200", "POSITIVE", "AMENDED", 1)), "same specimen, test and version under another id");
        var v = svc.verify(a.as(a.verifier()), r.resultId(), "VERIFY", null);
        assertEquals(v, svc.verify(a.as(a.other()), r.resultId(), "VERIFY", null), "a repeated verification is a replay");
        assertEquals(1, adminCount("select count(*) from lab_result_event where tenant_id=?", a.tenant()));
        var l = svc.link(a.as(a.officer()), r.resultId(), epA);
        assertEquals(l, svc.link(a.as(a.officer()), r.resultId(), epA));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.link(a.as(a.officer()), r.resultId(), episode(a)), "already linked to another episode");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.verifier()), r.resultId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.verify(b.as(b.verifier()), r.resultId(), "VERIFY", null));
        var rb = svc.receive(b.as(b.officer()), cmd("spec:200", "NEGATIVE", "FINAL", 1));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.link(b.as(b.officer()), rb.resultId(), epA), "another tenant's episode is not usable");
        assertEquals(1, svc.results(b.as(b.verifier())).size()); assertTrue(svc.denominators(b.as(b.verifier())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(a.as(a.verifier()), cmd("spec:201", "POSITIVE", "FINAL", 1)), "a verifier does not receive");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(a.as(a.officer()), rb.resultId(), "VERIFY", null), "a surveillance officer does not verify");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(principal(a.tenant(), a.verifier(), false), r.resultId(), "VERIFY", null), "verification needs MFA");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.link(a.as(a.verifier()), r.resultId(), epA));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideDenominator(a.as(a.officer()), UUID.randomUUID(), "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.results(a.as(subject("none"))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(subject("none")), null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        UUID d = UUID.randomUUID(); var dv = svc.proposeDenominator(a.as(a.officer()), d, "MAL-RDT", "2026-03", 50, "basis:x");
        assertEquals(dv, svc.proposeDenominator(a.as(a.officer()), d, "MAL-RDT", "2026-03", 50, "basis:x"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeDenominator(a.as(a.officer()), d, "MAL-RDT", "2026-03", 51, "basis:x"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeDenominator(a.as(a.officer()), UUID.randomUUID(), "MAL-RDT", "2026-03", 50, "basis:x"), "one denominator per test and period");
    }

    @Test void testCodesMustBelongToTheActivePublishedReleaseOfTheirSystem() { // MS-09-T03 (code-list validation gap)
        Ctx c = ctx();
        UUID rel = UUID.randomUUID();
        adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'1','national','synthetic',repeat('a',64),'fixture')", c.tenant(), rel, SYSTEM);
        adminSql("insert into terminology_code(tenant_id,release_id,code,language,display) values (?,?,'MAL-RDT','en','Malaria RDT')", c.tenant(), rel);
        adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','approval:t',repeat('a',64),'fixture')", c.tenant(), SYSTEM, rel);
        assertEquals("MAL-RDT", svc.receive(c.as(c.officer()), cmd("spec:900", "POSITIVE", "FINAL", 1)).testCode(), "a published code is accepted");
        var unknown = new ReceiveCommand(UUID.randomUUID(), "spec:901", "MAL-XYZ", SYSTEM, "RDT", "positive", "POSITIVE", "FINAL", 1);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.officer()), unknown));
        assertEquals(1, denials(c.tenant(), "CODE_NOT_IN_PUBLISHED_RELEASE"));
    }
}
