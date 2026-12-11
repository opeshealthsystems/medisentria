package com.opeshealth.medisentria.workforce;

import java.time.LocalDate;

/** Pure CORE-04 rules: licence status and what a licence status permits. */
public final class HealthWorkerRules {
    private HealthWorkerRules() {}

    /** Days before expiry at which a licence or assignment is reported as expiring. */
    public static final int EXPIRING_DAYS = 30;

    /** UNVERIFIED (never verified: an invitation is not verification), REVOKED, EXPIRED or VALID. */
    public static String licenceStatus(boolean verified, boolean revokedSinceVerification, LocalDate expiry, LocalDate today) {
        if (!verified) return "UNVERIFIED";
        if (revokedSinceVerification) return "REVOKED";
        if (expiry == null || expiry.isBefore(today)) return "EXPIRED";
        return "VALID";
    }

    /**
     * Whether a worker may perform an action class. Restricted signatures need an active assignment and a valid licence. Essential emergency escalation is never blocked
     * by licence status, only by the worker having left (revoked assignment) or never having been verified.
     */
    public static String authority(String workerStatus, String licenceStatus, String actionClass) {
        if ("REVOKED".equals(workerStatus)) return "ASSIGNMENT_REVOKED";
        if ("INVITED".equals(workerStatus)) return "NOT_VERIFIED";
        return switch (actionClass) {
            case "EMERGENCY_ESCALATION" -> "ALLOWED";
            case "RESTRICTED_SIGNATURE" -> !"ACTIVE".equals(workerStatus) ? "NO_ACTIVE_ASSIGNMENT" : "VALID".equals(licenceStatus) ? "ALLOWED" : "LICENCE_NOT_VALID";
            default -> throw new IllegalArgumentException("Invalid actionClass");
        };
    }

    public static boolean expiringWithin(LocalDate date, LocalDate today, int days) { return date != null && !date.isBefore(today) && !date.isAfter(today.plusDays(days)); }
}
