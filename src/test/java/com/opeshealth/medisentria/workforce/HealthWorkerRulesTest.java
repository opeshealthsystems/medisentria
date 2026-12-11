package com.opeshealth.medisentria.workforce;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class HealthWorkerRulesTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    @Test void invitationIsNotVerificationAndExpiredOrRevokedLicencesAreNotValid() {
        assertEquals("UNVERIFIED", HealthWorkerRules.licenceStatus(false, false, TODAY.plusYears(1), TODAY));
        assertEquals("VALID", HealthWorkerRules.licenceStatus(true, false, TODAY, TODAY));
        assertEquals("EXPIRED", HealthWorkerRules.licenceStatus(true, false, TODAY.minusDays(1), TODAY));
        assertEquals("EXPIRED", HealthWorkerRules.licenceStatus(true, false, null, TODAY), "missing expiry is never valid");
        assertEquals("REVOKED", HealthWorkerRules.licenceStatus(true, true, TODAY.plusYears(1), TODAY));
    }

    @Test void invalidLicenceBlocksRestrictedSignatureButNotEmergencyEscalation() {
        assertEquals("ALLOWED", HealthWorkerRules.authority("ACTIVE", "VALID", "RESTRICTED_SIGNATURE"));
        assertEquals("LICENCE_NOT_VALID", HealthWorkerRules.authority("ACTIVE", "EXPIRED", "RESTRICTED_SIGNATURE"));
        assertEquals("LICENCE_NOT_VALID", HealthWorkerRules.authority("ACTIVE", "REVOKED", "RESTRICTED_SIGNATURE"));
        assertEquals("ALLOWED", HealthWorkerRules.authority("ACTIVE", "EXPIRED", "EMERGENCY_ESCALATION"));
        assertEquals("ALLOWED", HealthWorkerRules.authority("ACTIVE", "REVOKED", "EMERGENCY_ESCALATION"));
        assertEquals("NO_ACTIVE_ASSIGNMENT", HealthWorkerRules.authority("VERIFIED", "VALID", "RESTRICTED_SIGNATURE"));
        assertEquals("NOT_VERIFIED", HealthWorkerRules.authority("INVITED", "UNVERIFIED", "EMERGENCY_ESCALATION"));
        assertEquals("ASSIGNMENT_REVOKED", HealthWorkerRules.authority("REVOKED", "VALID", "EMERGENCY_ESCALATION"));
        assertThrows(IllegalArgumentException.class, () -> HealthWorkerRules.authority("ACTIVE", "VALID", "OTHER"));
    }

    @Test void expiringWindow() {
        assertTrue(HealthWorkerRules.expiringWithin(TODAY, TODAY, 30));
        assertTrue(HealthWorkerRules.expiringWithin(TODAY.plusDays(30), TODAY, 30));
        assertFalse(HealthWorkerRules.expiringWithin(TODAY.plusDays(31), TODAY, 30));
        assertFalse(HealthWorkerRules.expiringWithin(TODAY.minusDays(1), TODAY, 30));
        assertFalse(HealthWorkerRules.expiringWithin(null, TODAY, 30));
    }
}
