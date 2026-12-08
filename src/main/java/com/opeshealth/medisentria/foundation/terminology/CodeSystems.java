package com.opeshealth.medisentria.foundation.terminology;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Code system identifiers and code-format checks. System URIs and the per-system code patterns are adapted from
 * HealthCore TerminologyService (LOINC, SNOMED, ICD-10, ICD-11, RxNorm, ATC, CVX, UCUM; commit pinned in
 * docs/engineering/healthcore-reuse-inventory.md). Added here: ICD-10-CM as a distinct system, the edition declaration
 * and a structural guard so WHO ICD-10 and ICD-10-CM can never be conflated.
 */
public final class CodeSystems {
    private CodeSystems() {}
    public static final String LOINC = "http://loinc.org";
    public static final String SNOMED = "http://snomed.info/sct";
    public static final String ICD10_WHO = "http://hl7.org/fhir/sid/icd-10";
    public static final String ICD10_CM = "http://hl7.org/fhir/sid/icd-10-cm";
    public static final String ICD11 = "http://id.who.int/icd/release/11/mms";
    public static final String RXNORM = "http://www.nlm.nih.gov/research/umls/rxnorm";
    public static final String ATC = "http://www.whocc.no/atc";
    public static final String CVX = "http://hl7.org/fhir/sid/cvx";
    public static final String UCUM = "http://unitsofmeasure.org";

    private static final Pattern ICD10 = Pattern.compile("[A-TV-Z][0-9][0-9AB](?:\\.[0-9A-TV-Z]{1,4})?");
    static final Map<String, Pattern> PATTERNS = Map.of(
        LOINC, Pattern.compile("(\\d{1,7})-(\\d)"),
        SNOMED, Pattern.compile("\\d{6,18}"),
        ICD10_WHO, ICD10,
        ICD10_CM, ICD10,
        ICD11, Pattern.compile("[0-9A-Z]{2,8}(?:\\.[0-9A-Z]{1,4})?(?:/[0-9A-Z.]+)?"),
        RXNORM, Pattern.compile("\\d{1,9}"),
        ATC, Pattern.compile("[A-Z]\\d{2}[A-Z]{2}\\d{2}"),
        CVX, Pattern.compile("\\d{1,4}"));
    /** Edition each system must declare, so the same code strings under different editions are never merged. */
    static final Map<String, String> EDITION = Map.of(ICD10_WHO, "WHO_ICD10", ICD10_CM, "ICD10_CM");
    static final String DEFAULT_EDITION = "STANDARD";
    static final Set<String> SYSTEMS = PATTERNS.keySet();

    public static boolean known(String systemUri) { return systemUri != null && SYSTEMS.contains(systemUri); }

    /** @return null when acceptable, otherwise a reason code. */
    public static String problem(String systemUri, String edition, String code) {
        if (!known(systemUri)) return "MISSING_OR_UNKNOWN_CODE_SYSTEM";
        if (!EDITION.getOrDefault(systemUri, DEFAULT_EDITION).equals(edition)) return "CODE_SYSTEM_EDITION_CONFLATION";
        if (code == null || !PATTERNS.get(systemUri).matcher(code).matches()) return "INVALID_CODE_FORMAT";
        // WHO ICD-10 has at most five characters after the category; longer codes (7th-character extensions) are ICD-10-CM.
        if (ICD10_WHO.equals(systemUri) && code.replace(".", "").length() > 5) return "CODE_SYSTEM_EDITION_CONFLATION";
        return null;
    }
}
