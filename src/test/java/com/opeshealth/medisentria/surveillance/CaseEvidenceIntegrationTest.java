package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.CaseEvidenceService.*;
import com.opeshealth.medisentria.surveillance.CaseSuggestionService.*;
import com.opeshealth.medisentria.surveillance.LaboratoryService.ReceiveCommand;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-03/MS-05: a case's evidence against the laboratory results held here, and suggested case signals. Synthetic data only. */
class CaseEvidenceIntegrationTest extends FoundationTestBase {
    @Autowired CaseEvidenceService evidence;
    @Autowired CaseSuggestionService suggestions;
    @Autowired LaboratoryService lab;
    @Autowired SurveillanceService surveillance;
    static final String TESTS = "https://synthetic.example/lab-tests", DS = "disease_surveillance", LS = "laboratory_surveillance";

    /** officer: cases only, everywhere. both: cases and results. local: cases of facility f1 only. */
    private record Ctx(UUID t, UUID f1, UUID f2, String gov1, String gov2, String officer, String both, String district, String local, String verifier) {
        Principal as(String who) { return at(who, f1); }
        Principal at(String who, UUID facility) { Instant n = Instant.now(); return new Principal(new Scope(t, facility, who), "jti-" + UUID.randomUUID(), n.minusSeconds(5), n, Set.of("pwd", "mfa"), null); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, UUID.randomUUID(), UUID.randomUUID(), subject("gv1"), subject("gv2"), subject("off"), subject("bth"), subject("dis"), subject("loc"), subject("ver"));
        for (String g : List.of(c.gov1, c.gov2)) grant(t, g, "government_reviewer", DS);
        grant(t, c.officer, "surveillance_officer", DS); grant(t, c.both, "surveillance_officer", DS); grant(t, c.both, "surveillance_officer", LS);
        grant(t, c.district, "district_officer", DS); grant(t, c.local, "surveillance_officer", DS, "facility:" + c.f1); grant(t, c.verifier, "lab_verifier", LS);
        policy(c, "B50");
        return c;
    }
    private void policy(Ctx c, String code) {
        UUID id = UUID.randomUUID();
        surveillance.proposePolicy(c.as(c.gov1), new PolicyCommand(id, "ICD-10-WHO", "2019", code, 24, "synthetic-basis", 21)); surveillance.decidePolicy(c.as(c.gov2), id, "APPROVE", "approval:syn");
    }
    private UUID received(Ctx c, UUID facility, String specimen, String test, String interp, int version) {
        UUID id = UUID.randomUUID();
        lab.receive(c.at(c.both, facility), new ReceiveCommand(id, specimen, test, TESTS, "RDT", interp.toLowerCase(), interp, version == 1 ? "FINAL" : "AMENDED", version));
        return id;
    }
    private UUID verified(Ctx c, UUID facility, String specimen, String interp, int version) {
        UUID id = received(c, facility, specimen, "MAL-RDT", interp, version); lab.verify(c.as(c.verifier), id, "VERIFY", null); return id;
    }
    private UUID signal(Ctx c, UUID facility, String evidenceRef, String version, String person) {
        UUID id = UUID.randomUUID();
        surveillance.ingest(c.at(c.officer, facility), new IngestCommand(id, evidenceRef, version, person, "ICD-10-WHO", "2019", "B50", Instant.now().minusSeconds(3600)));
        return id;
    }
    private LinkCommand linkCmd(String test, String interp, String condition) { return new LinkCommand(UUID.randomUUID(), TESTS, test, interp, "ICD-10-WHO", "2019", condition, "basis:lab-manual"); }
    private UUID link(Ctx c) {
        var cmd = linkCmd("MAL-RDT", "POSITIVE", "B50"); suggestions.proposeLink(c.as(c.gov1), cmd);
        assertTrue(suggestions.decideLink(c.as(c.gov2), cmd.linkId(), "APPROVE", "approval:link").effective()); return cmd.linkId();
    }
    private String status(Ctx c, UUID signal) { return evidence.evidence(c.as(c.officer), signal).status(); }

