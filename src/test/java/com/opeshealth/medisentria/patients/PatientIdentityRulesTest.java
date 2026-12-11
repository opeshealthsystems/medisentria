package com.opeshealth.medisentria.patients;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import com.opeshealth.medisentria.patients.PatientIdentityService.RegisterCommand;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PatientIdentityRulesTest {
    private static RegisterCommand c(String family, String given, String phone) {
        return new RegisterCommand(UUID.randomUUID(), "clinic.alpha", "A-1", "syn-nid", "NID-1", family, given, LocalDate.of(1990, 1, 1), "female", phone);
    }
    @Test void evidenceExplainsEachFieldWithoutScoring() {
        String e = PatientIdentityService.evidence(c("Synthea", "Mireille", null), new Person("Syntea", "mireille", LocalDate.of(1990, 6, 1), "female", "+237600000001"), true);
        assertEquals("family=PHONETIC;given=EXACT;birthDate=SAME_YEAR;gender=SAME;phone=MISSING;identifier=SAME", e);
    }
    @Test void fingerprintIsStableAndContentSensitive() {
        RegisterCommand a = c("A", "B", null);
        assertEquals(PatientIdentityService.fingerprint(a), PatientIdentityService.fingerprint(new RegisterCommand(a.recordId(), a.sourceNamespace(), a.sourcePatientRef(), a.identifierIssuer(), a.identifierValue(), "A ", "B", a.birthDate(), a.gender(), "")));
        assertNotEquals(PatientIdentityService.fingerprint(a), PatientIdentityService.fingerprint(c("A", "C", null)));
    }
    @Test void pseudonymsAreNeverRawIdentifiers() {
        assertTrue(PatientIdentityService.PSEUDONYM.matcher("psn:abcdef1234").matches());
        assertFalse(PatientIdentityService.PSEUDONYM.matcher("NID-SYN-1").matches());
        assertFalse(PatientIdentityService.PSEUDONYM.matcher("psn:short").matches());
    }
}
