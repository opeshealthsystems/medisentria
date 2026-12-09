package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.IndicatorService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-33-T01..T03 against PostgreSQL. Figures are made real through the owning modules (synthetic data only). */
class IndicatorServiceIntegrationTest extends FoundationTestBase {
    @Autowired IndicatorService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;

    private record Ctx(UUID tenant, String steward, String reviewer, String analyst, String vaccinator) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("stw"), subject("rev"), subject("ana"), subject("vac"));
        grant(t, c.steward(), "indicator_steward", "national_indicators"); grant(t, c.reviewer(), "report_reviewer", "national_indicators"); grant(t, c.analyst(), "analyst", "national_indicators");
        grant(t, c.vaccinator(), "vaccinator", "immunisation_programme");
        return c;
    }
    private void configureSources(Ctx c) {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme", "immunisation_programme")) grant(c.tenant(), s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(c.as(a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(c.as(b), pol, "APPROVE", "approval:x");
        UUID def = UUID.randomUUID(); malaria.proposeDefinition(c.as(a), def, pol); malaria.decideDefinition(c.as(b), def, "APPROVE", "approval:y");
        UUID sch = UUID.randomUUID();
        immunisation.proposeSchedule(c.as(a), new ImmunisationService.ScheduleCommand(sch, "s", "v1", List.of(new ImmunisationService.DoseRule("PENTA", 1, 0, null, 10, 5)))); immunisation.decideSchedule(c.as(b), sch, "APPROVE", "approval:z");
    }
    private static final String[] FAMILY = { "Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel" };
    private static final String[] GIVEN = { "Anna", "Brice", "Chloe", "Didier", "Estelle", "Fabrice", "Gisele", "Hugues" };
    /** Registers people and gives the first {@code dosed} of them one dose, so IMMUNISATION_PEOPLE = people and IMMUNISATION_ACTIVE_DOSES = dosed. */
    private void recordPeople(Ctx c, int people, int dosed) {
        for (int i = 0; i < people; i++) {
            var reg = immunisation.registerPerson(c.as(c.vaccinator()), new ImmunisationService.PersonCommand(UUID.randomUUID(), FAMILY[i], GIVEN[i], LocalDate.now().minusDays(200 + 37L * i), i % 2 == 0 ? "female" : "male", "67000010" + i), null);
            if (i < dosed) immunisation.recordDose(c.as(c.vaccinator()), reg.personId(), new ImmunisationService.DoseCommand(UUID.randomUUID(), "PENTA", 1, Instant.now().minus(Duration.ofDays(100)), "batch:B1", "facility:synthetic-1", "ADMINISTERED", "evidence:card-" + UUID.randomUUID()));
        }
    }
    private DefineCommand def(UUID id, String key, int version, String num, String den, List<String> ex) { return new DefineCommand(id, key, version, "Dose coverage", num, den, ex, "PERCENT", "% of registered people", "ref:synthetic-methods-note"); }
    private DefineCommand coverage(UUID id, int version) { return def(id, "dose-coverage", version, "IMMUNISATION_ACTIVE_DOSES", "IMMUNISATION_PEOPLE", List.of()); }
    private FixtureCommand fx(Long n, Long d, Long e, String status, String expected) { return new FixtureCommand(UUID.randomUUID(), "sample", n, d, e, status, expected == null ? null : new BigDecimal(expected)); }
    private IndicatorView published(Ctx c, UUID id, DefineCommand cmd) {
        svc.define(c.as(c.steward()), cmd);
        svc.addFixture(c.as(c.steward()), id, fx(6L, 8L, 0L, "VALUE", "75.0")); svc.addFixture(c.as(c.steward()), id, fx(1L, 0L, 0L, "UNDEFINED", null));
        return svc.decide(c.as(c.reviewer()), id, "PUBLISH", "approval:pub");
    }

    @Test void definedTestedPublishedAndSnapshottedFromRealFigures() { // MS-33-T01
        Ctx c = ctx(); configureSources(c); recordPeople(c, 8, 6); UUID id = UUID.randomUUID();
        var d = svc.define(c.as(c.steward()), coverage(id, 1));
        assertEquals("DRAFT", d.state()); assertEquals(64, d.formulaHash().length()); assertEquals(d, svc.define(c.as(c.steward()), coverage(id, 1)), "replay changes nothing");
        svc.addFixture(c.as(c.steward()), id, fx(6L, 8L, 0L, "VALUE", "75.0")); svc.addFixture(c.as(c.steward()), id, fx(5L, 10L, 2L, "VALUE", "62.5"));
        var tested = svc.addFixture(c.as(c.steward()), id, fx(3L, null, 0L, "UNDEFINED", null));
        assertEquals(3, tested.fixtures().size()); assertTrue(tested.fixtures().stream().allMatch(FixtureView::passed));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.generate(c.as(c.steward()), UUID.randomUUID(), id, "2026-11"), "a draft cannot be snapshotted");
        assertEquals(1, denials(c.tenant(), "INDICATOR_NOT_PUBLISHED"));
        assertEquals("PUBLISHED", svc.decide(c.as(c.reviewer()), id, "PUBLISH", "approval:pub").state());
        assertEquals("PUBLISHED", svc.decide(c.as(c.reviewer()), id, "PUBLISH", "approval:pub").state(), "replay");
        UUID snap = UUID.randomUUID();
        var s = svc.generate(c.as(c.steward()), snap, id, "2026-11");
        assertEquals("VALUE", s.status()); assertEquals(6L, s.numerator()); assertEquals(8L, s.denominator()); assertEquals(0L, s.excluded());
        assertEquals(0, new BigDecimal("75.0").compareTo(s.value())); assertEquals(3, s.feeds().size()); assertEquals(1, s.version()); assertEquals(64, s.definitionHash().length());
        assertEquals(s, svc.generate(c.as(c.steward()), snap, id, "2026-11"), "replay returns the stored snapshot");
        assertEquals(s, svc.snapshotDetail(c.as(c.analyst()), snap)); assertEquals(List.of(s), svc.snapshots(c.as(c.analyst()), id));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.generate(c.as(c.steward()), UUID.randomUUID(), id, "2026-11"), "one snapshot per version and period");
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.published()); assertEquals(1, rep.snapshots()); assertEquals(0, rep.undefined());
        assertEquals("RETIRED", svc.retire(c.as(c.reviewer()), id, "approval:ret").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.generate(c.as(c.steward()), UUID.randomUUID(), id, "2026-12"), "a retired version makes no new snapshots");
        assertEquals(s, svc.snapshotDetail(c.as(c.analyst()), snap), "the stored snapshot remains");
        assertEquals(1, svc.report(c.as(c.analyst())).retired());
    }

    @Test void versionsUndefinedFixturesSelfReviewAndSuppressionAreEnforced() { // MS-33-T02
        Ctx c = ctx(); configureSources(c); UUID v1 = UUID.randomUUID();
        svc.define(c.as(c.steward()), coverage(v1, 1));
        // Unversioned or changed formulas: the same version cannot change, the next version is new, versions are sequential, and free figure names are refused.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.define(c.as(c.steward()), def(UUID.randomUUID(), "dose-coverage", 1, "IMMUNISATION_PEOPLE", "IMMUNISATION_ACTIVE_DOSES", List.of())));
        assertEquals(1, denials(c.tenant(), "VERSION_EXISTS_USE_NEW_VERSION"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.define(c.as(c.steward()), coverage(UUID.randomUUID(), 3)));
        assertEquals(1, denials(c.tenant(), "VERSION_NOT_NEXT"));
        assertThrows(IllegalArgumentException.class, () -> svc.define(c.as(c.steward()), def(UUID.randomUUID(), "x-ind", 1, "SELECT 1", "IMMUNISATION_PEOPLE", List.of())), "figures are governed keys, not expressions");
        assertThrows(IllegalArgumentException.class, () -> svc.define(c.as(c.steward()), def(UUID.randomUUID(), "x-ind", 1, "IMMUNISATION_PEOPLE", "IMMUNISATION_PEOPLE", List.of())));
        assertThrows(IllegalArgumentException.class, () -> svc.define(c.as(c.steward()), def(UUID.randomUUID(), "x-ind", 1, "MALARIA_DEATHS", "MALARIA_TESTED", List.of("MALARIA_DEATHS"))));
        UUID v2 = UUID.randomUUID();
        var changed = svc.define(c.as(c.steward()), def(v2, "dose-coverage", 2, "IMMUNISATION_ACTIVE_DOSES", "IMMUNISATION_PEOPLE", List.of("MALARIA_DEATHS")));
        assertEquals(2, changed.version()); assertNotEquals(svc.detail(c.as(c.steward()), v1).formulaHash(), changed.formulaHash(), "a changed formula is a new version with a new hash");
        // Fixtures gate publication.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), v1, "PUBLISH", "approval:none"));
        assertEquals(1, denials(c.tenant(), "FIXTURES_REQUIRED"));
        var bad = svc.addFixture(c.as(c.steward()), v1, fx(6L, 8L, 0L, "VALUE", "50.0"));
        assertFalse(bad.fixtures().getFirst().passed()); assertEquals(0, new BigDecimal("75.0").compareTo(bad.fixtures().getFirst().actualValue()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), v1, "PUBLISH", "approval:bad"));
        assertEquals(1, denials(c.tenant(), "FIXTURES_FAILED"));
        assertEquals("DRAFT", svc.detail(c.as(c.reviewer()), v1).state());
        // Self-review and step-up.
        String both = subject("both"); grant(c.tenant(), both, "indicator_steward", "national_indicators"); grant(c.tenant(), both, "report_reviewer", "national_indicators");
        UUID mine = UUID.randomUUID(); svc.define(c.as(both), def(mine, "own-ind", 1, "MALARIA_DEATHS", "MALARIA_CONFIRMED_CASES", List.of())); svc.addFixture(c.as(both), mine, fx(1L, 10L, 0L, "VALUE", "10.0"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), mine, "PUBLISH", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_INDICATOR"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), mine, "PUBLISH", "approval:nomfa"));
        assertEquals("PUBLISHED", svc.decide(c.as(c.reviewer()), mine, "PUBLISH", "approval:ok").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.addFixture(c.as(both), mine, fx(1L, 2L, 0L, "VALUE", "50.0")), "fixtures are added to drafts only");
        assertEquals(1, denials(c.tenant(), "NOT_A_DRAFT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.retire(c.as(c.reviewer()), v1, "approval:r"), "only a published version can be retired");
        // A configured source with nothing recorded gives a zero denominator: UNDEFINED, never zero.
        UUID und = UUID.randomUUID(); published(c, und, def(und, "zero-den", 1, "IMMUNISATION_ACTIVE_DOSES", "IMMUNISATION_PEOPLE", List.of()));
        var u = svc.generate(c.as(c.steward()), UUID.randomUUID(), und, "2026-11");
        assertEquals("UNDEFINED", u.status()); assertNull(u.value()); assertNull(u.numerator()); assertNull(u.denominator());
        // Nothing configured at all: also UNDEFINED.
        Ctx bare = ctx(); UUID bid = UUID.randomUUID(); published(bare, bid, coverage(bid, 1));
        assertEquals("UNDEFINED", svc.generate(bare.as(bare.steward()), UUID.randomUUID(), bid, "2026-11").status());
        // Small non-zero counts are suppressed: no figures are shown.
        Ctx small = ctx(); configureSources(small); recordPeople(small, 3, 3); UUID sid = UUID.randomUUID(); published(small, sid, coverage(sid, 1));
        var sup = svc.generate(small.as(small.steward()), UUID.randomUUID(), sid, "2026-11");
        assertEquals("SUPPRESSED", sup.status()); assertNull(sup.value()); assertNull(sup.numerator()); assertNull(sup.denominator());
        assertEquals(1, svc.report(small.as(small.analyst())).suppressed());
        // Pure rules: exclusions are subtracted from the denominator; a fully excluded denominator is undefined; a missing exclusion source is undefined.
        var f = new IndicatorRules.Formula("k", 1, "MALARIA_DEATHS", "MALARIA_CONFIRMED_CASES", List.of("MALARIA_TESTED"), "PER_1000", "per 1000");
        var o = IndicatorRules.snapshot(f, Map.of("MALARIA_DEATHS", 40L, "MALARIA_CONFIRMED_CASES", 120L, "MALARIA_TESTED", 20L), 5);
        assertEquals("VALUE", o.status()); assertEquals(0, new BigDecimal("400.0").compareTo(o.value())); assertEquals(20L, o.excluded());
        assertEquals("UNDEFINED", IndicatorRules.snapshot(f, Map.of("MALARIA_DEATHS", 40L, "MALARIA_CONFIRMED_CASES", 20L, "MALARIA_TESTED", 20L), 5).status());
        var withNull = new java.util.HashMap<String, Long>(); withNull.put("MALARIA_DEATHS", 40L); withNull.put("MALARIA_CONFIRMED_CASES", 120L); withNull.put("MALARIA_TESTED", null);
        assertEquals("UNDEFINED", IndicatorRules.snapshot(f, withNull, 5).status());
        assertEquals("SUPPRESSED", IndicatorRules.snapshot(f, Map.of("MALARIA_DEATHS", 3L, "MALARIA_CONFIRMED_CASES", 120L, "MALARIA_TESTED", 20L), 5).status());
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-33-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID();
        svc.define(a.as(a.steward()), coverage(id, 1));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.define(a.as(a.steward()), def(id, "dose-coverage", 1, "IMMUNISATION_PEOPLE", "IMMUNISATION_ACTIVE_DOSES", List.of())), "an id cannot be reused for another formula");
        var fixture = fx(6L, 8L, 0L, "VALUE", "75.0"); svc.addFixture(a.as(a.steward()), id, fixture);
        assertEquals(1, svc.addFixture(a.as(a.steward()), id, fixture).fixtures().size(), "fixture replay adds nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.addFixture(a.as(a.steward()), id, new FixtureCommand(fixture.fixtureId(), "sample", 6L, 8L, 0L, "VALUE", new BigDecimal("10.0"))));
        svc.decide(a.as(a.reviewer()), id, "PUBLISH", "approval:p");
        UUID snap = UUID.randomUUID(); svc.generate(a.as(a.steward()), snap, id, "2026-11");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.generate(a.as(a.steward()), snap, id, "2026-10"), "a snapshot id cannot be reused for another period");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(a.as(a.reviewer()), id, "REJECT", "approval:late"), "a published indicator cannot be rejected");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.analyst()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.reviewer()), id, "PUBLISH", "approval:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.snapshotDetail(b.as(b.analyst()), snap));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.generate(b.as(b.steward()), UUID.randomUUID(), id, "2026-11"));
        assertTrue(svc.list(b.as(b.analyst())).isEmpty()); assertEquals(0, svc.report(b.as(b.analyst())).snapshots());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.define(a.as(a.analyst()), coverage(UUID.randomUUID(), 2)), "an analyst does not define");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.define(a.as(a.reviewer()), coverage(UUID.randomUUID(), 2)), "a reviewer does not define");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(a.as(a.steward()), id, "PUBLISH", "approval:x"), "a steward does not publish");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.generate(a.as(a.analyst()), UUID.randomUUID(), id, "2026-09"), "an analyst does not generate");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.retire(a.as(a.steward()), id, "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}
