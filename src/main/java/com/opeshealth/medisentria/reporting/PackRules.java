package com.opeshealth.medisentria.reporting;

/**
 * Pure fixture evaluation for MS-35. A sample case is evaluated against the exact governed case policy a pack references: the policy applies only when the code system,
 * code version and condition code all match exactly (nothing broader matches, as in surveillance ingest), and a notification is on time when it was made within the policy's
 * notify-within hours. No clinical rule is hard-coded here: everything comes from the policy row.
 */
final class PackRules {
    private PackRules() {}

    record Policy(String codeSystem, String codeVersion, String diseaseCode, int notifyWithinHours) {}
    record Sample(String codeSystem, String codeVersion, String conditionCode, Integer hoursToNotify) {}
    /** onTime is null when the sample did not match or carries no notification time. */
    record Outcome(boolean match, Boolean onTime) {}

    static Outcome evaluate(Policy p, Sample s) {
        boolean match = p.codeSystem().equals(s.codeSystem()) && p.codeVersion().equals(s.codeVersion()) && p.diseaseCode().equals(s.conditionCode());
        Boolean onTime = match && s.hoursToNotify() != null ? s.hoursToNotify() <= p.notifyWithinHours() : null;
        return new Outcome(match, onTime);
    }

    static boolean passes(Outcome o, boolean expectMatch, Boolean expectOnTime) {
        if (o.match() != expectMatch) return false;
        return expectOnTime == null || expectOnTime.equals(o.onTime());
    }
}
