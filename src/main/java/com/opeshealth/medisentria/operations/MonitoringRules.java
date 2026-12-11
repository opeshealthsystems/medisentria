package com.opeshealth.medisentria.operations;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Pure CORE-21 rules: SLO burn rate, recovery against the target and the no-personal-data guard for telemetry references. */
public final class MonitoringRules {
    private MonitoringRules() {}

    public static final Set<String> SEVERITIES = Set.of("SEV1", "SEV2", "SEV3", "SEV4");
    public static final Set<String> BLAST_RADII = Set.of("SINGLE_SERVICE", "SINGLE_TENANT", "MULTI_TENANT", "PLATFORM");
    /** Mitigations an SRE is authorised to apply. Anything else (for example direct data edits) is not a mitigation. */
    public static final Set<String> MITIGATIONS = Set.of("ROLLBACK", "SCALE_OUT", "FAILOVER", "RATE_LIMIT", "RESTART", "FEATURE_DISABLE");

    private static final Pattern DIGITS = Pattern.compile(".*\\d{7,}.*");
    private static final Pattern MARKERS = Pattern.compile(".*(patient|psn:|nid|mrn|person|name|birth|phone|email|@|encounter|invoice|payment|account-no|iban).*");

    /** True when a telemetry reference looks like personal, clinical or financial data: long digit runs, contact details or record markers. */
    public static boolean looksPersonal(String value) {
        if (value == null) return false;
        String v = value.toLowerCase(Locale.ROOT);
        return DIGITS.matcher(v).matches() || MARKERS.matcher(v).matches();
    }

    /** Error-budget burn rate: observed error rate divided by the budget the SLO allows. 1.0 consumes the budget exactly over the window. */
    public static double burnRate(double target, double observed) {
        if (!(target > 0 && target < 1) || observed < 0 || observed > 1) throw new IllegalArgumentException("Invalid SLO values");
        return Math.round((1 - observed) / (1 - target) * 100.0) / 100.0;
    }

    public static boolean breached(double target, double observed) { return observed < target; }

    /** Recovery is demonstrated only when the measured value meets the SLO target again. */
    public static boolean recovered(double target, double measured) { return measured >= target; }
}
