package com.opeshealth.medisentria.myhealth;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.myhealth.HealthTextService.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

/** Health advice reaches citizens only after a second person approved it. */
class HealthTextIntegrationTest extends FoundationTestBase {
    @Autowired HealthTextService health;
    @Autowired MyHealthService me;
    @Autowired CitizenOfficeService office;
    private final UUID t = UUID.randomUUID();
    private final String epi = subject("epi"), gov = subject("gov"), gov2 = subject("gov2"), amina = subject("amina");
    private Principal as(String who) { return principal(t, who); }
    private Command advice(UUID id, String code, String... tips) { return new Command(id, "DISEASE", code, "Cholera", "Choléra", List.of(tips), List.of(tips)); }

    @BeforeEach void start() {
        grant(t, epi, "epi_officer", "immunisation_programme"); for (String g : List.of(gov, gov2)) grant(t, g, "government_reviewer", "immunisation_programme");
        UUID id = UUID.randomUUID(), v = UUID.randomUUID(); LocalDate born = LocalDate.of(1994, 5, 4);
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple','Amina',?,'female','E251','fixture')", t, id, born);
        me.link(as(amina), new MyHealthService.CodeCommand(office.code(as(epi), id, "card:seen").code(), born));
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2020-01-01',repeat('a',64),'fixture')", t, v);
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,'HT-R1','REGION','Synthetic region',null,'2020-01-01')", t, v);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','approval:syn')", t, v);
    }
    private List<Advice> shown() { return me.area(as(amina), "HT-R1").advice(); }
    private String state(UUID id) { return health.list(as(gov)).stream().filter(v -> v.textId().equals(id)).findFirst().orElseThrow().state(); }

    @Test void onlyTheApprovedVersionIsShownAndEveryVersionIsKept() {
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        assertTrue(shown().isEmpty());
        health.propose(as(gov), advice(one, "A00", "Drink treated water")); assertTrue(shown().isEmpty());
        assertEquals("SELF_APPROVAL", assertThrows(FoundationExceptions.Rejected.class, () -> health.decide(as(gov), one, "APPROVED", "approval:1")).getMessage());
        assertEquals("STEP_UP_REQUIRED", assertThrows(FoundationExceptions.Denied.class, () -> health.decide(principal(t, gov2, false), one, "APPROVED", "approval:1")).reason());
        assertThrows(FoundationExceptions.Denied.class, () -> health.decide(as(epi), one, "APPROVED", "approval:1"));
        health.decide(as(gov2), one, "APPROVED", "approval:1"); assertEquals(List.of("Drink treated water"), shown().getFirst().tipsEn()); assertFalse(shown().getFirst().specimen());
        health.propose(as(epi), advice(two, "A00", "Drink treated water", "Wash your hands")); assertEquals(1, shown().getFirst().tipsEn().size()); // the new one waits
        health.decide(as(gov2), two, "APPROVED", "approval:2"); assertEquals(2, shown().getFirst().tipsEn().size());
        assertEquals("REPLACED", state(one)); assertEquals("IN_FORCE", state(two)); assertEquals(2, health.list(as(epi)).getFirst().version());
        assertThrows(FoundationExceptions.Conflict.class, () -> health.decide(as(gov2), one, "WITHDRAWN", "approval:3"));
        health.decide(as(gov2), two, "WITHDRAWN", "approval:3"); assertTrue(shown().isEmpty()); // nothing, not the version before
        assertThrows(FoundationExceptions.Denied.class, () -> health.list(as(amina)));
        assertThrows(org.springframework.dao.DataAccessException.class, () -> db.update("update mh_health_text set name_en='x'"));
    }
    @Test void bothLanguagesSayTheSameAndARepeatedRequestCountsOnce() {
        UUID id = UUID.randomUUID(); var c = advice(id, "B05", "Check the vaccines");
        health.propose(as(epi), c); assertEquals(1, health.propose(as(epi), c).size());
        assertThrows(FoundationExceptions.Conflict.class, () -> health.propose(as(epi), advice(id, "B05", "Something else")));
        for (Command bad : List.of(new Command(UUID.randomUUID(), "DISEASE", "A00", "Cholera", "Choléra", List.of("one", "two"), List.of("un")), new Command(UUID.randomUUID(), "VACCINE", "YF", "Yellow fever", "Fièvre jaune", List.of("x"), List.of("x")), new Command(UUID.randomUUID(), "DISEASE", "A00", "", "x", List.of(), List.of()),
                new Command(UUID.randomUUID(), "DISEASE", "A00", "a", "b", List.of("two\nlines"), List.of("x")), new Command(UUID.randomUUID(), "OTHER", "A00", "a", "b", List.of(), List.of()), advice(UUID.randomUUID(), "A00", "1", "2", "3", "4", "5", "6", "7"))) assertThrows(IllegalArgumentException.class, () -> health.propose(as(epi), bad));
    }
    @Test void approvedVaccineNamesReachTheApp() {
        UUID id = UUID.randomUUID(); assertTrue(me.overview(as(amina)).vaccineNames().isEmpty());
        health.propose(as(epi), new Command(id, "VACCINE", "YF", "Yellow fever", "Fièvre jaune", List.of(), null)); assertTrue(me.overview(as(amina)).vaccineNames().isEmpty());
        health.decide(as(gov), id, "APPROVED", "approval:1"); assertEquals(List.of(new Name("YF", "Yellow fever", "Fièvre jaune")), me.overview(as(amina)).vaccineNames());
    }
}
