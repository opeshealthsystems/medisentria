package com.opeshealth.medisentria.myhealth;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.myhealth.CitizenOfficeService.*;
import com.opeshealth.medisentria.myhealth.MyHealthService.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The citizen app and its staff side (SPEC.md V5, V10 to V12). Invented people. */
class MyHealthIntegrationTest extends FoundationTestBase {
    @Autowired MyHealthService me;
    @Autowired CitizenOfficeService office;
    private static final LocalDate BORN = LocalDate.of(1994, 5, 4);
    private final UUID t = UUID.randomUUID();
    private final String epi = subject("epi"), officer = subject("officer"), gov = subject("gov"), gov2 = subject("gov2"), amina = subject("amina"), other = subject("other");
    private Principal as(String who) { return principal(t, who); }
    private UUID person(String given, LocalDate born) {
        UUID id = UUID.randomUUID();
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple',?,?,'female','E251','fixture')", t, id, given, born);
        return id;
    }
    private void staff() {
        grant(t, epi, "epi_officer", "immunisation_programme"); grant(t, officer, "surveillance_officer", "disease_surveillance"); for (String g : List.of(gov, gov2)) grant(t, g, "government_reviewer", "immunisation_programme");
    }
    private String reason(org.junit.jupiter.api.function.Executable x) { return assertThrows(FoundationExceptions.Rejected.class, x).getMessage(); }
    private UUID linked(String who, String given) { UUID id = person(given, BORN); me.link(as(who), new CodeCommand(office.code(as(epi), id, "card:seen").code(), BORN)); return id; }
    private UUID centre() {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'MH-H1','rep:syn','fixture')", t, f, "SYN-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        office.centre(as(epi), new CentreCommand(f, "Synthetic centre", "Synthetic town", List.of("THU", "MON"), LocalTime.of(8, 0), LocalTime.of(13, 0), List.of("YF"), true));
        return f;
    }

    @Test void aCodeWorksOnceForTheRightBirthDateAndFiveWrongTriesLockTheAccount() {
        staff(); UUID id = person("Amina", BORN);
        assertFalse(me.overview(as(amina)).linked());
        String code = office.code(as(epi), id, "card:seen").code();
        assertEquals(0, adminCount("select count(*) from mh_code where tenant_id=? and code_hash like '%" + code.substring(0, 4) + "%'", t));
        assertEquals("CODE_NOT_ACCEPTED", reason(() -> me.link(as(amina), new CodeCommand(code, BORN.plusDays(1)))));
        assertEquals("Amina", me.preview(as(amina), new CodeCommand(code.toLowerCase(), BORN)).givenName());
        assertEquals(id, me.link(as(amina), new CodeCommand(code, BORN)).me().personId());
        for (int i = 0; i < 5; i++) assertEquals("CODE_NOT_ACCEPTED", reason(() -> me.link(as(other), new CodeCommand(code, BORN)))); // used already
        String fresh = office.code(as(epi), id, "card:seen").code();
        assertEquals("TOO_MANY_WRONG_CODES", reason(() -> me.link(as(other), new CodeCommand(fresh, BORN))));
        String second = subject("newphone"); me.link(as(second), new CodeCommand(fresh, BORN));
        assertFalse(me.overview(as(amina)).linked()); // the older phone is cut off at once
        assertTrue(me.overview(as(second)).linked());
    }

    @Test void aPersonSeesThemselvesAndLinkedChildrenAndNobodyElse() {
        staff(); UUID id = linked(amina, "Amina"), child = person("Junior", LocalDate.now().minusMonths(14)), stranger = person("Stranger", LocalDate.now().minusYears(2));
        assertEquals(1, office.child(as(epi), id, new ChildCommand(child, "birth-act:seen", false)).children().size());
        assertEquals(List.of(child), me.overview(as(amina)).children().stream().map(Card::personId).toList());
        assertThrows(FoundationExceptions.Missing.class, () -> me.correct(as(amina), new CorrectionCommand(UUID.randomUUID(), stranger, "NAME", "x", "card")));
        assertEquals("NOT_A_CHILD_OF_THIS_PERSON", reason(() -> office.child(as(epi), child, new ChildCommand(id, "x:1", false))));
        office.child(as(epi), id, new ChildCommand(child, "court:order", true));
        assertTrue(me.overview(as(amina)).children().isEmpty());
        assertEquals("NOT_LINKED", reason(() -> me.centres(as(other))));
        for (Runnable r : List.<Runnable>of(() -> office.inbox(as(amina)), () -> office.concerns(as(amina)), () -> office.code(as(amina), id, "x:1"))) assertThrows(FoundationExceptions.Denied.class, r::run);
    }

    @Test void questionsAndCorrectionsReachTheOfficerAndAnswersComeBackWithoutTheName() {
        staff(); UUID id = linked(amina, "Amina"), place = centre(), thread = UUID.randomUUID(), fix = UUID.randomUUID();
        var ask = new ThreadCommand(thread, place, "VACCINE_CHILD", "Can he still have dose 2?");
        me.ask(as(amina), ask); assertEquals(1, me.ask(as(amina), ask).messages().size()); // sent twice, stored once
        assertTrue(office.inbox(as(epi)).getFirst().waiting());
        office.answer(as(epi), thread, new MessageCommand(UUID.randomUUID(), "Yes, on Monday."));
        assertEquals(1, me.overview(as(amina)).unread());
        Conversation c = me.thread(as(amina), thread);
        assertFalse(c.toString().contains(epi)); assertEquals("Synthetic centre", c.centre()); assertEquals(0, me.overview(as(amina)).unread());
        linked(other, "Other"); assertThrows(FoundationExceptions.Missing.class, () -> me.thread(as(other), thread));
        assertThrows(FoundationExceptions.Missing.class, () -> me.write(as(other), thread, new MessageCommand(UUID.randomUUID(), "x")));
        me.correct(as(amina), new CorrectionCommand(fix, id, "NAME", "EXEMPLE Aminatou", "identity card"));
        office.decide(as(epi), fix, "DONE", new MessageCommand(UUID.randomUUID(), "Corrected."));
        assertEquals("DONE", me.corrections(as(amina)).getFirst().state());
        assertThrows(FoundationExceptions.Conflict.class, () -> office.decide(as(epi), fix, "REFUSED", new MessageCommand(UUID.randomUUID(), "x")));
        assertEquals(1, adminCount("select count(*) from imm_person where tenant_id=? and person_id=? and given_name='Amina'", t, id)); // a request never changes the record
        assertTrue(me.whoLooked(as(amina)).stream().allMatch(x -> x.role() == null || x.role().equals("epi_officer")));
        assertTrue(me.whoLooked(as(amina)).stream().anyMatch(x -> x.action().equals("CITIZEN_CODE_ISSUE")));
    }

    @Test void aConcernIsNeverACaseAndWithoutANameNobodyCanSeeWhoSentIt() {
        staff(); linked(amina, "Amina");
        UUID v = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2020-01-01',repeat('a',64),'fixture')", t, v);
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,'MH-R1','REGION','Synthetic region',null,'2020-01-01'),(?,?,'MH-D1','DISTRICT','Synthetic district','MH-R1','2020-01-01'),(?,?,'MH-H1','HEALTH_AREA','Synthetic area','MH-D1','2020-01-01')", t, v, t, v, t, v);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','approval:syn')", t, v);
        UUID named = UUID.randomUUID(), without = UUID.randomUUID();
        me.report(as(amina), new ConcernCommand(named, "PEOPLE_SICK", "MH-R1", "near the well", LocalDate.now(), "5_TO_10", "Vomiting", true));
        assertEquals(1, me.report(as(amina), new ConcernCommand(without, "BIRDS", "MH-R1", "the lake", LocalDate.now(), "OVER_10", null, false)).size());
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and resource_ref=?", t, without.toString()));
        assertEquals(0, adminCount("select count(*) from case_signal where tenant_id=?", t));
        assertEquals("SENT_WITHOUT_NAME", reason(() -> office.act(as(officer), without, "READ", null, new MessageCommand(UUID.randomUUID(), "Who are you?"))));
        assertThrows(FoundationExceptions.Denied.class, () -> office.concerns(as(epi)));
        office.act(as(officer), named, "REFERRED", "signal:1", new MessageCommand(UUID.randomUUID(), "A team is going."));
        office.act(as(officer), named, "CLOSED", null, null);
        assertEquals(List.of("READ", "REFERRED", "CLOSED"), me.concerns(as(amina)).getFirst().steps().stream().map(Step::state).toList());
        assertEquals("Synthetic region", me.area(as(amina), "MH-R1").region().name());
        for (int i = 0; i < 3; i++) me.report(as(amina), new ConcernCommand(UUID.randomUUID(), "WATER", "MH-R1", "x", LocalDate.now(), "UNKNOWN", null, true));
        assertEquals("DAILY_LIMIT_REACHED", reason(() -> me.report(as(amina), new ConcernCommand(UUID.randomUUID(), "WATER", "MH-R1", "x", LocalDate.now(), "UNKNOWN", null, true))));
    }

    @Test void aNoticeNeedsASecondPersonAndSmallNumbersAreNeverCompared() {
        staff(); linked(amina, "Amina"); UUID n = UUID.randomUUID();
        office.propose(as(gov), new NoticeCommand(n, "Cholera", "Choléra", "Wash hands.", "Lavez-vous les mains.", null, LocalDate.now().plusDays(5)));
        assertTrue(me.area(as(amina), null).notices().isEmpty());
        assertEquals("SELF_APPROVAL", reason(() -> office.decideNotice(as(gov), n, "APPROVED", "approval:1")));
        office.decideNotice(as(gov2), n, "APPROVED", "approval:1"); assertEquals(1, me.area(as(amina), null).notices().size());
        office.decideNotice(as(gov2), n, "WITHDRAWN", "approval:2"); assertTrue(me.area(as(amina), null).notices().isEmpty());
        assertEquals("TOO_FEW", MyHealthService.level(4, 40, 5)); assertEquals("TOO_FEW", MyHealthService.level(40, 4, 5));
        assertEquals("HIGHER", MyHealthService.level(13, 10, 5)); assertEquals("USUAL", MyHealthService.level(11, 10, 5)); assertEquals("LOWER", MyHealthService.level(7, 10, 5));
    }
}
