package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.reporting.Disclosure;
import java.util.*;

/**
 * Pure rules of the shared programme engine, testable without a database. Nothing here is clinical content: statuses are derived from recorded events, and indicators are
 * evaluated from the governed definition (explicit numerator, denominator and exclusions over recorded events). Principles:
 * 1. Missing is not zero: an indicator whose denominator is empty has NO percentage (never 0 percent); a person with no recorded milestone is not counted as a failure.
 * 2. A transferred-out enrolment is never counted by the sender once the receiver has acknowledged, because the receiving enrolment carries the person forward (no double counting).
 * 3. An outcome that a reviewer disputed does not count as an outcome until a corrected one is recorded.
 * 4. A numerator only counts people who are in the denominator, so a ratio cannot exceed 100 percent.
 * 5. Small counts are suppressed (Disclosure), and so is any pair whose difference would reveal a small count.
 */
public final class ProgrammeRules {
    private ProgrammeRules() {}

    public static final String ACTIVE = "ACTIVE";
    public static final String TRANSFER_PENDING = "TRANSFER_PENDING";
    public static final String TRANSFERRED_OUT = "TRANSFERRED_OUT";
    public static final String LOST = "LOST_TO_FOLLOW_UP";
    public static final String OUTCOME_RECORDED = "OUTCOME_RECORDED";
    public static final String KIND_MILESTONE = "MILESTONE";
    public static final String KIND_OUTCOME = "OUTCOME";
    public static final String KIND_LOST = "LOST_TO_FOLLOW_UP";
    public static final Set<String> STATUSES = Set.of(ACTIVE, TRANSFER_PENDING, TRANSFERRED_OUT, LOST, OUTCOME_RECORDED);

    /** A recorded event in the order it was recorded. review is CONFIRMED, DISPUTED or null (not yet reviewed). */
    public record Ev(String kind, String code, String review) {}

    /** The status of an enrolment, derived only from events and transfers. An acknowledged transfer wins, then a pending transfer. A milestone after loss to follow-up is a return to care. */
    public static String status(List<Ev> events, boolean transferAcknowledged, boolean transferPending) {
        if (transferAcknowledged) return TRANSFERRED_OUT;
        if (transferPending) return TRANSFER_PENDING;
        String st = ACTIVE;
        for (Ev e : events) {
            switch (e.kind()) {
                case KIND_OUTCOME -> st = OUTCOME_RECORDED;
                case KIND_LOST -> st = LOST;
                default -> { if (st.equals(LOST)) st = ACTIVE; }
            }
        }
        return st;
    }

    /** The latest outcome code, or null when none is recorded or the latest one was disputed (it is not an outcome until corrected). */
    public static String effectiveOutcome(List<Ev> events) {
        Ev last = null;
        for (Ev e : events) if (e.kind().equals(KIND_OUTCOME)) last = e;
        return last == null || "DISPUTED".equals(last.review()) ? null : last.code();
    }

    /** True when the latest outcome has no review yet. */
    public static boolean outcomeAwaitingReview(List<Ev> events) {
        Ev last = null;
        for (Ev e : events) if (e.kind().equals(KIND_OUTCOME)) last = e;
        return last != null && last.review() == null;
    }

    /** What the indicators see of one enrolment. */
    public record Facts(java.time.LocalDate enrolledOn, String status, Set<String> milestones, String outcome, boolean overdueFollowUp, boolean awaitingReview) {}

    /** Terms are comma separated: ENROLLED, M:code (milestone recorded), O:code (latest outcome), O:* (any outcome), S:status. */
    public record Indicator(String key, String labelEn, String labelFr, Set<String> numerator, Set<String> denominator, Set<String> exclusions) {}

    public static Set<String> terms(String csv) {
        Set<String> out = new LinkedHashSet<>();
        if (csv == null) return out;
        for (String t : csv.split(",")) { String s = t.trim(); if (!s.isEmpty()) out.add(s); }
        return out;
    }

    /** A term is valid only when it names something the definition (or the engine) defines: nothing is invented by an indicator. */
    public static boolean validTerm(String term, Set<String> milestones, Set<String> outcomes) {
        if (term.equals("ENROLLED") || term.equals("O:*")) return true;
        if (term.startsWith("M:")) return milestones.contains(term.substring(2));
        if (term.startsWith("O:")) return outcomes.contains(term.substring(2));
        if (term.startsWith("S:")) return STATUSES.contains(term.substring(2));
        return false;
    }

    static boolean matches(Set<String> terms, Facts f) {
        for (String t : terms) {
            boolean hit = t.equals("ENROLLED")
                || (t.startsWith("M:") && f.milestones().contains(t.substring(2)))
                || (t.equals("O:*") && f.outcome() != null)
                || (t.startsWith("O:") && !t.equals("O:*") && t.substring(2).equals(f.outcome()))
                || (t.startsWith("S:") && t.substring(2).equals(f.status()));
            if (hit) return true;
        }
        return false;
    }

    /** Counted by every indicator: everything except an enrolment the sender handed over and the receiver acknowledged. */
    public static boolean countable(Facts f) { return !f.status().equals(TRANSFERRED_OUT); }

    public record Count(String key, String labelEn, String labelFr, long numerator, long denominator) {}

    public static List<Count> evaluate(List<Facts> facts, List<Indicator> indicators) {
        List<Count> out = new ArrayList<>();
        for (Indicator i : indicators) {
            long den = 0, num = 0;
            for (Facts f : facts) {
                if (!countable(f) || !matches(i.denominator(), f) || matches(i.exclusions(), f)) continue;
                den++;
                if (matches(i.numerator(), f)) num++;
            }
            out.add(new Count(i.key(), i.labelEn(), i.labelFr(), num, den));
        }
        return out;
    }

    /** NO_DENOMINATOR: nobody is in the denominator, so there is no percentage (not zero). SUPPRESSED: a small count would be disclosed. */
    public record IndicatorFigure(String key, String labelEn, String labelFr, Disclosure.Figure numerator, Disclosure.Figure denominator, String percent, String status) {}

    public static List<IndicatorFigure> disclose(List<Count> counts, int threshold) {
        Map<String, Long> raw = new LinkedHashMap<>();
        for (Count c : counts) { raw.put(c.key() + ".n", c.numerator()); raw.put(c.key() + ".d", c.denominator()); }
        Map<String, Disclosure.Figure> applied = new LinkedHashMap<>();
        for (Disclosure.Figure f : Disclosure.apply(raw, threshold)) applied.put(f.key(), f);
        List<IndicatorFigure> out = new ArrayList<>();
        for (Count c : counts) {
            Disclosure.Figure n = applied.get(c.key() + ".n"), d = applied.get(c.key() + ".d");
            long complement = c.denominator() - c.numerator();
            boolean hidden = "SUPPRESSED".equals(n.status()) || "SUPPRESSED".equals(d.status()) || (complement > 0 && complement < threshold);
            if (hidden) {
                out.add(new IndicatorFigure(c.key(), c.labelEn(), c.labelFr(), new Disclosure.Figure(n.key(), null, "SUPPRESSED"), new Disclosure.Figure(d.key(), null, "SUPPRESSED"), null, "SUPPRESSED"));
            } else if (c.denominator() == 0) {
                out.add(new IndicatorFigure(c.key(), c.labelEn(), c.labelFr(), n, d, null, "NO_DENOMINATOR"));
            } else {
                out.add(new IndicatorFigure(c.key(), c.labelEn(), c.labelFr(), n, d, String.format(Locale.ROOT, "%.1f", 100.0 * c.numerator() / c.denominator()), "OK"));
            }
        }
        return out;
    }
}
