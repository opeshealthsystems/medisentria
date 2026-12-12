package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import com.opeshealth.medisentria.reporting.PopulationService.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-02-T01..T03 against PostgreSQL. Synthetic areas and figures only. */
class PopulationServiceIntegrationTest extends FoundationTestBase {
    @Autowired PopulationService svc;
    @Autowired GeographyService geography;

    private record Ctx(UUID tenant, String steward, String reviewer, String analyst, String geoSteward) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("pst"), subject("rev"), subject("ana"), subject("geo"));
        grant(t, c.steward(), "population_steward", "population_denominators"); grant(t, c.reviewer(), "report_reviewer", "population_denominators"); grant(t, c.analyst(), "analyst", "population_denominators");
        String gs = c.geoSteward(), gr = subject("gr");
        grant(t, gs, "registry_steward", "registry_management"); grant(t, gr, "government_reviewer", "registry_management");
        UUID v = UUID.randomUUID();
        geography.importVersion(c.as(gs), new ImportCommand(v, "CM", "authority:syn", LocalDate.of(2024, 1, 1), List.of(
            new UnitInput("REGION", "SYN-R1", "R", null, LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D1", "D1", "SYN-R1", LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D2", "D2", "SYN-R1", LocalDate.of(2020, 1, 1), null))));
        geography.publish(c.as(gr), v, "approval:geo");
        return c;
    }
    private static LineInput ln(String area, String band, String sex, long pop) { return new LineInput(area, band, sex, pop, Math.max(0, pop - 20), pop + 20); }
    private static List<LineInput> d1Lines(long f, long m) { return List.of(ln("SYN-D1", "0-4", "female", f), ln("SYN-D1", "0-4", "male", m), ln("SYN-D1", "0-4", "all", f + m)); }
    private ProposeCommand est(UUID id, int year, List<LineInput> lines) { return new ProposeCommand(id, year, "ESTIMATE", "census:synthetic-2020", "cohort-component, synthetic", null, new BigDecimal("95"), null, null, lines); }
    private ProposeCommand fix(UUID id, UUID old, List<LineInput> lines) { return new ProposeCommand(id, 2022, "ESTIMATE", "census:synthetic-2020 corrected", "cohort-component, synthetic", null, new BigDecimal("95"), old, "reconciled with registry counts", lines); }
    private VersionView approved(Ctx c, ProposeCommand cmd) { svc.propose(c.as(c.steward()), cmd); return svc.decide(c.as(c.reviewer()), cmd.versionId(), "APPROVE", "approval:pop"); }

    @Test void proposedApprovedAndUsedAsDenominator() { // MS-02-T01
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        var v = svc.propose(c.as(c.steward()), est(id, 2022, d1Lines(5000, 5200)));
        assertEquals("PROPOSED", v.state()); assertFalse(v.projection()); assertEquals(3, v.lineCount()); assertEquals(64, v.contentHash().length()); assertEquals(0, new BigDecimal("95.0").compareTo(v.confidenceLevel()));
        assertEquals(v, svc.propose(c.as(c.steward()), est(id, 2022, d1Lines(5000, 5200))), "replay returns the stored version");
        assertNull(svc.approvedDenominator(c.as(c.steward()).scope(), "SYN-D1", "0-4", "female", 2022), "a proposed version is not a denominator");
        assertFalse(svc.lookup(c.as(c.analyst()), "SYN-D1", "0-4", "female", 2022).available());
        var a = svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:pop");
        assertEquals("APPROVED", a.state()); assertEquals(c.reviewer(), a.decidedBy()); assertEquals(a, svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:pop"), "replay");
        var d = svc.approvedDenominator(c.as(c.steward()).scope(), "SYN-D1", "0-4", "female", 2022);
        assertEquals(5000L, d.population()); assertEquals(4980L, d.ciLower()); assertEquals(5020L, d.ciUpper()); assertEquals(id, d.versionId()); assertEquals("ESTIMATE", d.kind());
        assertNull(svc.approvedDenominator(c.as(c.steward()).scope(), "SYN-D1", "5-14", "female", 2022), "missing is null, never zero");
        assertNull(svc.approvedDenominator(c.as(c.steward()).scope(), "SYN-D1", "0-4", "female", 2021), "another year is missing");
        var lk = svc.lookup(c.as(c.analyst()), "SYN-D1", "0-4", "male", 2022);
        assertTrue(lk.available()); assertEquals(5200L, lk.line().population()); assertEquals("census:synthetic-2020", lk.source());
        assertEquals(1, svc.list(c.as(c.analyst())).size()); assertEquals(3, svc.detail(c.as(c.analyst()), id).lines().size());
        var rep = svc.report(c.as(c.analyst()), 5);
        assertEquals(3, rep.totalAreas()); assertEquals(1, rep.coveredAreas()); assertEquals(List.of("SYN-D2", "SYN-R1"), rep.uncoveredAreas()); assertEquals(0, new BigDecimal("33.3").compareTo(rep.coveragePercent()));
        assertEquals(0, rep.pendingVersions()); assertEquals(1, rep.approvedVersions());
    }

    @Test void invariantNegatives() { // MS-02-T02
        Ctx c = ctx(); UUID id = UUID.randomUUID(); Principal steward = c.as(c.steward());
        svc.propose(steward, est(id, 2022, d1Lines(5000, 5200)));
        // Not by the proposer, even holding the approver role; step-up required; the steward role cannot decide.
        String dual = subject("dual"); grant(c.tenant(), dual, "population_steward", "population_denominators"); grant(c.tenant(), dual, "report_reviewer", "population_denominators");
        UUID own = UUID.randomUUID(); svc.propose(c.as(dual), est(own, 2023, d1Lines(5100, 5300)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(dual), own, "APPROVE", "approval:x"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_POPULATION"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:x"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(steward, id, "APPROVE", "approval:x"));
        assertEquals("PROPOSED", svc.detail(steward, id).state());
        // Invented area, future estimate, zero estimate, bad interval, overlapping bands, projection without method.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, est(UUID.randomUUID(), 2022, List.of(ln("INVENTED", "0-4", "all", 100)))));
        assertEquals(1, denials(c.tenant(), "GEOGRAPHY_NOT_EFFECTIVE"));
        int next = LocalDate.now(ZoneOffset.UTC).getYear() + 1;
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, est(UUID.randomUUID(), next, d1Lines(5000, 5200))));
        assertEquals(1, denials(c.tenant(), "ESTIMATE_FOR_FUTURE_YEAR"));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, est(UUID.randomUUID(), 2022, List.of(ln("SYN-D1", "0-4", "all", 0)))));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, est(UUID.randomUUID(), 2022, List.of(new LineInput("SYN-D1", "0-4", "all", 100L, 120L, 130L)))));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, est(UUID.randomUUID(), 2022, List.of(ln("SYN-D1", "0-9", "all", 100), ln("SYN-D1", "5-14", "all", 100)))));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, new ProposeCommand(UUID.randomUUID(), next, "PROJECTION", "src", "m", null, new BigDecimal("90"), null, null, d1Lines(5000, 5200))));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, new ProposeCommand(UUID.randomUUID(), 2022, "ESTIMATE", "src", "m", "x", new BigDecimal("90"), null, null, d1Lines(5000, 5200))));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(steward, new ProposeCommand(UUID.randomUUID(), 2022, "ESTIMATE", "src", "m", null, new BigDecimal("20"), null, null, d1Lines(5000, 5200))));
        // A rejected version never becomes a denominator and cannot be decided again.
        svc.decide(c.as(c.reviewer()), id, "REJECT", "approval:no");
        assertNull(svc.approvedDenominator(steward.scope(), "SYN-D1", "0-4", "female", 2022));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:late"));
        // Records are append-only.
        assertThrows(Exception.class, () -> adminSql("update pop_line set population=1 where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("delete from pop_event where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,?,?,?,0,0,0)", c.tenant(), id, "SYN-D2", "0-4", "all"));
    }

    @Test void correctionsProjectionsSuppressionAndOverlap() { // MS-02-T02/T03 rules
        Ctx c = ctx(); UUID v1 = UUID.randomUUID(); Principal steward = c.as(c.steward());
        approved(c, est(v1, 2022, d1Lines(5000, 5200)));
        // A second approved version for the same cells and year is refused unless it is a correction.
        UUID dup = UUID.randomUUID(); svc.propose(steward, est(dup, 2022, d1Lines(5001, 5201)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), dup, "APPROVE", "approval:dup"));
        assertEquals(1, denials(c.tenant(), "OVERLAPS_APPROVED_VERSION"));
        // A correction must cover every cell of what it replaces, the same year and kind, and name an approved target.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, fix(UUID.randomUUID(), v1, List.of(ln("SYN-D1", "0-4", "female", 5050)))));
        assertEquals(1, denials(c.tenant(), "CORRECTION_INCOMPLETE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, fix(UUID.randomUUID(), dup, d1Lines(5050, 5250))));
        assertEquals(1, denials(c.tenant(), "SUPERSEDED_VERSION_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, new ProposeCommand(UUID.randomUUID(), 2021, "ESTIMATE", "s", "m", null, new BigDecimal("95"), v1, "why", d1Lines(5050, 5250))));
        assertEquals(1, denials(c.tenant(), "CORRECTION_MISMATCH"));
        UUID v2 = UUID.randomUUID(); svc.propose(steward, fix(v2, v1, d1Lines(5050, 5250)));
        assertEquals(5000L, svc.approvedDenominator(steward.scope(), "SYN-D1", "0-4", "female", 2022).population(), "until approved the old version still applies");
        var a2 = svc.decide(c.as(c.reviewer()), v2, "APPROVE", "approval:fix");
        assertEquals(v1, a2.supersedesVersionId());
        assertEquals(5050L, svc.approvedDenominator(steward.scope(), "SYN-D1", "0-4", "female", 2022).population());
        var old = svc.detail(steward, v1);
        assertTrue(old.superseded()); assertEquals("APPROVED", old.state()); assertEquals(3, old.lines().size(), "the old version is retained");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(steward, fix(UUID.randomUUID(), v1, d1Lines(5060, 5260))));
        assertEquals(1, denials(c.tenant(), "ALREADY_SUPERSEDED"));
        var rep = svc.report(c.as(c.analyst()), 1);
        assertEquals(1, rep.approvedVersions()); assertEquals(1, rep.supersededVersions()); assertEquals(1, rep.pendingVersions()); assertEquals(List.of(dup), rep.pendingVersionIds());
        assertEquals(1, rep.staleVersions().size(), "2022 is more than 1 year old"); assertTrue(svc.report(c.as(c.analyst()), 50).staleVersions().isEmpty());
        // A projection is labelled with its method; an estimate for the same year wins over it.
        int future = LocalDate.now(ZoneOffset.UTC).getYear() + 3;
        UUID pr = UUID.randomUUID();
        var pv = approved(c, new ProposeCommand(pr, future, "PROJECTION", "census:synthetic-2020", "cohort", "linear growth 2.5 percent a year", new BigDecimal("80"), null, null, d1Lines(6000, 6200)));
        assertTrue(pv.projection()); assertEquals("linear growth 2.5 percent a year", pv.projectionMethod());
        var d = svc.approvedDenominator(steward.scope(), "SYN-D1", "0-4", "female", future);
        assertEquals("PROJECTION", d.kind()); assertEquals("linear growth 2.5 percent a year", d.projectionMethod());
        assertEquals("PROJECTION", svc.lookup(c.as(c.analyst()), "SYN-D1", "0-4", "female", future).kind());
        // A small cell and the totals of its area are suppressed in outputs; the approved denominator itself is the real figure for other modules.
        UUID sm = UUID.randomUUID();
        approved(c, est(sm, 2020, List.of(ln("SYN-D2", "0-4", "female", 3), ln("SYN-D2", "0-4", "male", 400), ln("SYN-D2", "0-4", "all", 403))));
        var shown = svc.detail(c.as(c.analyst()), sm).lines();
        assertEquals(3, shown.stream().filter(x -> x.suppressed() ? x.population() == null : x.population() != null).count());
        assertEquals(2, shown.stream().filter(LineView::suppressed).count()); assertEquals(400L, shown.stream().filter(x -> x.sex().equals("male")).findFirst().orElseThrow().population());
        var lk = svc.lookup(c.as(c.analyst()), "SYN-D2", "0-4", "female", 2020);
        assertTrue(lk.available()); assertTrue(lk.line().suppressed()); assertNull(lk.line().population());
        assertEquals(3L, svc.approvedDenominator(steward.scope(), "SYN-D2", "0-4", "female", 2020).population());
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-02-T03
        Ctx c = ctx(); Ctx other = ctx(); UUID id = UUID.randomUUID();
        svc.propose(c.as(c.steward()), est(id, 2022, d1Lines(5000, 5200)));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(c.as(c.steward()), est(id, 2022, d1Lines(5001, 5200))));
        assertEquals(1, adminCount("select count(*) from pop_version where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.analyst()), id));
        svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:pop");
        assertNull(svc.approvedDenominator(other.as(other.steward()).scope(), "SYN-D1", "0-4", "female", 2022), "another tenant has no such denominator");
        assertEquals(0, svc.list(other.as(other.analyst())).size());
        String nobody = subject("nob"); String other2 = subject("fac"); grant(c.tenant(), other2, "facility_registrar", "registry_management");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(c.as(nobody)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(c.as(other2)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.propose(c.as(c.analyst()), est(UUID.randomUUID(), 2022, d1Lines(5000, 5200))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(c.as(nobody), 5));
        assertThrows(IllegalArgumentException.class, () -> svc.report(c.as(c.analyst()), 0));
    }

    @Test void eachEstimateRecordsTheGeographyVersionItsAreasWereCheckedAgainst() { // MS-02-T03 (geography version gap)
        Ctx c = ctx();
        UUID geo = geography.report(c.as(c.geoSteward())).versions().getFirst().versionId();
        var v = svc.propose(c.as(c.steward()), est(UUID.randomUUID(), 2022, d1Lines(5000, 5200)));
        assertEquals(geo, v.geographyVersionId());
        assertEquals(geo, svc.decide(c.as(c.reviewer()), v.versionId(), "APPROVE", "approval:pop").geographyVersionId(), "kept through the decision");
    }

    @Test void areaCodesAreLoadedFromTheSameGeographyVersionThatIsRecorded() { // MS-02-T03 (one version resolved once)
        Ctx c = ctx();
        UUID old = geography.report(c.as(c.geoSteward())).versions().getFirst().versionId();
        String gr = subject("gr2"); grant(c.tenant(), gr, "government_reviewer", "registry_management");
        UUID next = UUID.randomUUID();
        geography.importVersion(c.as(c.geoSteward()), new ImportCommand(next, "CM", "authority:syn2", LocalDate.of(2025, 1, 1), List.of(
            new UnitInput("REGION", "SYN-R1", "R", null, LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D9", "D9", "SYN-R1", LocalDate.of(2020, 1, 1), null))));
        geography.publish(c.as(gr), next, "approval:geo2");
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        assertTrue(geography.effectiveCodes(principal(c.tenant(), c.steward()).scope(), old, today).contains("SYN-D1"), "codes come from the named version, not the newest");
        assertFalse(geography.effectiveCodes(principal(c.tenant(), c.steward()).scope(), next, today).contains("SYN-D1"));
        var v = svc.propose(c.as(c.steward()), est(UUID.randomUUID(), 2022, List.of(ln("SYN-D9", "0-4", "all", 900))));
        assertEquals(next, v.geographyVersionId(), "the recorded version is the one whose codes validated the areas");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.steward()), est(UUID.randomUUID(), 2022, d1Lines(5000, 5200))), "an area absent from the recorded version is refused");
    }
}
