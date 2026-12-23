package com.opeshealth.medisentria.myhealth;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.myhealth.CitizenOfficeService.ChildCommand;
import com.opeshealth.medisentria.myhealth.TextMessageService.*;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.TestPropertySource;

/** Text messages: asking, proving the number, stopping, and reminders that say nothing about health. Invented people and numbers; nothing leaves this machine. */
@TestPropertySource(properties = "app.sms.number-prefixes=+237")
class TextMessageIntegrationTest extends FoundationTestBase {
    record Sent(String number, String text, UUID id) {}
    static final class Fake implements TextSender {
        final Set<UUID> on = ConcurrentHashMap.newKeySet(); final List<Sent> sent = Collections.synchronizedList(new ArrayList<>()); volatile Outcome next = null;
        @Override public boolean configured(UUID tenant) { return on.contains(tenant); }
        @Override public Outcome send(String number, String text, UUID id) { sent.add(new Sent(number, text, id)); return next == null ? new Outcome(Kind.SENT, 200, null, "p-" + sent.size()) : next; }
        String code() { Matcher m = Pattern.compile("\\b(\\d{6})\\b").matcher(sent.getLast().text()); assertTrue(m.find()); return m.group(1); }
    }
    @TestConfiguration static class Provider { @Bean @Primary Fake fake() { return new Fake(); } }

    @Autowired Fake fake;
    @Autowired TextMessageService texts;
    @Autowired MyHealthService me;
    @Autowired CitizenOfficeService office;
    @Autowired ImmunisationService immunisation;
    private final UUID t = UUID.randomUUID();
    private final String epi = subject("epi"), gov = subject("gov"), amina = subject("amina");
    private static final LocalDate BORN = LocalDate.of(1994, 5, 4);
    private String number;

    private Principal as(String who) { return principal(t, who); }
    private Principal self() { return TextMessageDispatcher.self(t); }
    private String reason(org.junit.jupiter.api.function.Executable x) { return assertThrows(FoundationExceptions.Rejected.class, x).getMessage(); }
    @BeforeEach void start() { fake.sent.clear(); fake.next = null; fake.on.add(t); number = "+2376" + String.format("%08d", new Random().nextInt(100_000_000)); grant(t, epi, "epi_officer", "immunisation_programme"); grant(t, gov, "government_reviewer", "immunisation_programme"); }

    private UUID person(LocalDate born) { UUID id = UUID.randomUUID(); adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple','Zoe',?,'female','E251','fixture')", t, id, born); return id; }
    private UUID linked(String who) { UUID id = person(BORN); me.link(as(who), new MyHealthService.CodeCommand(office.code(as(epi), id, "card:seen").code(), BORN)); return id; }
    private void on(String who, String lang) { texts.start(as(who), new NumberCommand(number, lang)); assertEquals("ON", texts.confirm(as(who), new CodeCommand(fake.code())).state()); fake.sent.clear(); }
    /** One vaccine, two doses: at birth plus 10 days, and 20 days after the first. */
    private void schedule() {
        UUID s = UUID.randomUUID();
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'Synthetic','syn-1','fixture')", t, s);
        for (int d = 1; d <= 2; d++) adminSql("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (?,?,'SYNVAX',?,0,?,?,30)", t, s, d, d == 1 ? 0 : 10, d == 1 ? 10 : 20);
        adminSql("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','approval:syn')", t, s);
    }
    private int round() { UUID after = new UUID(0, 0); while (after != null) after = texts.plan(self(), after, 1); return texts.sendWaiting(self(), 50); }
    private long events(String state) { return adminCount("select count(*) from mh_text_event where tenant_id=? and state=?", t, state); }

