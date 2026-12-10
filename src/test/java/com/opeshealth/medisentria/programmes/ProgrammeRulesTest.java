package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.programmes.ProgrammeRules.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The pure rules of the shared programme engine: derived status, indicator evaluation with explicit denominators, suppression and missing-is-not-zero. Synthetic values only. */
class ProgrammeRulesTest {
    private static Ev m(String code) { return new Ev("MILESTONE", code, null); }
    private static Ev o(String code, String review) { return new Ev("OUTCOME", code, review); }
    private static Ev lost() { return new Ev("LOST_TO_FOLLOW_UP", "LOST_TO_FOLLOW_UP", null); }
    private static Facts f(String status, Set<String> ms, String outcome) { return new Facts(LocalDate.of(2026, 1, 1), status, ms, outcome, false, false); }
    private static Indicator ind(String key, String num, String den, String excl) { return new Indicator(key, key, key, ProgrammeRules.terms(num), ProgrammeRules.terms(den), ProgrammeRules.terms(excl)); }

    @Test void statusIsDerivedOnlyFromRecordedEventsAndTransfers() {
        assertEquals("ACTIVE", ProgrammeRules.status(List.of(), false, false));
        assertEquals("ACTIVE", ProgrammeRules.status(List.of(m("A")), false, false));
        assertEquals("LOST_TO_FOLLOW_UP", ProgrammeRules.status(List.of(m("A"), lost()), false, false));
        assertEquals("ACTIVE", ProgrammeRules.status(List.of(lost(), m("B")), false, false), "a milestone after loss to follow-up is a return to care");
        assertEquals("OUTCOME_RECORDED", ProgrammeRules.status(List.of(m("A"), o("CURED", null)), false, false));
        assertEquals("TRANSFER_PENDING", ProgrammeRules.status(List.of(m("A")), false, true), "a pending transfer changes nothing about counting, only the status shown");
        assertEquals("TRANSFERRED_OUT", ProgrammeRules.status(List.of(m("A")), true, false));
        assertEquals("TRANSFERRED_OUT", ProgrammeRules.status(List.of(m("A")), true, true), "an acknowledged transfer wins");
    }

    @Test void aDisputedOutcomeIsNotAnOutcomeUntilCorrected() {
        assertNull(ProgrammeRules.effectiveOutcome(List.of(m("A"))));
        assertEquals("CURED", ProgrammeRules.effectiveOutcome(List.of(o("CURED", null))));
        assertTrue(ProgrammeRules.outcomeAwaitingReview(List.of(o("CURED", null))));
        assertFalse(ProgrammeRules.outcomeAwaitingReview(List.of(o("CURED", "CONFIRMED"))));
        assertNull(ProgrammeRules.effectiveOutcome(List.of(o("CURED", "DISPUTED"))));
        assertEquals("DIED", ProgrammeRules.effectiveOutcome(List.of(o("CURED", "DISPUTED"), o("DIED", null))), "the later event does not overwrite the earlier one, it supersedes it");
    }

    @Test void termsAreOnlyAcceptedWhenTheDefinitionDefinesThem() {
        Set<String> ms = Set.of("TESTED"), os = Set.of("CURED");
        assertTrue(ProgrammeRules.validTerm("ENROLLED", ms, os)); assertTrue(ProgrammeRules.validTerm("M:TESTED", ms, os)); assertTrue(ProgrammeRules.validTerm("O:CURED", ms, os));
        assertTrue(ProgrammeRules.validTerm("O:*", ms, os)); assertTrue(ProgrammeRules.validTerm("S:LOST_TO_FOLLOW_UP", ms, os));
        assertFalse(ProgrammeRules.validTerm("M:INVENTED", ms, os)); assertFalse(ProgrammeRules.validTerm("O:INVENTED", ms, os)); assertFalse(ProgrammeRules.validTerm("S:UNKNOWN", ms, os)); assertFalse(ProgrammeRules.validTerm("tested", ms, os));
    }

    @Test void indicatorsUseExplicitDenominatorsAndNeverCountTheTransferredOutOrTheUnrecorded() {
        List<Facts> facts = List.of(
            f("ACTIVE", Set.of("TESTED", "STARTED"), null), f("ACTIVE", Set.of("TESTED"), null), f("ACTIVE", Set.of(), null),
            f("OUTCOME_RECORDED", Set.of("TESTED", "STARTED"), "CURED"), f("OUTCOME_RECORDED", Set.of("STARTED"), "DIED"), f("LOST_TO_FOLLOW_UP", Set.of("STARTED"), null),
            f("TRANSFERRED_OUT", Set.of("TESTED", "STARTED"), "CURED"));
        var out = ProgrammeRules.evaluate(facts, List.of(ind("tested", "M:TESTED", "ENROLLED", ""), ind("started", "M:STARTED", "M:TESTED", ""), ind("success", "O:CURED", "O:*,S:LOST_TO_FOLLOW_UP", "")));
        assertEquals(6, out.get(0).denominator(), "the transferred-out enrolment is excluded: the receiving enrolment counts instead"); assertEquals(3, out.get(0).numerator());
        assertEquals(3, out.get(1).denominator()); assertEquals(2, out.get(1).numerator(), "a numerator only counts people in the denominator");
        assertEquals(3, out.get(2).denominator(), "evaluated outcomes plus lost to follow-up; those without an outcome yet are not failures"); assertEquals(1, out.get(2).numerator());
    }

    @Test void exclusionsRemoveFromTheDenominator() {
        var out = ProgrammeRules.evaluate(List.of(f("ACTIVE", Set.of("A"), null), f("LOST_TO_FOLLOW_UP", Set.of("A"), null)), List.of(ind("x", "M:A", "ENROLLED", "S:LOST_TO_FOLLOW_UP")));
        assertEquals(1, out.getFirst().denominator());
    }

    @Test void noDenominatorMeansNoPercentageNotZeroPercent() {
        var out = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 0, 0)), 5);
        assertEquals("NO_DENOMINATOR", out.getFirst().status()); assertNull(out.getFirst().percent());
        var real = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 0, 12)), 5);
        assertEquals("OK", real.getFirst().status()); assertEquals("0.0", real.getFirst().percent(), "a real zero over a real denominator stays zero");
    }

    @Test void smallCountsAndTheirComplementsAreSuppressed() {
        var small = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 3, 20)), 5).getFirst();
        assertEquals("SUPPRESSED", small.status()); assertNull(small.numerator().value()); assertNull(small.denominator().value()); assertNull(small.percent());
        var complement = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 18, 20)), 5).getFirst();
        assertEquals("SUPPRESSED", complement.status(), "denominator minus numerator would reveal a small count");
        var ok = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 10, 20)), 5).getFirst();
        assertEquals("OK", ok.status()); assertEquals("50.0", ok.percent()); assertEquals(10L, ok.numerator().value());
        var all = ProgrammeRules.disclose(List.of(new Count("k", "k", "k", 20, 20)), 5).getFirst();
        assertEquals("OK", all.status()); assertEquals("100.0", all.percent());
    }
}
