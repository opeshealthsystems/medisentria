package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.CaseMessageService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-05: severity of a case, correction requests to the reporting side and notices of a change. Synthetic data only. */
class CaseMessageIntegrationTest extends FoundationTestBase {
    @Autowired CaseMessageService messages;
    @Autowired SurveillanceService surveillance;
    @Autowired EpisodeService episodes;
    @Autowired NotificationCorrectionService corrections;
    static final String DS = "disease_surveillance";

    private record Ctx(UUID t, UUID f1, UUID f2, String officer, String district, String local, String other) {
        Principal as(String who) { Instant n = Instant.now(); return new Principal(new Scope(t, f1, who), "jti-" + UUID.randomUUID(), n.minusSeconds(5), n, Set.of("pwd", "mfa"), null); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID(); String g1 = subject("g1"), g2 = subject("g2");
        Ctx c = new Ctx(t, UUID.randomUUID(), UUID.randomUUID(), subject("off"), subject("dis"), subject("loc"), subject("oth"));
        grant(t, g1, "government_reviewer", DS); grant(t, g2, "government_reviewer", DS); grant(t, c.officer, "surveillance_officer", DS); grant(t, c.district, "district_officer", DS);
        grant(t, c.local, "surveillance_officer", DS, "facility:" + c.f1); grant(t, c.other, "surveillance_officer", DS, "facility:" + c.f2);
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(c.as(g1), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "synthetic-basis", 21)); surveillance.decidePolicy(c.as(g2), pol, "APPROVE", "approval:syn");
        return c;
    }
    private UUID signal(Ctx c) {
        UUID id = UUID.randomUUID();
        surveillance.ingest(c.as(c.officer), new IngestCommand(id, "evidence:" + id, "v1", "link:p1", "ICD-10-WHO", "2019", "B50", Instant.now().minusSeconds(3600)));
        return id;
    }

    @Test void severityIsStatedByAReviewerAndKeepsItsHistory() { // MAL-F-P06-T1
        Ctx c = ctx(); UUID s = signal(c);
        assertNull(messages.followUp(c.as(c.district), s).severity(), "nobody has stated it");
        assertEquals("MODERATE", messages.severity(c.as(c.district), s, "MODERATE").severity());
        messages.severity(c.as(c.district), s, "MODERATE");
        assertEquals("SEVERE", messages.severity(c.as(c.district), s, "SEVERE").severity());
        assertEquals(2, adminCount("select count(*) from case_severity where tenant_id=?", c.t), "a repeat adds nothing; a change is added");
        assertThrows(IllegalArgumentException.class, () -> messages.severity(c.as(c.district), s, "FATAL"));
        surveillance.retract(c.as(c.district), s, "SOURCE_RETRACTED");
        assertThrows(FoundationExceptions.Conflict.class, () -> messages.severity(c.as(c.district), s, "MILD"), "a withdrawn case is closed");
    }

