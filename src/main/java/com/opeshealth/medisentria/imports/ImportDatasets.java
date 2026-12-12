package com.opeshealth.medisentria.imports;

import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.logistics.CommodityService;
import com.opeshealth.medisentria.reporting.PopulationRules;
import com.opeshealth.medisentria.reporting.PopulationService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Catalogue of importable datasets. Only datasets whose owning module already has a governed write path are listed; each commits through that
 * module's service. Registries and aggregates only: no dataset here carries patient-identifiable data.
 */
public final class ImportDatasets {
    private ImportDatasets() {}

    public enum Type { CODE, REF, UUID, DATE, DATETIME, INTEGER, DECIMAL, CHOICE }
    /** Where a row's scope comes from: the whole tenant (area-based registries) or the facility named in a column. */
    public enum ScopeKind { TENANT, FACILITY }

    public record Column(String key, String labelEn, String labelFr, Type type, boolean required, List<String> allowed, String formatEn, String formatFr, String example) {}
    public record Dataset(String code, String titleEn, String titleFr, String descriptionEn, String descriptionFr, Gate.Requirement write, ScopeKind scope, String facilityColumn,
                          List<String> uniqueKey, List<Column> columns) {
        public List<String> keys() { return columns.stream().map(Column::key).toList(); }
        public List<String> example() { return columns.stream().map(Column::example).toList(); }
    }

    static Column col(String key, String en, String fr, Type type, boolean required, String formatEn, String formatFr, String example) {
        return new Column(key, en, fr, type, required, List.of(), formatEn, formatFr, example);
    }
    static Column choice(String key, String en, String fr, boolean required, List<String> allowed, String example) {
        return new Column(key, en, fr, Type.CHOICE, required, allowed, "One of: " + String.join(", ", allowed), "Une valeur parmi : " + String.join(", ", allowed), example);
    }

    public static final String FACILITIES = "facilities";
    public static final String HEALTH_WORKERS = "health-workers";
    public static final String CHW_ROSTER = "community-health-workers";
    public static final String POPULATION = "population-denominators";
    public static final String COMMODITY_STOCK = "commodity-stock";
    /** Cadre recorded for every community health worker roster row. */
    public static final String CHW_CADRE = "CHW";

    private static final Column FACILITY_REF = col("facility_ref", "Facility identifier", "Identifiant de l’établissement", Type.UUID, true,
        "Identifier of a registered facility (UUID shown in the facility registry)", "Identifiant d’un établissement enregistré (UUID affiché dans le registre)", "00000000-0000-4000-8000-000000000001");

