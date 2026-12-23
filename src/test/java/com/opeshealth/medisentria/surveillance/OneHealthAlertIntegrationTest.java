package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OneHealthAlertService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService.IngestCommand;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-26 automatic human and animal alerts against PostgreSQL. Two districts; synthetic data only. */
class OneHealthAlertIntegrationTest extends FoundationTestBase {
    @Autowired OneHealthService signals;
    @Autowired OneHealthAlertService alerts;
    @Autowired SurveillanceService cases;
    private static final Instant SEEN = Instant.now().minus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

    private record Ctx(UUID tenant, UUID facility1, UUID facility2, String officer, String officer2, String reporter, String gov1, String gov2) {
        Principal as(String who) { return principal(tenant, who); }
        Principal at(UUID facility) { Principal p = as(reporter); return new Principal(new Scope(tenant, facility, reporter), p.jti(), p.issuedAt(), p.authTime(), p.amr(), p.deviceId()); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID(), f1 = UUID.randomUUID(), f2 = UUID.randomUUID(), pol = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:fixture','2020-01-01',?,'fixture')", t, v, "a".repeat(64));
        for (String[] u : new String[][] { { "R1", "REGION", null }, { "D1", "DISTRICT", "R1" }, { "H1", "HEALTH_AREA", "D1" }, { "D2", "DISTRICT", "R1" }, { "H2", "HEALTH_AREA", "D2" } })
            adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Fixture " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        for (Object[] f : new Object[][] { { f1, "SYN-1", "H1" }, { f2, "SYN-2", "D2" } }) {
            adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f[0], f[1], f[2]);
        }
        adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,'ICD-10-WHO','2019','A22',24,'basis:syn','fixture')", t, pol);
        adminSql("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture:approval')", t, pol);
        Ctx c = new Ctx(t, f1, f2, subject("oho"), subject("oho"), subject("sur"), subject("gov"), subject("gov"));
        grant(t, c.officer(), "one_health_officer", "one_health_surveillance"); grant(t, c.officer2(), "one_health_officer", "one_health_surveillance");
        grant(t, c.reporter(), "surveillance_officer", "disease_surveillance");
        grant(t, c.gov1(), "government_reviewer", "disease_surveillance"); grant(t, c.gov2(), "government_reviewer", "disease_surveillance");
        return c;
    }
    private UUID checked(Ctx c, String sector, String type, String area, Instant at) {
        UUID id = capture(c, sector, type, area, at);
        signals.validate(c.as(c.officer2()), id, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        return id;
    }
    private UUID capture(Ctx c, String sector, String type, String area, Instant at) {
        UUID id = UUID.randomUUID();
        signals.capture(c.as(c.officer()), id, "OH-" + id.toString().substring(0, 8), sector, "source:post-1", type, area, at, "MEDIUM", "evidence:photo-1", null);
        return id;
    }
    private void report(Ctx c, UUID facility, String person, Instant at) {
        cases.ingest(c.at(facility), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "1", "link:" + person, "ICD-10-WHO", "2019", "A22", at, null));
    }
    private List<AlertView> open(Ctx c) { return alerts.alertsPage(c.as(c.officer()), "OPEN", null, null).items(); }
    private RuleCommand rule(int days, int people) { return new RuleCommand(UUID.randomUUID(), "ANIMAL", "LIVESTOCK_DIE_OFF", "ICD-10-WHO", "2019", "A22", days, people, "basis:syn-1"); }
    private UUID approved(Ctx c, int days, int people) {
        RuleCommand r = rule(days, people);
        alerts.proposeRule(c.as(c.gov1()), r);
        alerts.decideRule(c.as(c.gov2()), r.ruleId(), "APPROVE", "approval:syn-1");
        return r.ruleId();
    }

    @Test void checkedHumanAndAnimalSignalsInOneDistrictRaiseOneAlertWhicheverComesLast() {
        Ctx c = ctx();
        UUID animal = checked(c, "ANIMAL", "LIVESTOCK_DIE_OFF", "D1", SEEN);
        assertTrue(open(c).isEmpty(), "one side alone is no alert");
        UUID waiting = capture(c, "HUMAN", "UNUSUAL_ILLNESS", "H1", SEEN);
        assertTrue(open(c).isEmpty(), "an unchecked signal never raises an alert");
        checked(c, "HUMAN", "UNUSUAL_ILLNESS", "H2", SEEN);
        checked(c, "HUMAN", "UNUSUAL_ILLNESS", "D1", SEEN.minus(40, ChronoUnit.DAYS));
        checked(c, "ENVIRONMENT", "WATER_CONTAMINATION", "D1", SEEN);
        assertTrue(open(c).isEmpty(), "another district, another period or another kind does not count");
        signals.validate(c.as(c.officer2()), waiting, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        var a = open(c);
        assertEquals(1, a.size());
        assertEquals("SIGNALS", a.getFirst().kind()); assertEquals("D1", a.getFirst().districtCode()); assertEquals("Fixture D1", a.getFirst().districtName());
        assertEquals(animal, a.getFirst().signalId()); assertEquals(waiting, a.getFirst().humanSignalId()); assertNull(a.getFirst().humanCases());
        assertEquals("NONE", signals.detail(c.as(c.officer()), animal).humanCaseAttribution(), "an alert attributes nothing");
        signals.validate(c.as(c.officer2()), waiting, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        assertEquals(1, open(c).size(), "a replay raises nothing new");
        UUID second = checked(c, "ANIMAL", "WILDLIFE_DEATHS", "H1", SEEN);
        assertEquals(Set.of(animal, second), new HashSet<>(open(c).stream().map(AlertView::signalId).toList()), "the animal side may also come last");
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='ONE_HEALTH_ALERT_RAISE'", c.tenant()));
    }

    @Test void approvedRuleWatchesReportedCasesAndCountsPeopleOnceInTheRightDistrict() {
        Ctx c = ctx();
        approved(c, 14, 2);
        UUID animal = checked(c, "ANIMAL", "LIVESTOCK_DIE_OFF", "H1", SEEN);
        report(c, c.facility1(), "a", SEEN.plus(1, ChronoUnit.DAYS)); report(c, c.facility1(), "a", SEEN.plus(2, ChronoUnit.DAYS));
        report(c, c.facility2(), "b", SEEN); report(c, c.facility1(), "c", SEEN.minus(20, ChronoUnit.DAYS));
        assertTrue(open(c).isEmpty(), "one person twice, another district and an old case are not two people here and now");
        report(c, c.facility1(), "d", SEEN);
        var a = open(c);
        assertEquals(1, a.size()); assertEquals("CASES", a.getFirst().kind()); assertEquals(animal, a.getFirst().signalId()); assertEquals("A22", a.getFirst().conditionCode());
        assertEquals("SUPPRESSED", a.getFirst().humanCases().status(), "a small number of people is never shown"); assertNull(a.getFirst().humanCases().value());
        report(c, c.facility1(), "e", SEEN);
        assertEquals(1, open(c).size(), "more cases do not repeat the alert");
        assertEquals(1, alerts.alertsPage(c.as(c.reporter()), "OPEN", null, null).items().size(), "the people who follow human cases see it too");
    }

    @Test void ruleNeedsASecondPersonLooksBackWhenApprovedAndStopsWhenEnded() {
        Ctx c = ctx();
        checked(c, "ANIMAL", "LIVESTOCK_DIE_OFF", "D1", SEEN); report(c, c.facility1(), "a", SEEN);
        RuleCommand r = rule(14, 1);
        assertEquals("PROPOSED", alerts.proposeRule(c.as(c.gov1()), r).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> alerts.decideRule(c.as(c.gov1()), r.ruleId(), "APPROVE", "approval:x"));
        assertTrue(open(c).isEmpty(), "a proposal watches nothing");
        assertEquals("APPROVED", alerts.decideRule(c.as(c.gov2()), r.ruleId(), "APPROVE", "approval:x").state());
        assertEquals(1, open(c).size(), "what was already reported is looked at on approval");
        assertEquals("ENDED", alerts.decideRule(c.as(c.gov2()), r.ruleId(), "END", "approval:y").state());
        checked(c, "ANIMAL", "LIVESTOCK_DIE_OFF", "D1", SEEN);
        assertEquals(1, open(c).size(), "an ended rule raises nothing");
        assertThrows(FoundationExceptions.Denied.class, () -> alerts.proposeRule(c.as(c.officer()), rule(14, 1)));
        for (int days : new int[] { 0, 61 }) assertThrows(IllegalArgumentException.class, () -> alerts.proposeRule(c.as(c.gov1()), rule(days, 1)));
    }

    @Test void aCaseReportedJustAfterMidnightMayHaveBegunThatDay() {
        Ctx c = ctx();
        var zone = java.time.ZoneId.systemDefault();
        var day = java.time.LocalDate.now(zone).minusDays(2);
        Instant at = day.atStartOfDay(zone).plusMinutes(20).toInstant(); // still the day before in UTC
        var saved = cases.ingest(c.at(c.facility1()), new IngestCommand(UUID.randomUUID(), "evidence:midnight", "1", "link:m", "ICD-10-WHO", "2019", "A22", at, day));
        assertEquals(day, saved.onsetDate());
        assertThrows(FoundationExceptions.Rejected.class, () -> cases.ingest(c.at(c.facility1()), new IngestCommand(UUID.randomUUID(), "evidence:midnight-2", "1", "link:m", "ICD-10-WHO", "2019", "A22", at, day.plusDays(1))));
    }

    @Test void decisionsAreRecordedOnceAndOtherDistrictsAndOrganisationsSeeNothing() {
        Ctx c = ctx();
        checked(c, "ANIMAL", "LIVESTOCK_DIE_OFF", "D1", SEEN); checked(c, "HUMAN", "UNUSUAL_ILLNESS", "D1", SEEN);
        UUID id = open(c).getFirst().alertId();
        String near = subject("near"), far = subject("far");
        grantScoped(c, near, c.facility1()); grantScoped(c, far, c.facility2());
        assertEquals(1, alerts.alertsPage(c.as(near), null, null, null).items().size());
        assertTrue(alerts.alertsPage(c.as(far), null, null, null).items().isEmpty());
        assertThrows(RuntimeException.class, () -> alerts.decide(c.as(far), id, "CLOSE", "NO_LINK"));
        Ctx other = ctx();
        assertThrows(FoundationExceptions.Missing.class, () -> alerts.decide(other.as(other.officer()), id, "CLOSE", "NO_LINK"));
        assertEquals("INVESTIGATING", alerts.decide(c.as(c.officer()), id, "INVESTIGATE", "JOINT_VISIT").state());
        var closed = alerts.decide(c.as(c.officer2()), id, "CLOSE", "NO_LINK_FOUND");
        assertEquals("CLOSED", closed.state()); assertEquals("NO_LINK_FOUND", closed.reasonCode()); assertEquals(c.officer2(), closed.decidedBy());
        assertEquals(closed, alerts.decide(c.as(c.officer2()), id, "CLOSE", "NO_LINK_FOUND"), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> alerts.decide(c.as(c.officer()), id, "INVESTIGATE", "AGAIN"));
        assertTrue(open(c).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> alerts.decide(c.as(c.reporter()), id, "CLOSE", "NO_LINK"));
    }
    private void grantScoped(Ctx c, String who, UUID facility) {
        grant(c.tenant(), who, "one_health_officer", "one_health_surveillance", "facility:" + facility);
    }
}