    @Test void theSourceIsCorrectedByTheReportingSideNeverByTheReviewer() { // SUR-F-P04-T1
        Ctx c = ctx(); UUID s = signal(c), id = UUID.randomUUID();
        var asked = messages.requestCorrection(c.as(c.district), s, id, "WRONG_DATE");
        assertEquals(1, asked.messages().size()); assertNull(asked.messages().getFirst().outcome());
        assertEquals(asked, messages.requestCorrection(c.as(c.district), s, id, "WRONG_DATE"), "a repeat changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> messages.requestCorrection(c.as(c.district), s, id, "OTHER"));
        assertThrows(FoundationExceptions.Conflict.class, () -> messages.requestCorrection(c.as(c.district), s, UUID.randomUUID(), "OTHER"), "one open request at a time");
        assertEquals(1, messages.waiting(c.as(c.local), null, null).items().size());
        assertThrows(FoundationExceptions.Denied.class, () -> messages.answer(c.as(c.district), id, new AnswerCommand("UNCHANGED", "CHECKED", null)), "a district officer does not answer for the source");
        assertThrows(IllegalArgumentException.class, () -> messages.answer(c.as(c.local), id, new AnswerCommand("CORRECTED", null, null)), "a correction names its evidence");
        assertThrows(IllegalArgumentException.class, () -> messages.answer(c.as(c.local), id, new AnswerCommand("SEEN", null, null)), "a request needs an answer, not a tick");
        var done = messages.answer(c.as(c.local), id, new AnswerCommand("CORRECTED", null, "evidence:new-version"));
        assertEquals("CORRECTED", done.messages().getFirst().outcome()); assertEquals(c.local, done.messages().getFirst().answeredBy());
        assertEquals(done, messages.answer(c.as(c.local), id, new AnswerCommand("CORRECTED", null, "evidence:new-version")));
        assertThrows(FoundationExceptions.Conflict.class, () -> messages.answer(c.as(c.officer), id, new AnswerCommand("UNCHANGED", "CHECKED", null)));
        assertTrue(messages.waiting(c.as(c.local), null, null).items().isEmpty());
        UUID own = UUID.randomUUID(); messages.requestCorrection(c.as(c.officer), s, own, "WRONG_DATE");
        assertThrows(FoundationExceptions.Rejected.class, () -> messages.answer(c.as(c.officer), own, new AnswerCommand("UNCHANGED", "CHECKED", null)), "nobody answers their own request");
        assertEquals(1, denials(c.t, "SELF_ANSWER"));
        assertEquals("v1", surveillance.signalDetail(c.as(c.district), s).sourceVersion(), "the case itself is untouched");
    }

    @Test void whoeverReportedACaseIsToldWhenSomeoneElseChangesIt() { // SUR-F-P04-T2
        Ctx c = ctx(); UUID s = signal(c);
        surveillance.classify(c.as(c.district), s, "SUSPECTED");
        var ep = episodes.attach(c.as(c.district), new EpisodeService.AttachCommand(UUID.randomUUID(), s, null));
        episodes.correct(c.as(c.district), ep.episodeId(), "CONFIRMED", "LAB_REVIEW");
        surveillance.retract(c.as(c.district), s, "SOURCE_RETRACTED");
        var told = messages.followUp(c.as(c.officer), s).messages();
        assertEquals(List.of("CASE_WITHDRAWN", "CASE_RECLASSIFIED"), told.stream().map(MessageView::kind).toList());
        messages.answer(c.as(c.officer), told.getFirst().messageId(), new AnswerCommand("SEEN", null, null));
        assertEquals(1, messages.waiting(c.as(c.officer), null, null).items().size());
        UUID mine = signal(c); surveillance.retract(c.as(c.officer), mine, "ENTERED_TWICE");
        assertTrue(messages.followUp(c.as(c.officer), mine).messages().isEmpty(), "no notice about one's own change");
    }

    private static Principal from(Ctx c, String who, UUID facility) { Instant n = Instant.now(); return new Principal(new Scope(c.t, facility, who), "jti-" + UUID.randomUUID(), n.minusSeconds(5), n, Set.of("pwd", "mfa"), null); }

    @Test void joiningCasesOfTwoFacilitiesTellsBothSides() { // MAL-N-P03-T1
        Ctx c = ctx(); UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        surveillance.ingest(from(c, c.local, c.f1), new IngestCommand(a, "evidence:" + a, "v1", "link:p1", "ICD-10-WHO", "2019", "B50", Instant.now().minusSeconds(7200)));
        surveillance.ingest(from(c, c.other, c.f2), new IngestCommand(b, "evidence:" + b, "v1", "link:p1", "ICD-10-WHO", "2019", "B50", Instant.now().minusSeconds(3600)));
        surveillance.classify(c.as(c.district), a, "CONFIRMED"); surveillance.classify(c.as(c.district), b, "CONFIRMED");
        var ep = episodes.attach(c.as(c.district), new EpisodeService.AttachCommand(UUID.randomUUID(), a, null));
        assertTrue(messages.followUp(c.as(c.district), a).messages().isEmpty(), "opening an episode tells nobody");
        assertThrows(IllegalArgumentException.class, () -> episodes.attach(c.as(c.district), new EpisodeService.AttachCommand(UUID.randomUUID(), b, ep.episodeId(), "GUESS")));
        var join = new EpisodeService.AttachCommand(UUID.randomUUID(), b, ep.episodeId(), "TRANSFER");
        episodes.attach(c.as(c.district), join); episodes.attach(c.as(c.district), join);
        var origin = messages.waiting(from(c, c.local, c.f1), null, null).items();
        assertEquals(1, origin.size(), "the facility of origin is told once, about its own case only");
        assertEquals(a, origin.getFirst().signalId()); assertEquals("CASE_JOINED", origin.getFirst().kind()); assertEquals("TRANSFER", origin.getFirst().reasonCode());
        assertEquals(List.of(b), messages.waiting(from(c, c.other, c.f2), null, null).items().stream().map(MessageView::signalId).toList());
        episodes.split(c.as(c.district), b, UUID.randomUUID(), "TWO_ILLNESSES");
        assertEquals("CASE_SEPARATED", messages.waiting(from(c, c.local, c.f1), null, null).items().getFirst().kind());
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.attach(from(c, c.local, c.f1), join), "a facility does not join cases itself");
    }