    @Test void aCaseShowsWhetherItsEvidenceIsAVerifiedResultAndFollowsAmendmentAndWithdrawal() {
        Ctx c = ctx();
        UUID none = signal(c, c.f1, "spec:none", "v1", "link:0"); assertEquals("NOT_FOUND", status(c, none));
        UUID s = signal(c, c.f1, "spec:1", "v1", "link:1");
        UUID r1 = received(c, c.f1, "spec:1", "MAL-RDT", "POSITIVE", 1); assertEquals("NOT_VERIFIED", status(c, s));
        lab.verify(c.as(c.verifier), r1, "VERIFY", null);
        var ok = evidence.evidence(c.as(c.officer), s);
        assertEquals("VERIFIED", ok.status()); assertFalse(ok.reviewNeeded()); assertFalse(ok.conflictsWithClassification());
        assertNull(ok.results().getFirst().interpretation(), "no laboratory grant: the state is shown, not the result"); assertNull(ok.results().getFirst().value()); assertNull(ok.results().getFirst().resultId());
        assertEquals("POSITIVE", evidence.evidence(c.as(c.both), s).results().getFirst().interpretation());
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.review(c.as(c.district), s, new ReviewCommand(UUID.randomUUID(), ok.basis(), "CASE_STANDS", "CHECKED")), "nothing to review");
        assertEquals("VERSION_NOT_HELD", status(c, signal(c, c.f1, "spec:1", "v7", "link:1")));
        surveillance.classify(c.as(c.district), s, "CONFIRMED");
        UUID r2 = received(c, c.f1, "spec:1", "MAL-RDT", "NEGATIVE", 2); assertEquals("VERIFIED", status(c, s), "an unverified amendment changes nothing");
        lab.verify(c.as(c.verifier), r2, "VERIFY", null);
        var amended = evidence.evidence(c.as(c.both), s);
        assertEquals("AMENDED", amended.status()); assertTrue(amended.conflictsWithClassification()); assertTrue(amended.reviewNeeded());
        assertEquals(List.of("SUPERSEDED", "VERIFIED"), amended.results().stream().map(ResultRevision::state).toList());
        assertTrue(amended.results().get(1).changed().containsAll(List.of("interpretation", "value"))); assertTrue(amended.results().get(0).cited()); assertFalse(amended.results().get(1).cited());
        assertEquals("CONFIRMED", surveillance.signalDetail(c.as(c.officer), s).classification(), "nothing is changed automatically");
        assertTrue(evidence.reviewsPage(c.as(c.officer), null, null).items().stream().anyMatch(x -> x.signalId().equals(s) && x.status().equals("AMENDED")));
        // A person decides, once per state of the evidence; not the reporter, not on evidence they did not see.
        var cmd = new ReviewCommand(UUID.randomUUID(), amended.basis(), "CASE_STANDS", "CLINICAL_PICTURE");
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.review(c.as(c.officer), s, cmd)); assertEquals(1, denials(c.t, "SELF_REVIEW"));
        assertThrows(FoundationExceptions.Conflict.class, () -> evidence.review(c.as(c.district), s, new ReviewCommand(UUID.randomUUID(), ok.basis(), "CASE_STANDS", "X")));
        assertThrows(IllegalArgumentException.class, () -> evidence.review(c.as(c.district), s, new ReviewCommand(UUID.randomUUID(), amended.basis(), "MAYBE", "X")));
        var done = evidence.review(c.as(c.district), s, cmd);
        assertFalse(done.reviewNeeded()); assertTrue(done.reviews().getFirst().current()); assertEquals(done, evidence.review(c.as(c.district), s, cmd), "replay");
        assertEquals(1, adminCount("select count(*) from case_evidence_review where tenant_id=?", c.t));
        assertThrows(FoundationExceptions.Conflict.class, () -> evidence.review(c.as(c.district), s, new ReviewCommand(cmd.reviewId(), cmd.basis(), "CASE_TO_CHANGE", "X")));
        assertTrue(evidence.reviewsPage(c.as(c.officer), null, null).items().stream().noneMatch(x -> x.signalId().equals(s)));
        // The laboratory withdraws the amendment: the older positive does not come back, and a new review is asked for.
        assertThrows(FoundationExceptions.Denied.class, () -> lab.withdraw(c.as(c.both), r2, "SPECIMEN_MIX_UP"));
        assertThrows(FoundationExceptions.Conflict.class, () -> lab.withdraw(c.as(c.verifier), r1, "SPECIMEN_MIX_UP"), "only the version in force");
        assertEquals("WITHDRAWN", lab.withdraw(c.as(c.verifier), r2, "SPECIMEN_MIX_UP").state()); assertEquals("WITHDRAWN", lab.withdraw(c.as(c.verifier), r2, "SPECIMEN_MIX_UP").state());
        assertFalse(lab.detail(c.as(c.verifier), r1).effective());
        var gone = evidence.evidence(c.as(c.officer), s);
        assertEquals("WITHDRAWN", gone.status()); assertTrue(gone.reviewNeeded()); assertFalse(gone.reviews().getFirst().current());
    }

    @Test void evidenceIsScopedToTheReadersFacilitiesAndOrganisation() {
        Ctx c = ctx();
        verified(c, c.f2, "spec:far", "POSITIVE", 1); verified(c, c.f1, "spec:near", "POSITIVE", 1);
        UUID here = signal(c, c.f1, "spec:far", "v1", "link:1"), near = signal(c, c.f1, "spec:near", "v1", "link:2"), there = signal(c, c.f2, "spec:near", "1", "link:3");
        assertEquals("VERIFIED", status(c, here));
        assertEquals("NOT_FOUND", evidence.evidence(c.as(c.local), here).status(), "a result received elsewhere reads exactly like one that does not exist");
        assertEquals("VERIFIED", evidence.evidence(c.as(c.local), near).status());
        assertEquals(1, evidence.evidence(c.as(c.local), near).caseRevisions().size(), "the other facility's case on the same evidence is not listed"); assertEquals(2, evidence.evidence(c.as(c.officer), near).caseRevisions().size());
        assertThrows(FoundationExceptions.Missing.class, () -> evidence.evidence(c.as(c.local), there));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.evidence(c.as(c.verifier), near), "a laboratory grant does not open cases");
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.reviewsPage(c.as(subject("non")), null, null));
        Ctx o = ctx(); assertThrows(FoundationExceptions.Missing.class, () -> evidence.evidence(o.as(o.officer), near));
        assertEquals("NOT_FOUND", status(o, signal(o, o.f1, "spec:near", "v1", "link:1")), "another organisation's result is not consulted");
    }

    @Test void conflictingResultsOfOnePersonAreFlaggedForAPersonToDecide() {
        Ctx c = ctx();
        verified(c, c.f1, "spec:a", "POSITIVE", 1); verified(c, c.f2, "spec:b", "NEGATIVE", 1); verified(c, c.f1, "spec:c", "NEGATIVE", 1);
        UUID a = signal(c, c.f1, "spec:a", "v1", "link:one"), b = signal(c, c.f2, "spec:b", "v1", "link:one"), other = signal(c, c.f1, "spec:c", "v1", "link:two");
        var v = evidence.evidence(c.as(c.officer), a);
        assertTrue(v.conflictingResults()); assertEquals(List.of(b), v.conflictingCases()); assertTrue(v.reviewNeeded()); assertEquals("CANDIDATE", surveillance.signalDetail(c.as(c.officer), a).state());
        assertFalse(evidence.evidence(c.as(c.local), a).conflictingResults(), "the conflicting case of another facility is not revealed");
        assertFalse(evidence.evidence(c.as(c.officer), other).conflictingResults(), "another person's negative result is no conflict");
        assertEquals(Set.of(b), new HashSet<>(evidence.reviewsPage(c.as(c.officer), null, null).items().stream().map(ReviewItem::signalId).toList()));
        // An unrelated test on the same specimen is ignored once an approved link says which test speaks about the condition.
        UUID hiv = received(c, c.f1, "spec:a", "OTHER-TEST", "NEGATIVE", 1); lab.verify(c.as(c.verifier), hiv, "VERIFY", null); link(c);
        assertEquals(List.of("MAL-RDT"), evidence.evidence(c.as(c.officer), a).results().stream().map(ResultRevision::testCode).toList());
        surveillance.retract(c.as(c.district), b, "DUPLICATE_REPORT");
        assertFalse(evidence.evidence(c.as(c.officer), a).conflictingResults());
    }

    @Test void contradictingResultsHoldACaseBackUntilAReviewerDecidesButNeverASuspectedOne() { // MAL-F-P06-T2
        Ctx c = ctx();
        verified(c, c.f1, "spec:a", "POSITIVE", 1); verified(c, c.f2, "spec:b", "NEGATIVE", 1);
        UUID a = signal(c, c.f1, "spec:a", "v1", "link:one"), b = signal(c, c.f2, "spec:b", "v1", "link:one");
        assertThrows(FoundationExceptions.Rejected.class, () -> surveillance.classify(c.as(c.district), a, "CONFIRMED"));
        assertEquals(1, denials(c.t, "CONFLICTING_RESULTS_NOT_REVIEWED")); assertEquals("CANDIDATE", surveillance.signalDetail(c.as(c.officer), a).state());
        assertEquals("CLASSIFIED", surveillance.classify(c.as(c.district), b, "SUSPECTED").state(), "urgent reporting is never held back");
        evidence.review(c.as(c.district), a, new ReviewCommand(UUID.randomUUID(), evidence.evidence(c.as(c.district), a).basis(), "CASE_STANDS", "CLINICAL_PICTURE"));
        assertEquals("CONFIRMED", surveillance.classify(c.as(c.district), a, "CONFIRMED").classification());
    }

    @Test void onlyAnApprovedLinkSuggestsAndEachResultSuggestsOnce() {
        Ctx c = ctx();
        verified(c, c.f1, "spec:before", "POSITIVE", 1);
        assertThrows(FoundationExceptions.Denied.class, () -> suggestions.proposeLink(c.as(c.officer), linkCmd("MAL-RDT", "POSITIVE", "B50")));
        assertThrows(FoundationExceptions.Rejected.class, () -> suggestions.proposeLink(c.as(c.gov1), linkCmd("MAL-RDT", "POSITIVE", "A00")), "no approved reporting rule for the condition");
        assertThrows(IllegalArgumentException.class, () -> suggestions.proposeLink(c.as(c.gov1), linkCmd("MAL-RDT", "NEGATIVE", "B50")));
        var cmd = linkCmd("MAL-RDT", "POSITIVE", "B50"); var proposed = suggestions.proposeLink(c.as(c.gov1), cmd);
        assertEquals("PROPOSED", proposed.state()); assertEquals(proposed, suggestions.proposeLink(c.as(c.gov1), cmd));
        assertThrows(FoundationExceptions.Conflict.class, () -> suggestions.proposeLink(c.as(c.gov1), new LinkCommand(cmd.linkId(), TESTS, "MAL-RDT", "INDETERMINATE", "ICD-10-WHO", "2019", "B50", "basis:lab-manual")));
        verified(c, c.f1, "spec:proposed", "POSITIVE", 1);
        assertThrows(FoundationExceptions.Rejected.class, () -> suggestions.decideLink(c.as(c.gov1), cmd.linkId(), "APPROVE", "approval:x")); assertEquals(1, denials(c.t, "SELF_APPROVAL"));
        suggestions.decideLink(c.as(c.gov2), cmd.linkId(), "APPROVE", "approval:x");
        assertEquals(0, adminCount("select count(*) from case_suggestion where tenant_id=?", c.t), "nothing is suggested before approval, nor for results verified before it");
        verified(c, c.f1, "spec:neg", "NEGATIVE", 1); UUID r = verified(c, c.f1, "spec:pos", "POSITIVE", 1); UUID far = verified(c, c.f2, "spec:far", "POSITIVE", 1);
        lab.verify(c.as(c.verifier), r, "VERIFY", null); // a repeated verification
        var open = suggestions.suggestionsPage(c.as(c.officer), "OPEN", null, null).items();
        assertEquals(Set.of(r, far), new HashSet<>(open.stream().map(SuggestionView::resultId).toList())); assertEquals(2, open.size());
        var mine = suggestions.suggestionsPage(c.as(c.local), "OPEN", null, null).items(); assertEquals(1, mine.size()); assertEquals(r, mine.getFirst().resultId()); assertEquals(1, mine.getFirst().resultVersion());
        assertThrows(FoundationExceptions.Denied.class, () -> suggestions.suggestionsPage(c.as(c.verifier), null, null, null));
        Ctx o = ctx(); assertTrue(suggestions.suggestionsPage(o.as(o.officer), null, null, null).items().isEmpty()); assertTrue(suggestions.linksPage(o.as(o.officer), null, null).items().isEmpty());
        // Ended: no new suggestions, and the earlier version does not come back.
        assertEquals("ENDED", suggestions.decideLink(c.as(c.gov2), cmd.linkId(), "END", "approval:end").state()); verified(c, c.f1, "spec:late", "POSITIVE", 1);
        assertEquals(2, adminCount("select count(*) from case_suggestion where tenant_id=?", c.t));
        assertThrows(IllegalStateException.class, () -> adminSql("update lab_condition_link set condition_code='A00' where tenant_id=?", c.t));
    }

    @Test void anOfficerAcceptsOrDismissesAndTheCaseFollowsTheResult() {
        Ctx c = ctx(); link(c);
        verified(c, c.f2, "spec:far", "POSITIVE", 1); UUID r = verified(c, c.f1, "spec:1", "POSITIVE", 1); UUID d = verified(c, c.f1, "spec:2", "POSITIVE", 1); verified(c, c.f1, "spec:3", "POSITIVE", 1);
        Map<String, UUID> by = new HashMap<>(); suggestions.suggestionsPage(c.as(c.officer), null, null, null).items().forEach(x -> by.put(x.specimenRef(), x.suggestionId()));
        var ok = new AcceptCommand(UUID.randomUUID(), "link:1", Instant.now().minusSeconds(600), LocalDate.now().minusDays(2));
        assertThrows(FoundationExceptions.Denied.class, () -> suggestions.accept(c.as(c.district), by.get("spec:1"), ok), "a reviewer classifies, an officer reports");
        assertThrows(FoundationExceptions.Missing.class, () -> suggestions.accept(c.as(c.local), by.get("spec:far"), ok), "another facility's suggestion"); assertEquals(1, denials(c.t, "FACILITY_OUT_OF_SCOPE"));
        assertThrows(IllegalArgumentException.class, () -> suggestions.accept(c.as(c.local), by.get("spec:1"), new AcceptCommand(UUID.randomUUID(), null, Instant.now(), null)));
        var a = suggestions.accept(c.as(c.local), by.get("spec:1"), ok);
        assertEquals("ACCEPTED", a.state()); assertEquals(a, suggestions.accept(c.as(c.local), by.get("spec:1"), ok), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> suggestions.accept(c.as(c.local), by.get("spec:1"), new AcceptCommand(UUID.randomUUID(), "link:1", Instant.now(), null)));
        var s = surveillance.signalDetail(c.as(c.local), ok.signalId());
        assertEquals("CANDIDATE", s.state()); assertEquals(r.toString(), s.evidenceRef()); assertEquals("v1", s.sourceVersion()); assertNull(s.classification());
        assertThrows(FoundationExceptions.Rejected.class, () -> { grant(c.t, c.local, "district_officer", DS, "facility:" + c.f1); surveillance.classify(c.as(c.local), ok.signalId(), "CONFIRMED"); }, "whoever accepted it does not classify it");
        assertEquals("VERIFIED", evidence.evidence(c.as(c.local), ok.signalId()).status());
        // A tenant-wide officer elsewhere accepts it: the case stays with the facility that received the result.
        var far = new AcceptCommand(UUID.randomUUID(), "link:9", Instant.now().minusSeconds(60), null); suggestions.accept(c.as(c.officer), by.get("spec:far"), far);
        assertEquals(1, adminCount("select count(*) from case_signal where tenant_id=? and signal_id=? and facility_id=?", c.t, far.signalId(), c.f2));
        assertEquals("DISMISSED", suggestions.dismiss(c.as(c.local), by.get("spec:2"), "ALREADY_TREATED").state()); assertEquals("ALREADY_TREATED", suggestions.dismiss(c.as(c.local), by.get("spec:2"), "ALREADY_TREATED").reasonCode());
        assertThrows(FoundationExceptions.Conflict.class, () -> suggestions.accept(c.as(c.local), by.get("spec:2"), new AcceptCommand(UUID.randomUUID(), "link:1", Instant.now(), null)));
        // An amended result: the accepted case asks for review and gets no second suggestion; an undecided suggestion lapses.
        verified(c, c.f1, "spec:1", "POSITIVE", 2); verified(c, c.f1, "spec:3", "NEGATIVE", 2);
        var v = evidence.evidence(c.as(c.local), ok.signalId()); assertEquals("AMENDED", v.status()); assertTrue(v.reviewNeeded()); assertFalse(v.conflictsWithClassification());
        assertTrue(suggestions.suggestionsPage(c.as(c.officer), "OPEN", null, null).items().isEmpty());
        assertEquals(List.of("spec:3"), suggestions.suggestionsPage(c.as(c.officer), "LAPSED", null, null).items().stream().map(SuggestionView::specimenRef).toList());
        assertThrows(FoundationExceptions.Conflict.class, () -> suggestions.accept(c.as(c.local), by.get("spec:3"), new AcceptCommand(UUID.randomUUID(), "link:3", Instant.now(), null)));
        // A case someone typed for the specimen meanwhile is not reported twice.
        verified(c, c.f1, "spec:4", "POSITIVE", 1); signal(c, c.f1, "spec:4", "v1", "link:4");
        UUID four = suggestions.suggestionsPage(c.as(c.officer), "OPEN", null, null).items().getFirst().suggestionId();
        assertThrows(FoundationExceptions.Rejected.class, () -> suggestions.accept(c.as(c.local), four, new AcceptCommand(UUID.randomUUID(), "link:4", Instant.now(), null))); assertEquals(1, denials(c.t, "CASE_EXISTS_FOR_RESULT"));
    }

    @Test void casesAreFoundByClassificationAndDiscardedOnesSeparately() {
        Ctx c = ctx();
        UUID sus = signal(c, c.f1, "e:1", "v1", "p:1"), con = signal(c, c.f1, "e:2", "v1", "p:2"), dis = signal(c, c.f1, "e:3", "v1", "p:3");
        surveillance.classify(c.as(c.district), sus, "SUSPECTED"); surveillance.classify(c.as(c.district), con, "CONFIRMED"); surveillance.classify(c.as(c.district), dis, "CONFIRMED"); surveillance.retract(c.as(c.district), dis, "NOT_A_CASE");
        java.util.function.Function<String, List<UUID>> find = st -> surveillance.signalsPage(c.as(c.officer), st, null, null).items().stream().map(SignalView::signalId).toList();
        assertEquals(List.of(sus), find.apply("SUSPECTED")); assertEquals(List.of(con), find.apply("CONFIRMED")); assertEquals(List.of(dis), find.apply("RETRACTED")); assertTrue(find.apply("PROBABLE").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> find.apply("DISCARDED"));
    }
}