    public static final List<Dataset> ALL = List.of(
        new Dataset(FACILITIES, "Facility registry submissions", "Soumissions au registre des établissements",
            "New facility registrations. Each row becomes a submission that a registry steward still verifies and activates.",
            "Nouvelles inscriptions d’établissements. Chaque ligne devient une soumission que le gestionnaire du registre vérifie puis active.",
            FacilityService.REGISTRAR, ScopeKind.TENANT, null, List.of("official_code"), List.of(
                col("official_code", "Official facility code", "Code officiel de l’établissement", Type.CODE, true, "Code from the national authority registry (A-Z, 0-9, . _ -)", "Code du registre national (A-Z, 0-9, . _ -)", "SYN-EXAMPLE-001"),
                col("licence_ref", "Licence reference", "Référence de la licence", Type.REF, true, "Licence document reference", "Référence du document de licence", "licence:SYN-EXAMPLE"),
                col("licence_expiry", "Licence expiry date", "Date d’expiration de la licence", Type.DATE, true, "ISO date YYYY-MM-DD, not in the past", "Date ISO AAAA-MM-JJ, non passée", "2030-12-31"),
                col("geography_code", "Administrative area code", "Code de l’aire administrative", Type.CODE, true, "Code of an area in force in the published geography", "Code d’une aire en vigueur dans la géographie publiée", "CM-SYN-EXAMPLE"),
                col("representative_ref", "Representative reference", "Référence du représentant", Type.REF, true, "Reference of the facility representative", "Référence du représentant de l’établissement", "rep:SYN-EXAMPLE"))),
        new Dataset(HEALTH_WORKERS, "Health worker invitations", "Invitations de personnels de santé",
            "Links practitioners to a facility. Invitation is not verification: a registry steward still verifies each licence.",
            "Rattache des praticiens à un établissement. L’invitation n’est pas une vérification : le gestionnaire du registre vérifie chaque licence.",
            HealthWorkerService.ADMIN, ScopeKind.FACILITY, "facility_ref", List.of("practitioner_ref", "facility_ref"), List.of(
                col("practitioner_ref", "Practitioner reference", "Référence du praticien", Type.REF, true, "Opaque practitioner reference (no names)", "Référence opaque du praticien (sans nom)", "practitioner:SYN-EXAMPLE"),
                FACILITY_REF,
                col("cadre_code", "Cadre code", "Code du corps professionnel", Type.CODE, true, "Cadre code, e.g. NURSE, MIDWIFE, CLINICIAN", "Code du corps, p. ex. NURSE, MIDWIFE, CLINICIAN", "NURSE"))),
        new Dataset(CHW_ROSTER, "Community health worker roster", "Liste des agents de santé communautaires",
            "Community health workers attached to a facility. Recorded with the CHW cadre; supervisors still verify and assign them.",
            "Agents de santé communautaires rattachés à un établissement. Enregistrés avec le corps CHW ; les superviseurs les vérifient puis les affectent.",
            HealthWorkerService.ADMIN, ScopeKind.FACILITY, "facility_ref", List.of("practitioner_ref", "facility_ref"), List.of(
                col("practitioner_ref", "Community health worker reference", "Référence de l’agent communautaire", Type.REF, true, "Opaque reference (no names)", "Référence opaque (sans nom)", "chw:SYN-EXAMPLE"),
                FACILITY_REF)),
        new Dataset(POPULATION, "Population denominators", "Dénominateurs de population",
            "One file is one proposed denominator version. A reviewer other than the proposer still approves it in Population denominators.",
            "Un fichier correspond à une version proposée. Un examinateur autre que le proposant l’approuve ensuite dans Dénominateurs de population.",
            PopulationService.PROPOSE, ScopeKind.TENANT, null, List.of("area_code", "age_band", "sex"), List.of(
                col("reference_year", "Reference year", "Année de référence", Type.INTEGER, true, "Same four-digit year on every row", "Même année à quatre chiffres sur chaque ligne", "2025"),
                choice("kind", "Kind", "Type", true, List.of("ESTIMATE", "PROJECTION"), "ESTIMATE"),
                col("source", "Source", "Source", Type.REF, true, "Same source reference on every row", "Même référence de source sur chaque ligne", "census:SYN-EXAMPLE"),
                col("method", "Method", "Méthode", Type.REF, true, "Same method reference on every row", "Même référence de méthode sur chaque ligne", "method:SYN-EXAMPLE"),
                col("projection_method", "Projection method", "Méthode de projection", Type.REF, false, "Required for PROJECTION, empty for ESTIMATE", "Obligatoire pour PROJECTION, vide pour ESTIMATE", ""),
                col("confidence_level", "Confidence level (%)", "Niveau de confiance (%)", Type.DECIMAL, true, "Between 50 and 99.9, same on every row", "Entre 50 et 99,9, identique sur chaque ligne", "95"),
                col("area_code", "Administrative area code", "Code de l’aire administrative", Type.CODE, true, "Area in force in the published geography", "Aire en vigueur dans la géographie publiée", "CM-SYN-EXAMPLE"),
                col("age_band", "Age band", "Tranche d’âge", Type.REF, true, "e.g. 0-4, 5-14, 15-49, 50+ or all", "p. ex. 0-4, 5-14, 15-49, 50+ ou all", "0-4"),
                choice("sex", "Sex", "Sexe", true, List.copyOf(new TreeSet<>(PopulationRules.SEXES)), "all"),
                col("population", "Population", "Population", Type.INTEGER, true, "Whole number above zero", "Nombre entier supérieur à zéro", "1200"),
                col("ci_lower", "Lower bound", "Borne inférieure", Type.INTEGER, true, "Whole number, not above population", "Nombre entier, au plus égal à la population", "1100"),
                col("ci_upper", "Upper bound", "Borne supérieure", Type.INTEGER, true, "Whole number, not below population", "Nombre entier, au moins égal à la population", "1300"))),
        new Dataset(COMMODITY_STOCK, "Commodity stock snapshots", "Instantanés de stock de produits",
            "Stock observations per product, lot and facility from the source system. Units without an approved conversion are stored but not counted.",
            "Observations de stock par produit, lot et établissement. Les unités sans conversion approuvée sont enregistrées mais non comptées.",
            CommodityService.OFFICER, ScopeKind.FACILITY, "facility_ref", List.of("product_code", "lot_ref", "facility_ref", "source_version"), List.of(
                col("product_code", "Product code", "Code du produit", Type.CODE, true, "Product code from the commodity list", "Code du produit de la liste des produits", "SYN-ACT-EXAMPLE"),
                col("lot_ref", "Lot reference", "Référence du lot", Type.REF, true, "Lot or batch number", "Numéro de lot", "LOT-SYN-EXAMPLE"),
                FACILITY_REF,
                col("quantity", "Quantity", "Quantité", Type.DECIMAL, true, "Zero or more, in the unit below", "Zéro ou plus, dans l’unité ci-dessous", "12"),
                col("unit", "Unit", "Unité", Type.CODE, true, "Unit code, e.g. BOX100", "Code d’unité, p. ex. BOX100", "BOX100"),
                col("observed_at", "Observed at", "Observé le", Type.DATETIME, true, "ISO date-time with zone, e.g. 2026-01-31T08:00:00Z", "Date-heure ISO avec fuseau, p. ex. 2026-01-31T08:00:00Z", "2026-01-31T08:00:00Z"),
                col("source_version", "Source version", "Version source", Type.INTEGER, true, "Increasing number from the source system", "Numéro croissant du système source", "1"),
                col("expiry_date", "Expiry date", "Date de péremption", Type.DATE, false, "ISO date YYYY-MM-DD", "Date ISO AAAA-MM-JJ", "2027-06-30"),
                col("avg_daily_use", "Average daily use", "Consommation journalière moyenne", Type.DECIMAL, false, "Zero or more, in the same unit", "Zéro ou plus, dans la même unité", "2"))));

