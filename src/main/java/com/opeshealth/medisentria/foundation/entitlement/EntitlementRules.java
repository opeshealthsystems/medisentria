package com.opeshealth.medisentria.foundation.entitlement;

import java.time.LocalDate;
import java.util.Set;

/**
 * Pure CORE-13 rules. Commercial entitlement is distinct from clinical benefits: only catalogue product features can be licensed. Urgent and statutory channels are never
 * licensable and never blocked by an unpaid or expired subscription; when commercial access is unavailable the defined fallback is STATUTORY_ONLY.
 */
public final class EntitlementRules {
    private EntitlementRules() {}

    public static final int EXPIRING_DAYS = 30;
    public static final String FALLBACK = "STATUTORY_ONLY";
    /** Commercial product features that a plan may license. */
    public static final Set<String> FEATURES = Set.of("analytics_workspace", "advanced_dashboards", "api_access", "bulk_export", "research_workspace", "custom_forms", "sms_notifications");
    /** Urgent and statutory channels: always available, so they can neither be licensed nor withheld. */
    public static final Set<String> PROTECTED = Set.of("statutory_reporting", "disease_notification", "urgent_alerts", "emergency_escalation");
    /** Clinical or patient benefit codes, which belong to benefit programmes and never to a SaaS entitlement. */
    public static final Set<String> CLINICAL = Set.of("clinical_benefit", "patient_coverage", "insurance_benefit", "treatment_benefit");

    /** Why a feature code cannot be licensed, or null when it can. Unknown codes are an input error. */
    public static String featureRefusal(String feature) {
        if (PROTECTED.contains(feature)) return "PROTECTED_CHANNEL_NOT_LICENSABLE";
        if (CLINICAL.contains(feature)) return "CLINICAL_BENEFIT_NOT_ENTITLEMENT";
        if (!FEATURES.contains(feature)) throw new IllegalArgumentException("Invalid feature");
        return null;
    }

    /** Whether a feature is available now. Protected channels are always available, whatever the commercial state. */
    public static String access(String feature, String status, boolean paymentLapsed, LocalDate from, LocalDate to, Set<String> features, LocalDate today) {
        if (PROTECTED.contains(feature)) return "PROTECTED_CHANNEL";
        if (status == null) return "NO_ENTITLEMENT";
        if (!"ACTIVE".equals(status)) return "NOT_ACTIVE";
        if (today.isBefore(from) || today.isAfter(to)) return "OUTSIDE_VALIDITY";
        if (paymentLapsed) return "PAYMENT_LAPSED";
        if (!features.contains(feature)) return "FEATURE_NOT_INCLUDED";
        return "ALLOWED";
    }

    public static boolean allowed(String reason) { return "ALLOWED".equals(reason) || "PROTECTED_CHANNEL".equals(reason); }

    public static boolean expiringWithin(LocalDate date, LocalDate today, int days) { return date != null && !date.isBefore(today) && !date.isAfter(today.plusDays(days)); }
}
