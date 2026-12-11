package com.opeshealth.medisentria.patients;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.patients.PatientIdentityService.*;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-05-T01..T03 against PostgreSQL. All people, identifiers and namespaces are synthetic. */
class PatientIdentityIntegrationTest extends FoundationTestBase {
    @Autowired PatientIdentityService svc;

    private record Ctx(UUID tenant, String reg, String st1, String st2, String privacy) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("reg"), subject("st1"), subject("st2"), subject("prv"));
        grant(t, c.reg(), "registration_officer", "patient_identity"); grant(t, c.st1(), "identity_steward", "patient_identity");
        grant(t, c.st2(), "identity_steward", "patient_identity"); grant(t, c.privacy(), "privacy_officer", "patient_identity");
        return c;
    }
    private static RegisterCommand cmd(UUID id, String ns, String ref, String idValue, String family, String given, LocalDate dob, String gender, String phone) {
        return new RegisterCommand(id, ns, ref, "syn-nid", idValue, family, given, dob, gender, phone);
    }
    private Registration reg(Ctx c, String ns, String ref, String idValue, String family, String given, LocalDate dob) {
        return svc.register(c.as(c.reg()), cmd(UUID.randomUUID(), ns, ref, idValue, family, given, dob, "female", "+237600000001"));
    }
    private static final LocalDate DOB = LocalDate.of(1990, 4, 12);

    @Test void searchReviewLinkMergeThenUnmergeWithCorrectionsAndReport() { // CORE-05-T01
        Ctx c = ctx();
        Registration a = reg(c, "clinic.alpha", "A-001", "NID-SYN-1", "Synthea", "Mireille", DOB);
        assertEquals("NEW_SOURCE_RECORD", a.outcome()); assertEquals("UNMATCHED", a.record().status()); assertEquals(1, a.record().linkVersion());
        Registration b = reg(c, "clinic.beta", "B-077", "NID-SYN-1", "Syntea", "Mireille", DOB);
        assertEquals("POSSIBLE_DUPLICATE", b.outcome()); assertEquals(1, b.candidates().size());
        CandidateView k = b.candidates().getFirst();
        assertEquals("healthcore-mpi:FellegiSunterMatcher", k.matcherRef()); assertTrue(k.score() >= 0.68); assertTrue(k.matchEvidence().contains("identifier=SAME"));
        assertEquals("OPEN", k.state()); assertEquals("REVIEW", b.record().status());
        assertNotEquals(a.record().linkId(), b.record().linkId(), "registration never merges");
        // Exact issuer identifier search.
        var found = svc.search(c.as(c.reg()), "syn-nid", "NID-SYN-1");
        assertEquals(2, found.items().size()); assertTrue(svc.search(c.as(c.reg()), "syn-nid", "NID-SYN-").items().isEmpty(), "exact only");
        assertEquals(2, svc.list(c.as(c.st1()), "REVIEW", null, null, null, null).items().size());
        // Steward proposes, a different steward approves.
        UUID ch = UUID.randomUUID();
        ChangeView prop = svc.proposeMerge(c.as(c.st1()), ch, k.candidateId(), a.record().recordId(), 1, 1, "same_person_documents", "evidence:card-scan-1");
        assertEquals("PROPOSED", prop.state());
        assertNotEquals(a.record().linkId(), svc.detail(c.as(c.st1()), b.record().recordId()).record().linkId(), "a proposal changes nothing");
        ChangeView ok = svc.decide(c.as(c.st2()), ch, "APPROVED", "verified");
        assertEquals("APPROVED", ok.state()); assertEquals(c.st2(), ok.decidedBy());
        Detail d = svc.detail(c.as(c.reg()), b.record().recordId());
        assertEquals(a.record().linkId(), d.record().linkId()); assertEquals(2, d.linkMembers().size()); assertEquals("LINKED", d.record().status()); assertEquals(2, d.record().linkVersion());
        assertEquals("MERGED", d.candidates().getFirst().state()); assertEquals(1, d.corrections().size()); assertEquals("RECORDED_NOT_SENT", d.corrections().getFirst().state());
        // Split repair against the current version.
        UUID un = UUID.randomUUID();
        svc.proposeUnmerge(c.as(c.st2()), un, b.record().recordId(), 2, "wrong_person", "evidence:complaint-7");
        assertEquals("APPROVED", svc.decide(c.as(c.st1()), un, "APPROVED", "verified").state());
        Detail after = svc.detail(c.as(c.reg()), b.record().recordId());
        assertNotEquals(a.record().linkId(), after.record().linkId()); assertEquals(1, after.linkMembers().size()); assertEquals("UNMATCHED", after.record().status());
        assertEquals(3, svc.detail(c.as(c.reg()), a.record().recordId()).record().linkVersion(), "the split bumps the source link version");
        assertEquals("MERGED", after.candidates().getFirst().state(), "a merged candidate is not reopened by a split");
        Report r = svc.report(c.as(c.st1()));
        assertEquals(2, r.sourceRecords()); assertEquals(2, r.links()); assertEquals(2, r.unmatchedSources()); assertEquals(0, r.openCandidates());
        assertEquals(1, r.mergesApproved()); assertEquals(1, r.unmergesApproved()); assertEquals(2, r.correctionsRecorded()); assertEquals(50.0, r.duplicateCandidatePercent());
        assertEquals(2, r.byNamespace().size());
    }

    @Test void noAutomaticMergeSeparationVersionedRepairsAndPermittedNationalLinkOnly() { // CORE-05-T02
        Ctx c = ctx();
        Registration a = reg(c, "clinic.alpha", "A-1", "NID-SYN-20", "Kamdem", "Brice", DOB);
        Registration b = reg(c, "clinic.alpha", "A-2", "NID-SYN-21", "Kamdem", "Brice", DOB);
        CandidateView k = b.candidates().getFirst();
        assertEquals("AUTO_MATCH", k.classification(), "even a high score only produces a candidate");
        assertNotEquals(svc.detail(c.as(c.reg()), a.record().recordId()).record().linkId(), svc.detail(c.as(c.reg()), b.record().recordId()).record().linkId());
        assertEquals(0, adminCount("select count(*) from mpi_change where tenant_id=?", c.tenant()));
        // The proposer never approves their own change; step-up is required to decide.
        UUID ch = UUID.randomUUID();
        svc.proposeMerge(c.as(c.st1()), ch, k.candidateId(), a.record().recordId(), 1, 1, "same_person", "evidence:e1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.st1()), ch, "APPROVED", "verified"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.st2(), false), ch, "APPROVED", "verified"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeMerge(c.as(c.st2()), UUID.randomUUID(), k.candidateId(), a.record().recordId(), 1, 1, "same_person", "evidence:e2"), "one pending change per link");
        // Versioned repairs: a stale version is refused and the prior state is kept.
        Registration x = reg(c, "clinic.gamma", "G-1", "NID-SYN-30", "Ngono", "Alice", LocalDate.of(1985, 1, 3));
        Registration y = reg(c, "clinic.gamma", "G-2", "NID-SYN-31", "Ngono", "Alice", LocalDate.of(1985, 1, 3));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeMerge(c.as(c.st1()), UUID.randomUUID(), y.candidates().getFirst().candidateId(), x.record().recordId(), 2, 1, "same_person", "evidence:e3"));
        UUID m2 = UUID.randomUUID();
        svc.proposeMerge(c.as(c.st1()), m2, y.candidates().getFirst().candidateId(), x.record().recordId(), 1, 1, "same_person", "evidence:e3");
        // Another approved change moves the survivor link first: approving the stale proposal fails.
        UUID fakeChange = UUID.randomUUID();
        adminSql("insert into mpi_change(tenant_id,change_id,kind,target_link,other_link,record_id,target_version,reason_code,evidence_ref,proposed_by) values (?,?,'UNMERGE',?,?,?,1,'fixture','fixture','fixture')",
            c.tenant(), fakeChange, x.record().linkId(), UUID.randomUUID(), x.record().recordId());
        adminSql("insert into mpi_change_decision(tenant_id,change_id,decision,reason_code,actor) values (?,?,'APPROVED','fixture','fixture')", c.tenant(), fakeChange);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.st2()), m2, "APPROVED", "verified"));
        assertEquals("PROPOSED", svc.detail(c.as(c.st1()), y.record().recordId()).changes().stream().filter(v -> v.changeId().equals(m2)).findFirst().orElseThrow().state());
        // Nothing to split in a single-record link; a dismissed candidate cannot be merged.
        Registration solo = reg(c, "clinic.delta", "D-1", "NID-SYN-40", "Tchoupo", "Elise", LocalDate.of(2001, 2, 2));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeUnmerge(c.as(c.st1()), UUID.randomUUID(), solo.record().recordId(), 1, "wrong_person", "evidence:e4"));
        assertEquals(1, denials(c.tenant(), "NOTHING_TO_SPLIT"));
        Registration p1 = reg(c, "clinic.eps", "E-1", "NID-SYN-50", "Fotso", "Paul", LocalDate.of(1970, 5, 5));
        Registration p2 = reg(c, "clinic.eps", "E-2", "NID-SYN-51", "Fotso", "Paul", LocalDate.of(1970, 5, 5));
        UUID kd = p2.candidates().getFirst().candidateId();
        assertEquals("DISMISSED", svc.dismiss(c.as(c.st1()), kd, "twins").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeMerge(c.as(c.st1()), UUID.randomUUID(), kd, p1.record().recordId(), 1, 1, "same_person", "evidence:e5"));
        assertEquals(1, denials(c.tenant(), "CANDIDATE_NOT_OPEN"));
        // National pseudonymous link only where permitted, and never a raw identifier.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.nationalLink(c.as(c.st1()), solo.record().recordId(), "psn:abcdef1234"));
        assertEquals(1, denials(c.tenant(), "NATIONAL_LINK_NOT_PERMITTED"));
        assertThrows(IllegalArgumentException.class, () -> svc.nationalLink(c.as(c.st1()), solo.record().recordId(), "NID-SYN-40"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.permit(c.as(c.st1()), UUID.randomUUID(), "clinic.delta", "permit:dpa-1"), "only the privacy officer permits");
        svc.permit(c.as(c.privacy()), UUID.randomUUID(), "clinic.delta", "permit:dpa-1");
        assertTrue(svc.nationalLink(c.as(c.st1()), solo.record().recordId(), "psn:abcdef1234").nationalLinked());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.nationalLink(c.as(c.st1()), solo.record().recordId(), "psn:zzzzzz9999"));
        assertEquals(0, adminCount("select count(*) from mpi_correction where tenant_id=?", c.tenant()), "no side effect from refused actions");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-05-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        RegisterCommand rc = cmd(id, "clinic.alpha", "A-500", "NID-SYN-500", "Essomba", "Luc", DOB, "male", null);
        Registration first = svc.register(a.as(a.reg()), rc);
        assertEquals(first.record(), svc.register(a.as(a.reg()), rc).record(), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(a.as(a.reg()), cmd(id, "clinic.alpha", "A-500", "NID-SYN-500", "Essomba", "Lucien", DOB, "male", null)));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(a.as(a.reg()), cmd(UUID.randomUUID(), "clinic.alpha", "A-500", "NID-SYN-501", "Other", "Person", DOB, "male", null)), "one record per source reference");
        assertThrows(IllegalArgumentException.class, () -> svc.register(a.as(a.reg()), cmd(UUID.randomUUID(), "clinic.alpha", "A-501", "NID SYN", "X", "Y", DOB, "male", null)));
        assertThrows(IllegalArgumentException.class, () -> svc.register(a.as(a.reg()), cmd(UUID.randomUUID(), "clinic.alpha", "A-502", "NID-SYN-502", "X", "Y", LocalDate.now().plusDays(3), "male", null)));
        Registration dup = svc.register(a.as(a.reg()), cmd(UUID.randomUUID(), "clinic.beta", "B-500", "NID-SYN-500", "Essomba", "Luc", DOB, "male", null));
        UUID k = dup.candidates().getFirst().candidateId(), ch = UUID.randomUUID();
        ChangeView p = svc.proposeMerge(a.as(a.st1()), ch, k, id, 1, 1, "same_person", "evidence:r1");
        assertEquals(p, svc.proposeMerge(a.as(a.st1()), ch, k, id, 1, 1, "same_person", "evidence:r1"), "proposal replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeMerge(a.as(a.st1()), ch, k, id, 1, 1, "same_person", "evidence:other"));
        ChangeView ok = svc.decide(a.as(a.st2()), ch, "APPROVED", "verified");
        assertEquals(ok, svc.decide(a.as(a.st2()), ch, "APPROVED", "verified"), "decision replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(a.as(a.st2()), ch, "REJECTED", "verified"));
        assertEquals(1, adminCount("select count(*) from mpi_correction where tenant_id=?", a.tenant()), "replays add nothing");
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.register(a.as(a.st1()), cmd(UUID.randomUUID(), "clinic.alpha", "A-9", "NID-SYN-9", "X", "Y", DOB, "male", null)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeMerge(a.as(a.reg()), UUID.randomUUID(), k, id, 2, 2, "same_person", "evidence:r1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dismiss(a.as(a.reg()), k, "twins"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(a.as(a.reg()), ch, "APPROVED", "x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none")), null, null, null, null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.search(a.as(subject("none")), "syn-nid", "NID-SYN-500"));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 6);
        // Tenant isolation: same local identifiers in a second tenant never meet the first.
        Registration other = svc.register(b.as(b.reg()), cmd(UUID.randomUUID(), "clinic.alpha", "A-500", "NID-SYN-500", "Essomba", "Luc", DOB, "male", null));
        assertEquals("NEW_SOURCE_RECORD", other.outcome());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reg()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.st2()), ch, "APPROVED", "verified"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.dismiss(b.as(b.st1()), k, "twins"));
        assertEquals(1, svc.search(b.as(b.reg()), "syn-nid", "NID-SYN-500").items().size());
        assertEquals(1, svc.report(b.as(b.st1())).sourceRecords());
        Ctx empty = ctx(); assertNull(svc.report(empty.as(empty.st1())).duplicateCandidatePercent(), "no records means no rate");
        // Cursor pagination.
        var page = svc.list(a.as(a.reg()), null, null, null, null, 1);
        assertEquals(1, page.items().size()); assertNotNull(page.nextCursor());
        var page2 = svc.list(a.as(a.reg()), null, null, null, page.nextCursor(), 1);
        assertNotEquals(page.items().getFirst().recordId(), page2.items().getFirst().recordId());
    }
}
