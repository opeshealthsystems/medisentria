/*
 * =============================================================================
 * Opes HealthCore SDK — Cross-DB Phonetic Encoder & Fellegi-Sunter MPI Matcher
 * Author / Architect : Jude Nshome — Opes Health Systems
 * Email              : nshome@opesware.com
 * Website            : https://www.opeshealthsystems.com
 * Location           : Douala, Cameroon
 * =============================================================================
 */
package com.opeshealth.healthcore.mpi.match;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;

/**
 * Pure-Java phonetic encoder and probabilistic Fellegi-Sunter patient deduplication scorer.
 *
 * <p>Computing phonetic blocking keys in Java eliminates database-extension drift across
 * PostgreSQL ({@code fuzzystrmatch}), Windows SQL Server ({@code SOUNDEX}), and MySQL.</p>
 */
public final class FellegiSunterMatcher {

    /**
     * MEDISENTRIA ADAPTATION: upstream scores against the JPA entity {@code PatientAggregateEntity}. The only change to the algorithm's
     * inputs is this plain record carrying the same five attributes, so the matcher has no persistence dependency. Weights, thresholds
     * and the phonetic key are unchanged from the pinned upstream source.
     */
    public record Person(String familyName, String givenName, java.time.LocalDate birthDate, String gender, String phone) {}

    private FellegiSunterMatcher() {}

    /** Computes an uppercase phonetic key robust against FR/EN spelling variants and diacritics. */
    public static String phoneticKey(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String cleaned = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z]", "");
        if (cleaned.isEmpty()) return "";

        String normalized = cleaned
                .replace("PH", "F")
                .replace("GH", "G")
                .replace("KN", "N")
                .replace("QU", "K")
                .replace("CK", "K")
                .replace("SCH", "S")
                .replace("SH", "S")
                .replace("CH", "X")
                .replace("TH", "T");

        StringBuilder sb = new StringBuilder();
        char prev = 0;
        for (int i = 0; i < normalized.length() && sb.length() < 8; i++) {
            char c = normalized.charAt(i);
            if (c == prev) continue;
            if (i == 0 || "AEIOUYHW".indexOf(c) < 0) {
                sb.append(c);
            }
            prev = c;
        }
        return sb.toString();
    }

    /**
     * Evaluates deterministic + probabilistic Fellegi-Sunter match score in range [0.0, 1.0].
     * Thresholds: {@code >= 0.88 AUTO_MATCH}, {@code >= 0.68 PROBABLE_REVIEW}, {@code < 0.68 NON_MATCH}.
     */
    public static double score(
            String familyName, String givenName, java.time.LocalDate birthDate,
            String gender, String phone, Person candidate) {
        double weight = 0.0;
        if (familyName == null || givenName == null || candidate == null || candidate.familyName() == null || candidate.givenName() == null) return 0.0; // MEDISENTRIA: never throw on missing names; no name means no match

        if (Objects.equals(birthDate, candidate.birthDate())) {
            weight += 0.30;
        } else if (birthDate != null && candidate.birthDate() != null
                && birthDate.getYear() == candidate.birthDate().getYear()) {
            weight += 0.10;
        }

        if (phoneticKey(familyName).equals(phoneticKey(candidate.familyName()))) {
            weight += familyName.equalsIgnoreCase(candidate.familyName()) ? 0.28 : 0.20;
        }
        if (phoneticKey(givenName).equals(phoneticKey(candidate.givenName()))) {
            weight += givenName.equalsIgnoreCase(candidate.givenName()) ? 0.22 : 0.15;
        }
        if (gender != null && gender.equalsIgnoreCase(candidate.gender())) {
            weight += 0.08;
        }
        if (phone != null && !phone.isBlank() && phone.equals(candidate.phone())) {
            weight += 0.12;
        }

        double bounded = Math.min(1.0, weight);
        return Math.round(bounded * 1000.0) / 1000.0;
    }

    public static String classify(double score) {
        if (score >= 0.88) return "AUTO_MATCH";
        if (score >= 0.68) return "PROBABLE_REVIEW";
        return "NON_MATCH";
    }
}