    @Test void theNumberCountsOnlyAfterTheRightCodeAndCanBeStoppedAtAnyTime() {
        linked(amina);
        assertEquals("OFF", texts.texts(as(amina)).state());
        assertEquals("NUMBER_NOT_ACCEPTED", reason(() -> texts.start(as(amina), new NumberCommand("+33612345678", "en"))));
        assertEquals("NUMBER_NOT_ACCEPTED", reason(() -> texts.start(as(amina), new NumberCommand("670000001", "en"))));
        assertEquals("TEXT_CODE_EXPIRED", reason(() -> texts.confirm(as(amina), new CodeCommand("123456"))));
        Texts w = texts.start(as(amina), new NumberCommand(number.substring(0, 5) + " " + number.substring(5), "fr"));
        assertEquals("WAITING", w.state()); assertEquals("…" + number.substring(number.length() - 3), w.number()); assertEquals(number, fake.sent.getFirst().number());
        String code = fake.code(), wrong = code.equals("111111") ? "222222" : "111111";
        assertEquals(0, adminCount("select count(*) from mh_phone_request where tenant_id=? and code_hash like '%" + code + "%'", t));
        assertEquals("TEXT_CODE_WRONG", reason(() -> texts.confirm(as(amina), new CodeCommand(wrong))));
        assertEquals("ON", texts.confirm(as(amina), new CodeCommand(code)).state());
        assertEquals("TEXT_CODE_EXPIRED", reason(() -> texts.confirm(as(amina), new CodeCommand(code)))); // works once
        fake.on.remove(t); assertFalse(texts.texts(as(amina)).available()); // the provider is switched off: stopping still works
        assertEquals("OFF", texts.stop(as(amina)).state()); assertEquals("OFF", texts.stop(as(amina)).state());
        assertEquals("TEXTS_NOT_AVAILABLE", reason(() -> texts.start(as(amina), new NumberCommand(number, "en"))));
        assertEquals("NOT_LINKED", reason(() -> texts.texts(as(subject("stranger")))));
    }
    @Test void wrongCodesLockAnOldCodeEndsAndNobodyCanFloodANumber() {
        linked(amina); String other = subject("other"); linked(other);
        texts.start(as(amina), new NumberCommand(number, "en")); String code = fake.code(), wrong = code.equals("111111") ? "222222" : "111111";
        for (int i = 0; i < 5; i++) assertEquals("TEXT_CODE_WRONG", reason(() -> texts.confirm(as(amina), new CodeCommand(wrong))));
        assertEquals("TEXT_CODE_LOCKED", reason(() -> texts.confirm(as(amina), new CodeCommand(code))));
        texts.start(as(amina), new NumberCommand(number, "en")); String second = fake.code();
        texts.start(as(other), new NumberCommand(number, "en"));
        assertEquals("TOO_MANY_TEXT_CODES", reason(() -> texts.start(as(other), new NumberCommand(number, "en"))));
        assertThrows(FoundationExceptions.Rejected.class, () -> texts.confirm(as(other), new CodeCommand(second))); // a code belongs to the account that asked
        adminSql("alter table mh_phone_request disable trigger immutable_mh_phone_request"); adminSql("update mh_phone_request set expires_at=now()-interval '1 second' where tenant_id=?", t); adminSql("alter table mh_phone_request enable trigger immutable_mh_phone_request");
        assertEquals("TEXT_CODE_EXPIRED", reason(() -> texts.confirm(as(amina), new CodeCommand(second)))); assertEquals("OFF", texts.texts(as(amina)).state());
        fake.next = TextSender.Outcome.retry(503, "PROVIDER_UNAVAILABLE"); number = number.substring(0, 12) + (number.endsWith("9") ? "8" : "9");
        String third = subject("third"); linked(third); assertEquals("TEXT_NOT_SENT", reason(() -> texts.start(as(third), new NumberCommand(number, "en"))));
    }
    @Test void oneNeutralMessagePerPersonDoseAndDueDate() {
        schedule(); UUID id = linked(amina), child = person(LocalDate.now().minusDays(8)), second = person(LocalDate.now().minusDays(9)), later = person(LocalDate.now());
        for (UUID c : List.of(child, second, later)) office.child(as(epi), id, new ChildCommand(c, "birth-act:seen", false));
        assertEquals(0, round()); // nobody asked for text messages
        on(amina, "fr");
        assertEquals(1, round()); assertEquals(1, fake.sent.size()); // one message for the mother's and two children's doses; the third child is due later than the 3 days before
        assertEquals("Vous avez un rappel dans l'application MEDISENTRIA.", fake.sent.getFirst().text()); assertEquals(number, fake.sent.getFirst().number());
        assertEquals(3, adminCount("select count(*) from mh_text_dose where tenant_id=?", t));
        assertEquals(0, round()); assertEquals(1, fake.sent.size());
        String phone2 = subject("phone2"); me.link(as(phone2), new MyHealthService.CodeCommand(office.code(as(epi), id, "card:seen").code(), BORN)); // another telephone: asks again, but is not told twice
        assertEquals(0, round()); on(phone2, "en"); assertEquals(0, round());
    }
    @Test void atMostTwoAWeekAndNoneWhenThePersonDoesNotWantThem() {
        schedule(); UUID id = linked(amina); on(amina, "en");
        assertEquals(1, round());
        for (int i = 0; i < 2; i++) { office.child(as(epi), id, new ChildCommand(person(LocalDate.now().minusDays(9 + i)), "birth-act:seen", false)); assertEquals(i == 0 ? 1 : 0, round()); }
        String quiet = subject("quiet"); linked(quiet); number = "+237" + (690_000_000 + new Random().nextInt(9_999_999)); on(quiet, "en"); me.prefer(as(quiet), new MyHealthService.Preferences(null, false, true, true));
        assertEquals(0, round());
        assertTrue(TextMessageService.quiet(20, 20, 8) && TextMessageService.quiet(3, 20, 8) && !TextMessageService.quiet(8, 20, 8) && !TextMessageService.quiet(19, 20, 8));
    }
    @Test void aFailedMessageIsRepeatedWithTheSameIdThenGivenUpAndStaffCanTryAgain() {
        schedule(); linked(amina); on(amina, "en"); fake.next = TextSender.Outcome.retry(503, "PROVIDER_UNAVAILABLE");
        assertEquals(0, round()); assertEquals(0, round()); assertEquals(1, fake.sent.size()); // waits before the second attempt
        for (int i = 0; i < 5; i++) { due(); texts.sendWaiting(self(), 50); }
        assertEquals(5, fake.sent.size()); assertEquals(1, fake.sent.stream().map(Sent::id).distinct().count()); assertEquals(1, events("FAILED"));
        Delivery d = texts.delivery(as(epi)); assertEquals(1, d.failures().size()); assertEquals("PROVIDER_UNAVAILABLE", d.failures().getFirst().reason()); assertFalse(d.toString().contains(number));
        assertThrows(FoundationExceptions.Denied.class, () -> texts.delivery(as(amina))); assertThrows(FoundationExceptions.Denied.class, () -> texts.again(as(gov), d.failures().getFirst().textId()));
        fake.next = null; UUID id = d.failures().getFirst().textId(); texts.again(as(epi), id); assertThrows(FoundationExceptions.Conflict.class, () -> texts.again(as(epi), id));
        assertEquals(1, texts.sendWaiting(self(), 50)); assertEquals(1, texts.delivery(as(epi)).sent()); assertEquals(0, texts.sendWaiting(self(), 50));
    }
    /** As if the wait were over. */
    private void due() { adminSql("alter table mh_text_event disable trigger immutable_mh_text_event"); adminSql("update mh_text_event set next_at=now()-interval '1 second' where tenant_id=? and next_at is not null", t); adminSql("alter table mh_text_event enable trigger immutable_mh_text_event"); }

    @Test void aMessageStillWaitingIsNotSentAfterThePersonStops() {
        schedule(); linked(amina); on(amina, "en"); fake.next = TextSender.Outcome.retry(null, "SMS_TIMED_OUT"); round(); fake.next = null;
        texts.stop(as(amina)); due(); fake.sent.clear();
        assertEquals(0, texts.sendWaiting(self(), 50)); assertTrue(fake.sent.isEmpty()); assertEquals(1, events("CANCELLED"));
        adminSql("insert into identity_event(tenant_id,event_type,subject,actor) values (?,'SUSPENDED','system:reminder-sender','fixture')", t);
        assertThrows(FoundationExceptions.Denied.class, () -> texts.sendWaiting(self(), 50)); // an administrator can stop the sender
    }
}
