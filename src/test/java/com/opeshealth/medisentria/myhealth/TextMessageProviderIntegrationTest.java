package com.opeshealth.medisentria.myhealth;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.myhealth.TextMessageService.*;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.*;

/** The whole way with a provider configured as an operator would, against an invented provider on this machine. */
class TextMessageProviderIntegrationTest extends FoundationTestBase {
    private static final UUID T = UUID.randomUUID();
    private static final List<String> BODIES = Collections.synchronizedList(new ArrayList<>());
    private static final HttpServer PROVIDER = provider();
    private static HttpServer provider() {
        try {
            var s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/messages", ex -> { try (ex) { BODIES.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)); byte[] b = "{\"data\":{\"ref\":\"m-9\"}}".getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(202, b.length); ex.getResponseBody().write(b); } });
            s.start(); return s;
        } catch (IOException ex) { throw new ExceptionInInitializerError(ex); }
    }
    @AfterAll static void stop() { PROVIDER.stop(0); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) throws IOException {
        Path key = Files.writeString(Files.createTempFile("sms", "key"), "invented"); key.toFile().deleteOnExit();
        Map.of("mode", "https", "organisations", T.toString(), "url", "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/messages", "allow-loopback-http", "true", "header-name", "X-Api-Key", "header-secret-file", key.toString(),
            "body", "{\"to\":\"{number}\",\"text\":\"{text}\",\"ref\":\"{id}\"}", "message-id-pointer", "/data/ref", "number-prefixes", "+237").forEach((k, v) -> r.add("app.sms." + k, () -> v));
        r.add("app.sms.interval-seconds", () -> "3600");
    }
    @Autowired TextMessageService texts;
    @Autowired TextMessageDispatcher dispatcher;
    @Autowired MyHealthService me;
    @Autowired CitizenOfficeService office;

    @Test void aPersonAsksConfirmsAndGetsOneReminderThroughTheConfiguredProvider() {
        String epi = subject("epi"), amina = subject("amina"); grant(T, epi, "epi_officer", "immunisation_programme"); LocalDate born = LocalDate.of(1994, 5, 4); UUID id = UUID.randomUUID(), s = UUID.randomUUID();
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple','Zoe',?,'female','E251','fixture')", T, id, born);
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'Synthetic','syn-1','fixture')", T, s);
        adminSql("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,due_days,overdue_grace_days) values (?,?,'SYNVAX',1,0,10,30)", T, s);
        adminSql("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','approval:syn')", T, s);
        me.link(principal(T, amina), new MyHealthService.CodeCommand(office.code(principal(T, epi), id, "card:seen").code(), born));
        texts.start(principal(T, amina), new NumberCommand("+237670000123", "en"));
        var code = Pattern.compile("code: (\\d{6})").matcher(BODIES.getFirst()); assertTrue(code.find());
        assertEquals("ON", texts.confirm(principal(T, amina), new CodeCommand(code.group(1))).state());
        dispatcher.tick(); // in the quiet hours this does nothing, so the two steps are also taken directly
        assertNull(texts.plan(TextMessageDispatcher.self(T), new UUID(0, 0), 10)); texts.sendWaiting(TextMessageDispatcher.self(T), 10);
        assertEquals(2, BODIES.size()); assertTrue(BODIES.getLast().contains("\"text\":\"You have a reminder in the MEDISENTRIA app.\""), BODIES.getLast());
        for (String word : List.of("Zoe", "Exemple", "SYNVAX", id.toString())) assertFalse(BODIES.toString().contains(word));
        assertEquals(1, adminCount("select count(*) from mh_text_event where tenant_id=? and state='SENT' and provider_ref='m-9'", T));
    }
}
