package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService.*;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-11-T01..T03 as component proofs against PostgreSQL. The person matcher is the adapted HealthCore Fellegi-Sunter matcher, called for real. Synthetic data only. */
class ImmunisationServiceIntegrationTest extends FoundationTestBase {
    @Autowired ImmunisationService svc;

    private record Ctx(UUID tenant, String proposer, String approver, String vaccinator, String epi, String clinician, UUID schedule) { Principal as(String who) { return principal(tenant, who); } }
    private static List<DoseRule> penta() { return List.of(new DoseRule("PENTA", 1, 42, null, 42, 14), new DoseRule("PENTA", 2, 0, 28, 28, 14), new DoseRule("PENTA", 3, 0, 28, 28, 14)); }
    private Ctx ctx(boolean approved) {
        UUID t = UUID.randomUUID();
        String pro = subject("pro"), apr = subject("apr"), vac = subject("vac"), epi = subject("epi"), cli = subject("cli");
        grant(t, pro, "government_reviewer", "immunisation_programme"); grant(t, apr, "government_reviewer", "immunisation_programme");
        grant(t, vac, "vaccinator", "immunisation_programme"); grant(t, epi, "epi_officer", "immunisation_programme"); grant(t, cli, "clinical_reviewer", "immunisation_programme");
        UUID s = UUID.randomUUID();
        svc.proposeSchedule(principal(t, pro), new ScheduleCommand(s, "Synthetic test schedule", "test-v1", penta()));
        if (approved) svc.decideSchedule(principal(t, apr), s, "APPROVE", "approval:syn-schedule");
        return new Ctx(t, pro, apr, vac, epi, cli, s);
    }
    private PersonCommand person(String fam, String giv, LocalDate born, String phone) { return new PersonCommand(UUID.randomUUID(), fam, giv, born, "female", phone); }
    private DoseCommand dose(String vaccine, int n, int daysAgo) { return new DoseCommand(UUID.randomUUID(), vaccine, n, Instant.now().minus(Duration.ofDays(daysAgo)), "batch:B1", "facility:synthetic-1", "ADMINISTERED", "evidence:card-" + UUID.randomUUID()); }

    @Test void anIdenticalReplayIsIdempotentWhateverTheSubMicrosecondPartOfTheTime() { // root cause of a flaky CI run: PostgreSQL rounds nanoseconds to microseconds, which can cross a millisecond
        Ctx c = ctx(true);
        var p = svc.registerPerson(c.as(c.vaccinator()), person("Ngono", "Rose", LocalDate.now().minusDays(200), "670000002"), null).personId();
        Instant at = Instant.now().minus(Duration.ofDays(100)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS).plusNanos(999_700); // rounds up to the next millisecond in PostgreSQL
        var d = new DoseCommand(UUID.randomUUID(), "PENTA", 1, at, "batch:B1", "facility:synthetic-1", "ADMINISTERED", "evidence:card-" + UUID.randomUUID());
        var v = svc.recordDose(c.as(c.vaccinator()), p, d);
        assertEquals(v, svc.recordDose(c.as(c.vaccinator()), p, d), "the same command replayed is never a conflict");
        assertEquals(1, adminCount("select count(*) from imm_dose where tenant_id=?", c.tenant()));
    }