    @Test void aChangeAfterTheNotificationWentOutOwesTheAuthorityACorrection() { // SUR-F-P04-T1
        Ctx c = ctx(); UUID s = signal(c), n = UUID.randomUUID();
        surveillance.classify(c.as(c.district), s, "SUSPECTED");
        var ep = episodes.attach(c.as(c.district), new EpisodeService.AttachCommand(UUID.randomUUID(), s, null));
        surveillance.prepare(c.as(c.officer), new PrepareCommand(n, s, "authority:d1"));
        episodes.correct(c.as(c.district), ep.episodeId(), "PROBABLE", "LAB_REVIEW");
        assertTrue(corrections.page(c.as(c.officer), n, null, null).items().isEmpty(), "nothing went out yet, so nothing is owed");
        surveillance.send(c.as(c.officer), n, "FACILITY"); surveillance.acknowledge(c.as(c.district), n, "receipt:1");
        episodes.correct(c.as(c.district), ep.episodeId(), "CONFIRMED", "LAB_REVIEW");
        UUID first = corrections.page(c.as(c.officer), null, null, null).items().getFirst().correctionId();
        surveillance.retract(c.as(c.district), s, "SOURCE_RETRACTED");
        var open = corrections.page(c.as(c.officer), null, null, null).items();
        assertEquals(1, open.size(), "the later change replaces the one that was never sent"); assertEquals("WITHDRAWN", open.getFirst().kind()); assertEquals("TO_SEND", open.getFirst().state());
        assertThrows(FoundationExceptions.Conflict.class, () -> corrections.send(c.as(c.officer), first, "FACILITY"));
        UUID id = open.getFirst().correctionId();
        assertThrows(FoundationExceptions.Conflict.class, () -> corrections.acknowledge(c.as(c.district), id, "receipt:2"), "not sent yet");
        assertThrows(FoundationExceptions.Denied.class, () -> corrections.send(c.as(c.district), id, "FACILITY"));
        assertThrows(FoundationExceptions.Missing.class, () -> corrections.send(from(c, c.other, c.f2), id, "FACILITY"), "another facility's correction reads as not found");
        var sent = corrections.send(c.as(c.officer), id, "FACILITY");
        assertEquals(sent, corrections.send(c.as(c.officer), id, "FACILITY")); assertThrows(FoundationExceptions.Conflict.class, () -> corrections.send(c.as(c.officer), id, "OHN"));
        assertEquals("ACKNOWLEDGED", corrections.acknowledge(c.as(c.district), id, "receipt:2").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> corrections.acknowledge(c.as(c.district), id, "receipt:3"));
        assertTrue(corrections.page(c.as(c.officer), null, null, null).items().isEmpty());
        assertEquals(2, corrections.page(c.as(c.officer), n, null, null).items().size(), "the history stays");
        assertEquals("receipt:1", surveillance.notificationDetail(c.as(c.officer), n).receiptRef());
    }

    @Test void anotherFacilityOrOrganisationSeesNothing() {
        Ctx c = ctx(), b = ctx(); UUID s = signal(c), id = UUID.randomUUID();
        messages.requestCorrection(c.as(c.district), s, id, "WRONG_DATE");
        assertTrue(messages.waiting(c.as(c.other), null, null).items().isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> messages.answer(c.as(c.other), id, new AnswerCommand("UNCHANGED", "CHECKED", null)));
        assertThrows(RuntimeException.class, () -> messages.followUp(c.as(c.other), s));
        assertThrows(FoundationExceptions.Missing.class, () -> messages.followUp(b.as(b.district), s));
        assertThrows(FoundationExceptions.Denied.class, () -> messages.waiting(c.as(subject("none")), null, null));
    }
}