    public static Optional<Dataset> find(String code) { return ALL.stream().filter(d -> d.code().equals(code)).findFirst(); }

    private static final Pattern INTEGER = Pattern.compile("-?[0-9]{1,15}");
    private static final Pattern DECIMAL = Pattern.compile("-?[0-9]{1,15}([.,][0-9]{1,6})?");

    /** Type and presence problems for one cell, or null. Codes only; never echoes the value. */
    static String typeProblem(Column c, String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) return c.required() ? "REQUIRED" : null;
        try {
            switch (c.type()) {
                case CODE -> Check.match(v, Check.CODE, c.key());
                case REF -> Check.match(v, Check.REF, c.key());
                case UUID -> { java.util.UUID u = java.util.UUID.fromString(v); if (!u.toString().equalsIgnoreCase(v)) return "INVALID_UUID"; }
                case DATE -> LocalDate.parse(v);
                case DATETIME -> Instant.parse(v);
                case INTEGER -> { if (!INTEGER.matcher(v).matches()) return "INVALID_INTEGER"; }
                case DECIMAL -> { if (!DECIMAL.matcher(v).matches()) return "INVALID_NUMBER"; }
                case CHOICE -> { if (!c.allowed().contains(v)) return "NOT_ALLOWED_VALUE"; }
            }
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            return switch (c.type()) { case DATE -> "INVALID_DATE"; case DATETIME -> "INVALID_DATETIME"; case UUID -> "INVALID_UUID"; default -> "INVALID_FORMAT"; };
        }
        return null;
    }
    static BigDecimal decimal(String v) { return v == null || v.isBlank() ? null : new BigDecimal(v.trim().replace(',', '.')); }
}