    @Test void theScheduleIsApprovedDataAndNothingIsRecordedWithoutIt() { // MS-11-T01
        Ctx c = ctx(false);
        var reg = svc.registerPerson(c.as(c.vaccinator()), person("Mbarga", "Amina", LocalDate.now().minusDays(200), "670000001"), null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), reg.personId(), dose("PENTA", 1, 100)));
        assertEquals(1, denials(c.tenant(), "NO_APPROVED_SCHEDULE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideSchedule(c.as(c.proposer()), c.schedule(), "APPROVE", "approval:self"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideSchedule(principal(c.tenant(), c.approver(), false), c.schedule(), "APPROVE", "approval:nomfa"));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeSchedule(c.as(c.proposer()), new ScheduleCommand(UUID.randomUUID(), "x", "bad", List.of(new DoseRule("PENTA", 2, 0, null, 28, 14)))), "a later dose needs an interval from the schedule");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeSchedule(c.as(c.proposer()), new ScheduleCommand(UUID.randomUUID(), "again", "test-v1", penta())), "version label is unique");
        var same = svc.proposeSchedule(c.as(c.proposer()), new ScheduleCommand(c.schedule(), "Synthetic test schedule", "test-v1", penta()));
        assertEquals("PROPOSED", same.state(), "identical replay changes nothing");
        svc.decideSchedule(c.as(c.approver()), c.schedule(), "APPROVE", "approval:syn-schedule");
        var ok = svc.recordDose(c.as(c.vaccinator()), reg.personId(), dose("PENTA", 1, 100));
        assertEquals("test-v1", ok.scheduleVersion());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), reg.personId(), dose("MADE_UP", 1, 10)), "a vaccine that is not in the approved schedule is refused");
        assertEquals(1, denials(c.tenant(), "NOT_IN_SCHEDULE"));
    }

    @Test void oneRealPersonIsNeverTwoRecordsAndDifferentPeopleAreNeverMerged() { // MS-11-T02 (HealthCore matcher integration)
        Ctx a = ctx(true), b = ctx(true);
        LocalDate born = LocalDate.now().minusDays(200);
        var first = svc.registerPerson(a.as(a.vaccinator()), person("Mbarga", "Amina", born, "670000001"), null);
        assertEquals("CREATED", first.outcome());
        // Duplicate submissions: another request id with the same details, or a spelling variant, resolves to the same person.
        var dup = svc.registerPerson(a.as(a.vaccinator()), person("Mbarga", "Amina", born, "670000001"), null);
        assertEquals("MATCHED", dup.outcome()); assertEquals(first.personId(), dup.personId());
        assertEquals("MATCHED", svc.registerPerson(a.as(a.vaccinator()), person("MBARGA", "Aminah", born, "670000001"), null).outcome());
        var cmd = person("Mbarga", "Amina", born, "670000001");
        var r1 = svc.registerPerson(a.as(a.vaccinator()), cmd, null);
        assertEquals(r1, svc.registerPerson(a.as(a.vaccinator()), cmd, null), "an identical replay returns the identical result");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerPerson(a.as(a.vaccinator()), new PersonCommand(cmd.requestId(), "Other", "Name", born, "female", null), null), "a request id cannot be reused with other details");
        assertEquals(1, adminCount("select count(*) from imm_person where tenant_id=?", a.tenant()), "duplicate submissions never create a second person");
        // A different person is never merged.
        var other = svc.registerPerson(a.as(a.vaccinator()), person("Tchoua", "Paul", LocalDate.now().minusDays(900), "670000009"), null);
        assertEquals("CREATED", other.outcome()); assertNotEquals(first.personId(), other.personId());
        // Twins with the same family name, birth date and phone are an ambiguous case: refused for the vaccinator, decided by the epi officer.
        var twin = person("Mbarga", "Amira", born, "670000001");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.registerPerson(a.as(a.vaccinator()), twin, null));
        assertEquals(1, denials(a.tenant(), "POSSIBLE_DUPLICATE_PERSON"));
        var found = svc.findCandidates(a.as(a.vaccinator()), twin);
        assertEquals(1, found.size()); assertEquals("PROBABLE_REVIEW", found.getFirst().classification()); assertEquals(first.personId(), found.getFirst().personId());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.registerPerson(a.as(a.vaccinator()), twin, new PersonDecision("DIFFERENT", null, "TWINS")), "an identity decision needs the reviewing role");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.registerPerson(a.as(a.epi()), twin, new PersonDecision("SAME", other.personId(), "WRONG_PICK")), "only a real candidate can be chosen");
        var twinPerson = svc.registerPerson(a.as(a.epi()), twin, new PersonDecision("DIFFERENT", null, "TWINS"));
        assertEquals("CREATED", twinPerson.outcome()); assertNotEquals(first.personId(), twinPerson.personId());
        assertEquals(1, adminCount("select count(*) from imm_registration where tenant_id=? and decision='DIFFERENT'", a.tenant()));
        // Two near-identical people already exist: an identical newcomer cannot be tied to either automatically.
        var clone = person("Ngono", "Rose", born, "670000055");
        var n1 = svc.registerPerson(a.as(a.vaccinator()), clone, null);
        svc.registerPerson(a.as(a.epi()), person("Ngono", "Rose", born, "670000055"), new PersonDecision("DIFFERENT", null, "REVIEWED_NOT_SAME"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.registerPerson(a.as(a.vaccinator()), person("Ngono", "Rose", born, "670000055"), null));
        assertEquals(1, denials(a.tenant(), "AMBIGUOUS_PERSON"));
        assertNotNull(n1);
        // Tenants never see or match each other.
        assertTrue(svc.findCandidates(b.as(b.vaccinator()), person("Mbarga", "Amina", born, "670000001")).isEmpty());
        var inB = svc.registerPerson(b.as(b.vaccinator()), person("Mbarga", "Amina", born, "670000001"), null);
        assertEquals("CREATED", inB.outcome()); assertNotEquals(first.personId(), inB.personId());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.vaccinator()), first.personId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.recordDose(b.as(b.vaccinator()), first.personId(), dose("PENTA", 1, 100)));
        assertTrue(svc.people(b.as(b.vaccinator())).size() == 1);
        assertThrows(FoundationExceptions.Denied.class, () -> svc.people(a.as(subject("none"))));
    }

    @Test void dosesFollowTheApprovedScheduleAreNeverCountedTwiceAndUnknownHistoryIsExplicit() { // MS-11-T03
        Ctx c = ctx(true);
        var p = svc.registerPerson(c.as(c.vaccinator()), person("Mbarga", "Amina", LocalDate.now().minusDays(200), "670000001"), null).personId();
        var d1 = dose("PENTA", 1, 100);
        var v1 = svc.recordDose(c.as(c.vaccinator()), p, d1);
        assertEquals(v1, svc.recordDose(c.as(c.vaccinator()), p, d1), "identical replay changes nothing");
        assertEquals(1, adminCount("select count(*) from imm_dose where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 1, 90)), "the same dose is never counted twice");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordDose(c.as(c.vaccinator()), p, new DoseCommand(d1.doseId(), "PENTA", 1, d1.administeredAt(), "batch:B1", "facility:synthetic-1", "ADMINISTERED", "evidence:other")), "request id reuse with other content");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 2, 90)), "too soon after dose 1 (interval 10 days, schedule says 28)");
        assertEquals(1, denials(c.tenant(), "TOO_EARLY"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 3, 10)), "dose 3 needs dose 2 first");
        assertEquals(1, denials(c.tenant(), "PREVIOUS_DOSE_MISSING"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 2, -2)), "a dose in the future is refused");
        var young = svc.registerPerson(c.as(c.vaccinator()), person("Tchoua", "Paul", LocalDate.now().minusDays(20), "670000009"), null).personId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordDose(c.as(c.vaccinator()), young, dose("PENTA", 1, 1)), "younger than the schedule's minimum age");
        assertEquals(1, denials(c.tenant(), "TOO_YOUNG"));
        var v2 = svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 2, 60));
        assertEquals(2, v2.doses().size());
        // Roles: recording is for vaccinators; withdrawing is for the epi officer and never the person who recorded it.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordDose(c.as(c.epi()), p, dose("PENTA", 3, 10)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.voidDose(c.as(c.vaccinator()), d1.doseId(), "WRONG_PERSON"));
        String both = subject("both"); grant(c.tenant(), both, "epi_officer", "immunisation_programme"); grant(c.tenant(), both, "vaccinator", "immunisation_programme");
        var own = dose("PENTA", 3, 10); svc.recordDose(c.as(both), p, own);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.voidDose(c.as(both), own.doseId(), "WRONG_DOSE"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_DOSE"));
        var voided = svc.voidDose(c.as(c.epi()), own.doseId(), "WRONG_DOSE");
        assertTrue(voided.doses().stream().filter(d -> d.doseId().equals(own.doseId())).findFirst().get().voided(), "a voided dose stays in the history");
        assertEquals(voided, svc.voidDose(c.as(c.epi()), own.doseId(), "WRONG_DOSE"));
        svc.recordDose(c.as(c.vaccinator()), p, dose("PENTA", 3, 5)); // the correct dose can now be recorded
        assertEquals(4, adminCount("select count(*) from imm_dose where tenant_id=? and person_id=?", c.tenant(), p), "the evidence keeps all four rows: two doses, the voided one and its replacement");
        // Unknown history is explicit: it allows a later dose without an invented earlier one, and it is never a zero.
        var third = svc.registerPerson(c.as(c.vaccinator()), person("Essomba", "Jean", LocalDate.now().minusDays(300), "670000077"), null).personId();
        var unk = svc.declareUnknownHistory(c.as(c.vaccinator()), third, UUID.randomUUID(), "PENTA", "CARD_LOST");
        assertEquals(List.of("PENTA"), unk.unknownHistory());
        assertTrue(unk.followUp().stream().allMatch(f -> f.status().equals("UNKNOWN_HISTORY")));
        svc.recordDose(c.as(c.vaccinator()), third, dose("PENTA", 2, 30));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.declareUnknownHistory(c.as(c.vaccinator()), p, UUID.randomUUID(), "PENTA", "CARD_LOST"), "known history cannot be declared unknown");
        // Follow-up and report.
        var overdue = svc.registerPerson(c.as(c.vaccinator()), person("Fouda", "Marie", LocalDate.now().minusDays(400), "670000088"), null).personId();
        assertEquals("OVERDUE", svc.detail(c.as(c.clinician()), overdue).followUp().getFirst().status());
        var r = svc.report(c.as(c.clinician()));
        assertEquals(4, r.people()); assertEquals(1, r.peopleWithUnknownHistory()); assertEquals(1, r.voidedDoses()); assertTrue(r.peopleWithOverdueDoses() >= 1);
        var cov1 = r.coverage().stream().filter(x -> x.vaccineCode().equals("PENTA") && x.doseNumber() == 1).findFirst().get();
        assertEquals(1, cov1.given()); assertEquals(4, cov1.registered());
        assertEquals("0.0", r.dropoutPercentByVaccine().get("PENTA"), "dropout runs from dose 1 to the last dose; here the one person with dose 1 also has dose 3");
        var none = svc.report(c.as(c.clinician()), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", "2020-12-31", null, null));
        assertEquals(0, none.people()); assertEquals(0, none.activeDoses()); assertEquals(0, none.voidedDoses());
        assertEquals(r.peopleWithOverdueDoses(), none.peopleWithOverdueDoses(), "overdue is always as of now");
        assertTrue(none.coverage().stream().allMatch(x -> x.coveragePercent() == null), "no coverage percentage for part of the dates");
        assertEquals("", none.dropoutPercentByVaccine().get("PENTA"));
        var recent = svc.report(c.as(c.clinician()), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", null, null, null));
        assertEquals(r.people(), recent.people()); assertEquals(r.activeDoses(), recent.activeDoses()); assertEquals(1, recent.voidedDoses());
    }

    @Test void aTrueDuplicateIsFoundEvenBehindMoreThanOneBatchOfSameBirthDatePeople() { // addendum: no filter after LIMIT
        Ctx a = ctx(true);
        LocalDate born = LocalDate.now().minusDays(300);
        // 600 unrelated people born the same day, all sorting before the real person (privileged bulk fixture).
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,phone,family_key,created_by)"
            + " select ?, ('00000000-0000-4000-8000-'||lpad(g::text,12,'0'))::uuid, 'Zz'||g, 'Q'||g, ?, 'male', null, 'ZZ'||g, 'fixture' from generate_series(1,600) g", a.tenant(), born);
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,phone,family_key,created_by) values (?, 'ffffffff-ffff-4fff-8fff-ffffffffffff', 'Mbarga', 'Amina', ?, 'female', '670000001', ?, 'fixture')",
            a.tenant(), born, com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.phoneticKey("Mbarga"));
        var dup = svc.registerPerson(a.as(a.vaccinator()), person("Mbarga", "Amina", born, "670000001"), null);
        assertEquals("MATCHED", dup.outcome()); assertEquals(UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffffff"), dup.personId());
    }
}
