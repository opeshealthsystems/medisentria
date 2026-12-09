package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import com.opeshealth.medisentria.reporting.MapRules.Cell;
import com.opeshealth.medisentria.reporting.MapService.*;
import com.opeshealth.medisentria.reporting.PopulationService.LineInput;
import com.opeshealth.medisentria.reporting.PopulationService.ProposeCommand;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-29-T01..T03 against PostgreSQL. Synthetic areas, facilities and signals only. */
class MapServiceIntegrationTest extends FoundationTestBase {
    @Autowired MapService svc;
    @Autowired PopulationService population;
    @Autowired GeographyService geography;

    private static final LocalDate START = LocalDate.of(2025, 1, 1), END = LocalDate.of(2025, 12, 31);

    private record Ctx(UUID tenant, String analyst, String reviewer, String reader, UUID geo) { Principal as(String who) { return principal(tenant, who); } }

    private UUID publishGeography(UUID t, LocalDate from, List<UnitInput> units, boolean publish) {
        String gs = subject("gs"), gr = subject("gr");
        grant(t, gs, "registry_steward", "registry_management"); grant(t, gr, "government_reviewer", "registry_management");
        UUID v = UUID.randomUUID();
        geography.importVersion(principal(t, gs), new ImportCommand(v, "CM", "authority:syn", from, units));
        if (publish) geography.publish(principal(t, gr), v, "approval:geo");
        return v;
    }
    private static UnitInput u(String level, String code, String parent) { return new UnitInput(level, code, "Area " + code, parent, LocalDate.of(2020, 1, 1), null); }
    private static List<UnitInput> units() {
        return List.of(u("REGION", "SYN-R1", null), u("DISTRICT", "SYN-D1", "SYN-R1"), u("DISTRICT", "SYN-D2", "SYN-R1"), u("HEALTH_AREA", "SYN-H1", "SYN-D1"), u("HEALTH_AREA", "SYN-H2", "SYN-D2"), u("HEALTH_AREA", "SYN-H3", "SYN-D1"));
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("geo"), subject("rev"), subject("rd"), publishGeography(t, LocalDate.of(2024, 1, 1), units(), true));
        grant(t, c.analyst(), "geospatial_analyst", "geospatial_analysis"); grant(t, c.reviewer(), "report_reviewer", "geospatial_analysis"); grant(t, c.reader(), "privacy_officer", "geospatial_analysis");
        // An approved case policy, so the source is configured.
        UUID p = UUID.randomUUID();
        adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,'ICD-10-WHO','2019','B50',24,'basis:syn','fixture')", t, p);
        adminSql("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture-approver','fixture:approval')", t, p);
        return c;
    }
    private UUID facility(Ctx c, String geographyCode, boolean active) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')",
            c.tenant(), f, "SYN-" + f.toString().substring(0, 6), geographyCode);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,?,'fixture')", c.tenant(), f, active ? "ACTIVATED" : "SUBMITTED");
        return f;
    }
    private void signals(Ctx c, UUID facility, int n, String condition, String state, String when) {
        for (int i = 0; i < n; i++) {
            UUID s = UUID.randomUUID();
            adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'v1','link:syn','ICD-10-WHO','2019',?,?::timestamptz,'fixture')",
                c.tenant(), s, facility, "ev:" + s, condition, when);
            adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,?,?,'fixture')", c.tenant(), s, state, "CLASSIFIED".equals(state) ? "CONFIRMED" : null);
        }
    }
    private void denominator(Ctx c, int year, String area, long pop) {
        String st = subject("st"), rv = subject("pr");
        grant(c.tenant(), st, "population_steward", "population_denominators"); grant(c.tenant(), rv, "report_reviewer", "population_denominators");
        UUID id = UUID.randomUUID();
        population.propose(principal(c.tenant(), st), new ProposeCommand(id, year, "ESTIMATE", "census:synthetic", "synthetic method", null, new BigDecimal("95"), null, null, List.of(new LineInput(area, "all", "all", pop, pop - 10, pop + 10))));
        population.decide(principal(c.tenant(), rv), id, "APPROVE", "approval:pop");
    }
    private CreateCommand cmd(String level) { return new CreateCommand(UUID.randomUUID(), null, level, "CASE_SIGNALS_CLASSIFIED", null, START, END); }
    private static Cell cellOf(SnapshotView v, String code) { return v.cells().stream().filter(x -> x.areaCode().equals(code)).findFirst().orElseThrow(); }

    @Test void ratesByApprovedAreaThenApprovedAndReleased() { // MS-29-T01
        Ctx c = ctx();
        UUID h1 = facility(c, "SYN-H1", true); UUID stranger = facility(c, "SYN-NOT-IN-GEOGRAPHY", true);
        signals(c, h1, 7, "B50", "CLASSIFIED", "2025-06-10T10:00:00Z");
        signals(c, h1, 4, "B50", "CLASSIFIED", "2024-06-10T10:00:00Z");   // outside the period
        signals(c, h1, 3, "B50", "RETRACTED", "2025-06-10T10:00:00Z");    // not a classified case
        signals(c, stranger, 2, "B50", "CLASSIFIED", "2025-06-10T10:00:00Z"); // facility has no approved area
        denominator(c, 2025, "SYN-D1", 70000);
        var d = svc.create(c.as(c.analyst()), cmd("DISTRICT"));
        assertEquals("DRAFT", d.state()); assertEquals(c.geo(), d.geographyVersionId()); assertEquals("authority:syn", d.geographyAuthorityRef()); assertEquals(2, d.cells().size());
        Cell d1 = cellOf(d, "SYN-D1");
        assertEquals("OK", d1.status()); assertEquals(7L, d1.numerator()); assertEquals(70000L, d1.denominator()); assertEquals(0, new BigDecimal("10.00").compareTo(d1.ratePer100k())); assertEquals(1, d1.reportingFacilities());
        Cell d2 = cellOf(d, "SYN-D2");
        assertEquals("NOT_AVAILABLE", d2.status()); assertNull(d2.numerator(), "an area with no linked facility has no figure, not zero"); assertNull(d2.ratePer100k());
        assertEquals(2, d.unmappedSignals(), "signals from a facility with no approved area are left out and counted");
        // Rolling up a level: no approved population for the region means the rate is undefined, never zero.
        var r = svc.create(c.as(c.analyst()), cmd("REGION"));
        Cell r1 = cellOf(r, "SYN-R1");
        assertEquals("UNDEFINED", r1.status()); assertEquals(7L, r1.numerator()); assertNull(r1.denominator()); assertNull(r1.ratePer100k());
        var h = svc.create(c.as(c.analyst()), cmd("HEALTH_AREA"));
        assertEquals("UNDEFINED", cellOf(h, "SYN-H1").status()); assertEquals("NOT_AVAILABLE", cellOf(h, "SYN-H2").status()); assertEquals("NOT_AVAILABLE", cellOf(h, "SYN-H3").status());
        // Approve by someone else with step-up, then release aggregate only.
        var a = svc.decide(c.as(c.reviewer()), d.snapshotId(), "APPROVE", "approval:map");
        assertEquals("APPROVED", a.state()); assertEquals(c.reviewer(), a.decidedBy());
        var x = svc.export(c.as(c.analyst()), d.snapshotId(), "partner:ministry");
        assertEquals("EXPORTED", x.state()); assertEquals(d.contentHash(), x.contentHash(), "the released content is the approved content");
        assertEquals(x, svc.export(c.as(c.analyst()), d.snapshotId(), "partner:ministry"), "replay");
        assertEquals(1, adminCount("select count(*) from map_event where tenant_id=? and snapshot_id=? and state='EXPORTED'", c.tenant(), d.snapshotId()));
        assertEquals(3, svc.list(c.as(c.reader())).size()); assertEquals(d.contentHash(), svc.detail(c.as(c.reader()), d.snapshotId()).contentHash());
        var rep = svc.report(c.as(c.reader()));
        assertEquals(1, rep.geographies().size()); assertEquals(1L, rep.snapshotsByState().get("EXPORTED")); assertEquals(2L, rep.snapshotsByState().get("DRAFT")); assertEquals(3L, rep.snapshotsWithUnmappedSignals());
    }

    @Test void invariantNegatives() { // MS-29-T02
        Ctx c = ctx();
        UUID h1 = facility(c, "SYN-H1", true); UUID h3 = facility(c, "SYN-H3", true); UUID inactive = facility(c, "SYN-H2", false);
        signals(c, h1, 3, "B50", "CLASSIFIED", "2025-03-01T00:00:00Z"); signals(c, h3, 5, "B50", "CLASSIFIED", "2025-03-01T00:00:00Z"); signals(c, inactive, 9, "B50", "CLASSIFIED", "2025-03-01T00:00:00Z");
        denominator(c, 2025, "SYN-H1", 12000); denominator(c, 2025, "SYN-H3", 20000);
        // No precise residential pins: points, addresses and coordinates are refused and audited; there is no column that could hold one.
        for (String bad : List.of("POINT", "ADDRESS", "coordinates", "RESIDENCE")) assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), cmd(bad)));
        assertEquals(4, denials(c.tenant(), "PRECISE_LOCATION_NOT_ALLOWED"));
        assertThrows(IllegalArgumentException.class, () -> svc.create(c.as(c.analyst()), cmd("VILLAGE")));
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name in ('map_snapshot','map_cell','map_event') and column_name ~ '^(lat|lon|lng|latitude|longitude|x|y|coord.*|address.*|point.*|geom.*|street.*|house.*)$'"));
        assertEquals(0, adminCount("select count(*) from map_snapshot where tenant_id=?", c.tenant()));
        // Small counts are suppressed (3 < 5), the rate with them; a count at the threshold is shown. Inactive facilities do not make an area reporting.
        var s = svc.create(c.as(c.analyst()), cmd("HEALTH_AREA"));
        Cell h1c = cellOf(s, "SYN-H1");
        assertEquals("SUPPRESSED", h1c.status()); assertNull(h1c.numerator()); assertNull(h1c.ratePer100k());
        Cell h3c = cellOf(s, "SYN-H3");
        assertEquals("OK", h3c.status()); assertEquals(5L, h3c.numerator()); assertEquals(0, new BigDecimal("25.00").compareTo(h3c.ratePer100k()));
        assertEquals("NOT_AVAILABLE", cellOf(s, "SYN-H2").status());
        assertTrue(s.cells().stream().noneMatch(x -> "OK".equals(x.status()) && (x.ratePer100k() == null || x.denominator() == null)), "a shown rate always has an approved denominator");
        assertTrue(s.cells().stream().noneMatch(x -> x.denominator() != null && x.denominator() <= 0));
        // A geography that is imported but not published is not usable; nor one that did not apply yet in the period; nor when none is published.
        UUID draft = publishGeography(c.tenant(), LocalDate.of(2024, 6, 1), units(), false);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), new CreateCommand(UUID.randomUUID(), draft, "DISTRICT", "CASE_SIGNALS_CLASSIFIED", null, START, END)));
        assertEquals(1, denials(c.tenant(), "GEOGRAPHY_NOT_PUBLISHED"));
        UUID bare = UUID.randomUUID(); String loner = subject("lone"); grant(bare, loner, "geospatial_analyst", "geospatial_analysis");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(principal(bare, loner), cmd("DISTRICT")));
        assertEquals(1, denials(bare, "NO_PUBLISHED_GEOGRAPHY"));
        // Boundary history: a later published version does not change a snapshot already taken, which names the exact version it used.
        UUID v2 = publishGeography(c.tenant(), LocalDate.of(2025, 7, 1), List.of(u("REGION", "SYN-R9", null), u("DISTRICT", "SYN-D9", "SYN-R9")), true);
        var after = svc.create(c.as(c.analyst()), cmd("DISTRICT"));
        assertEquals(v2, after.geographyVersionId()); assertEquals(List.of("SYN-D9"), after.cells().stream().map(Cell::areaCode).toList());
        UUID future = publishGeography(c.tenant(), LocalDate.of(2030, 1, 1), units(), true);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), new CreateCommand(UUID.randomUUID(), future, "DISTRICT", "CASE_SIGNALS_CLASSIFIED", null, START, END)));
        assertEquals(1, denials(c.tenant(), "GEOGRAPHY_NOT_IN_FORCE_FOR_PERIOD"));
        var old = svc.detail(c.as(c.analyst()), s.snapshotId());
        assertEquals(c.geo(), old.geographyVersionId()); assertEquals(s.contentHash(), old.contentHash()); assertEquals(s.cells(), old.cells());
        assertEquals(3, old.cells().size());
        // Separation of duties, step-up, release only after approval, and the evidence cannot be edited.
        String dual = subject("dual"); grant(c.tenant(), dual, "geospatial_analyst", "geospatial_analysis"); grant(c.tenant(), dual, "report_reviewer", "geospatial_analysis");
        var own = svc.create(c.as(dual), cmd("DISTRICT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(dual), own.snapshotId(), "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_MAP"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), s.snapshotId(), "APPROVE", "approval:nomfa"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.analyst()), s.snapshotId(), "APPROVE", "approval:x"), "the analyst role cannot approve");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.export(c.as(c.analyst()), s.snapshotId(), "partner:ministry"));
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED_FOR_MAP_EXPORT"));
        svc.decide(c.as(c.reviewer()), s.snapshotId(), "REJECT", "approval:no");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), s.snapshotId(), "APPROVE", "approval:late"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.export(c.as(c.analyst()), s.snapshotId(), "partner:ministry"), "a rejected snapshot cannot leave");
        assertThrows(IllegalStateException.class, () -> adminSql("update map_cell set numerator=99 where tenant_id=?", c.tenant()));
        assertThrows(IllegalStateException.class, () -> adminSql("delete from map_snapshot where tenant_id=?", c.tenant()));
    }

    @Test void replayConflictIsolationAndRoles() { // MS-29-T03
        Ctx c = ctx(), other = ctx();
        UUID h1 = facility(c, "SYN-H1", true); signals(c, h1, 6, "B50", "CLASSIFIED", "2025-03-01T00:00:00Z"); denominator(c, 2025, "SYN-D1", 50000);
        CreateCommand cmd = cmd("DISTRICT");
        var first = svc.create(c.as(c.analyst()), cmd);
        assertEquals(first, svc.create(c.as(c.analyst()), cmd), "replay returns the stored snapshot");
        assertEquals(1, adminCount("select count(*) from map_snapshot where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(c.as(c.analyst()), new CreateCommand(cmd.snapshotId(), null, "REGION", cmd.indicatorRef(), null, START, END)));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(c.as(c.analyst()), new CreateCommand(cmd.snapshotId(), null, "DISTRICT", cmd.indicatorRef(), "B50", START, END)));
        // Another tenant sees nothing and cannot act on it; a condition filter only counts that condition.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.analyst()), first.snapshotId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(other.as(other.reviewer()), first.snapshotId(), "APPROVE", "approval:x"));
        assertEquals(0, svc.list(other.as(other.analyst())).size());
        var filtered = svc.create(c.as(c.analyst()), new CreateCommand(UUID.randomUUID(), null, "DISTRICT", "CASE_SIGNALS_CLASSIFIED", "A98", START, END));
        assertEquals(0L, cellOf(filtered, "SYN-D1").numerator(), "a reporting area with no such case has a real zero, with a denominator");
        // Role denial: a reader (privacy officer) cannot prepare, decide or release; an unrelated user cannot read; a grant for another purpose does not help.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.create(c.as(c.reader()), cmd("DISTRICT")));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.reader()), first.snapshotId(), "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.export(c.as(c.reader()), first.snapshotId(), "partner:ministry"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(c.as(subject("nobody"))));
        String wrong = subject("wrong"); grant(c.tenant(), wrong, "geospatial_analyst", "report_export");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.create(c.as(wrong), cmd("DISTRICT")));
        assertTrue(denials(c.tenant(), "NO_ACTIVE_GRANT") >= 5);
        // Approval replay returns the stored decision; a second reviewer cannot flip it.
        var a = svc.decide(c.as(c.reviewer()), first.snapshotId(), "APPROVE", "approval:map");
        assertEquals(a, svc.decide(c.as(c.reviewer()), first.snapshotId(), "APPROVE", "approval:map"));
        assertEquals(1, adminCount("select count(*) from map_event where tenant_id=? and state='APPROVED'", c.tenant()));
    }
}
