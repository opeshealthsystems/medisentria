package com.opeshealth.healthcore.mpi.match;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** MEDISENTRIA-authored tests of the adapted HealthCore matcher (synthetic people only). */
class FellegiSunterMatcherTest {
    static final LocalDate D = LocalDate.of(2024, 3, 9);
    static double score(String fam, String giv, LocalDate d, String g, String ph, Person c) { return FellegiSunterMatcher.score(fam, giv, d, g, ph, c); }

    @Test void phoneticKeyIgnoresAccentsCaseAndCommonSpellingVariants() {
        assertEquals(FellegiSunterMatcher.phoneticKey("Mbarga"), FellegiSunterMatcher.phoneticKey("MBARGA"));
        assertEquals(FellegiSunterMatcher.phoneticKey("Étienne"), FellegiSunterMatcher.phoneticKey("Etienne"));
        assertEquals(FellegiSunterMatcher.phoneticKey("Philippe"), FellegiSunterMatcher.phoneticKey("Filipe"));
        assertEquals("", FellegiSunterMatcher.phoneticKey("  "));
        assertEquals("", FellegiSunterMatcher.phoneticKey(null));
    }

    @Test void identicalPeopleAutoMatchAndDifferentPeopleDoNot() {
        Person a = new Person("Mbarga", "Amina", D, "female", "670000001");
        assertEquals("AUTO_MATCH", FellegiSunterMatcher.classify(score("Mbarga", "Amina", D, "female", "670000001", a)));
        assertEquals("NON_MATCH", FellegiSunterMatcher.classify(score("Tchoua", "Paul", LocalDate.of(2019, 1, 1), "male", "670000009", a)));
    }

    @Test void twinsWithTheSameFamilyBirthDateAndPhoneAreOnlyAReviewCaseNeverAnAutomaticMatch() {
        Person amina = new Person("Mbarga", "Amina", D, "female", "670000001");
        double s = score("Mbarga", "Amira", D, "female", "670000001", amina); // different given name
        assertEquals("PROBABLE_REVIEW", FellegiSunterMatcher.classify(s), "score " + s);
    }

    @Test void missingNamesNeverMatchOrThrow() {
        assertEquals(0.0, score(null, "Amina", D, "female", null, new Person("Mbarga", "Amina", D, "female", null)));
        assertEquals(0.0, score("Mbarga", "Amina", D, "female", null, new Person(null, null, D, "female", null)));
    }
}
