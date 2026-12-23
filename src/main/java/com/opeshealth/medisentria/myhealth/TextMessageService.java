package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.*;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;

/**
 * Text messages to citizens. A person asks for them in the app and proves the number with a code. A message says only that there is a reminder in the app: no name, no illness, no vaccine. Each dose is
 * announced once; several doses share one message. The network is never called inside a database transaction; an unclear answer is repeated with the same message id.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class TextMessageService {
    private static final String PURPOSE = MyHealthService.PURPOSE;
    static final int CODES_A_DAY = 3, WRONG_CODES = 5, CODE_MINUTES = 10;
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Plain letters only, so that one message stays one message on every telephone. */
    private static final Map<String, String> REMINDER = Map.of("en", "You have a reminder in the MEDISENTRIA app.", "fr", "Vous avez un rappel dans l'application MEDISENTRIA.");
    private static final Map<String, String> CODE = Map.of("en", "MEDISENTRIA code: %s. It works for 10 minutes. Do not give it to anyone.", "fr", "Code MEDISENTRIA : %s. Valable 10 minutes. Ne le donnez à personne.");

    /** state: OFF, WAITING (a code was sent) or ON. number: only its last digits. prefix: how a number starts here. */
    public record Texts(boolean available, String state, String number, String prefix) {}
    public record NumberCommand(String number, String language) {}
    public record CodeCommand(String code) {}
    /** What staff see: counts, and the messages given up, without number or person. */
    public record Delivery(boolean available, long sent, long waiting, List<Failure> failures) {}
    public record Failure(UUID textId, Instant at, String reason, Integer httpStatus) {}
    private record Request(UUID id, String phone, String language, String hash, Instant expires, String state) {}
    private record Claim(UUID text, UUID attempt, String phone, String language) {}
    private record Latest(String state, UUID attempt, Instant next) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final MyHealthService people;
    private final ImmunisationService immunisation;
    private final TextSender sender;
    private final TextMessageSettings settings;
    private final TransactionTemplate tx;
    TextMessageService(JdbcTemplate db, Gate gate, AuditService audit, MyHealthService people, ImmunisationService immunisation, TextSender sender, TextMessageSettings settings, PlatformTransactionManager transactions) {
        this.db = db; this.gate = gate; this.audit = audit; this.people = people; this.immunisation = immunisation; this.sender = sender; this.settings = settings; this.tx = new TransactionTemplate(transactions);
    }
    static ZoneId zone() { return ZoneId.of(CountryProfile.current().timezone()); }
    private void lock(UUID t, String key) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + "|text|" + key); }
    private static void outside() { if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Text messages are never sent inside a database transaction"); }

    // ------------------------------------------------------------------ the person's choice
    private Request newest(UUID t, UUID account) {
        return db.query("select r.request_id,r.phone,r.language,r.code_hash,r.expires_at,(select e.state from mh_phone_event e where e.tenant_id=r.tenant_id and e.request_id=r.request_id order by e.seq desc limit 1) from mh_phone_request r where r.tenant_id=? and r.account_id=? order by r.seq desc limit 1",
            (rs, i) -> new Request(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6)), t, account).stream().findFirst().orElse(null);
    }
    /** The number in use: the newest decision of the account is a confirmation. */
    private static final String IN_USE = "select r.request_id,r.phone,r.language from mh_phone_event e join mh_phone_request r on r.tenant_id=e.tenant_id and r.request_id=e.request_id where e.tenant_id=a.tenant_id and e.account_id=a.account_id and e.state='CONFIRMED'"
        + " and e.seq=(select max(x.seq) from mh_phone_event x where x.tenant_id=e.tenant_id and x.account_id=e.account_id)";
    private Texts view(Principal p, UUID account) {
        UUID t = p.scope().tenantId(); boolean available = sender.configured(t); String prefix = settings.prefixes().isEmpty() ? "+" : settings.prefixes().getFirst();
        Request r = newest(t, account);
        if (available && r != null && r.state() == null && r.expires().isAfter(Instant.now())) return new Texts(true, "WAITING", masked(r.phone()), prefix);
        return db.query("select u.phone from mh_account a cross join lateral (" + IN_USE + ") u where a.tenant_id=? and a.account_id=?", (rs, i) -> new Texts(available, "ON", masked(rs.getString(1)), prefix), t, account).stream().findFirst().orElse(new Texts(available, "OFF", null, prefix));
    }
    private static String masked(String phone) { return "…" + phone.substring(phone.length() - 3); }
    public Texts texts(Principal p) { return tx.execute(s -> view(p, people.account(p, "MY_HEALTH_TEXTS").id())); }

    public Texts start(Principal p, NumberCommand c) {
        outside();
        UUID t = p.scope().tenantId(), id = UUID.randomUUID(); String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String phone = tx.execute(s -> {
            UUID account = people.account(p, "MY_HEALTH_TEXT_START").id();
            Check.required(c, "command"); Check.in(c.language(), REMINDER.keySet(), "language");
            if (!sender.configured(t)) throw gate.reject(p, "MY_HEALTH_TEXT_START", "mh_account", account.toString(), PURPOSE, "TEXTS_NOT_AVAILABLE");
            String n = Check.text(c.number(), 40, "number").replaceAll("[\\s().-]", "");
            if (!n.matches("\\+[1-9][0-9]{7,14}") || settings.prefixes().stream().noneMatch(n::startsWith)) throw gate.reject(p, "MY_HEALTH_TEXT_START", "mh_account", account.toString(), PURPOSE, "NUMBER_NOT_ACCEPTED");
            lock(t, "phone:" + n); lock(t, "account:" + account);
            // Also counted for the number, so that nobody can have a stranger's telephone flooded.
            Integer asked = db.queryForObject("select greatest(count(*) filter (where account_id=?),count(*) filter (where phone=?))::int from mh_phone_request where tenant_id=? and (account_id=? or phone=?) and created_at>clock_timestamp()-interval '24 hours'", Integer.class, account, n, t, account, n);
            if (asked != null && asked >= CODES_A_DAY) throw gate.reject(p, "MY_HEALTH_TEXT_START", "mh_account", account.toString(), PURPOSE, "TOO_MANY_TEXT_CODES");
            db.update("insert into mh_phone_request(tenant_id,request_id,account_id,phone,language,code_hash,expires_at) values (?,?,?,?,?,?,?)", t, id, account, n, c.language(), hash(t, id, code), Timestamp.from(Instant.now().plus(Duration.ofMinutes(CODE_MINUTES))));
            audit.record(p, "MY_HEALTH_TEXT_START", "mh_phone_request", id.toString(), PURPOSE, "CODE_REQUESTED");
            return n;
        });
        // One attempt only: the person is waiting and can ask again. The code itself is stored nowhere.
        var o = sender.send(phone, CODE.get(c.language()).formatted(code), id);
        if (o.kind() != TextSender.Kind.SENT) tx.executeWithoutResult(s -> { gate.requireAuthenticated(p, "MY_HEALTH_TEXT_START"); throw gate.reject(p, "MY_HEALTH_TEXT_START", "mh_phone_request", id.toString(), PURPOSE, "TEXT_NOT_SENT"); });
        return texts(p);
    }
    private static String hash(UUID t, UUID request, String code) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((t + ":" + request + ":" + code).getBytes(StandardCharsets.UTF_8))); } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    public Texts confirm(Principal p, CodeCommand c) {
        return tx.execute(s -> {
            UUID t = p.scope().tenantId(), account = people.account(p, "MY_HEALTH_TEXT_CONFIRM").id();
            Check.required(c, "command"); String code = Check.text(c.code(), 20, "code").replaceAll("\\s", "");
            lock(t, "account:" + account);
            Request r = newest(t, account); String ref = r == null ? "none" : r.id().toString();
            if (r == null || r.state() != null || !r.expires().isAfter(Instant.now())) throw gate.reject(p, "MY_HEALTH_TEXT_CONFIRM", "mh_phone_request", ref, PURPOSE, "TEXT_CODE_EXPIRED");
            Integer wrong = db.queryForObject("select count(*)::int from audit_event where tenant_id=? and resource_ref=? and action='MY_HEALTH_TEXT_CONFIRM' and decision='DENY' and reason_code='TEXT_CODE_WRONG'", Integer.class, t, ref);
            if (wrong != null && wrong >= WRONG_CODES) throw gate.reject(p, "MY_HEALTH_TEXT_CONFIRM", "mh_phone_request", ref, PURPOSE, "TEXT_CODE_LOCKED");
            if (!MessageDigest.isEqual(r.hash().getBytes(StandardCharsets.UTF_8), hash(t, r.id(), code).getBytes(StandardCharsets.UTF_8))) throw gate.reject(p, "MY_HEALTH_TEXT_CONFIRM", "mh_phone_request", ref, PURPOSE, "TEXT_CODE_WRONG");
            db.update("insert into mh_phone_event(tenant_id,account_id,request_id,state) values (?,?,?,'CONFIRMED')", t, account, r.id());
            audit.record(p, "MY_HEALTH_TEXT_CONFIRM", "mh_phone_request", ref, PURPOSE, "CONFIRMED");
            return view(p, account);
        });
    }
    /** Always possible, also when sending has been switched off meanwhile. Also ends a code that was not typed yet. */
    public Texts stop(Principal p) {
        return tx.execute(s -> {
            UUID t = p.scope().tenantId(), account = people.account(p, "MY_HEALTH_TEXT_STOP").id();
            lock(t, "account:" + account);
            Request r = newest(t, account);
            if (r != null && !"STOPPED".equals(r.state())) {
                db.update("insert into mh_phone_event(tenant_id,account_id,request_id,state) values (?,?,?,'STOPPED')", t, account, r.id());
                audit.record(p, "MY_HEALTH_TEXT_STOP", "mh_phone_request", r.id().toString(), PURPOSE, "STOPPED");
            }
            return view(p, account);
        });
    }

    // ------------------------------------------------------------------ reminders
    boolean quiet(Principal self, Instant now) {
        return tx.execute(s -> { gate.requireAuthenticated(self, "TEXT_REMINDER"); UUID t = self.scope().tenantId(); return quiet(now.atZone(zone()).getHour(), Settings.value(db, t, Setting.TEXT_QUIET_FROM), Settings.value(db, t, Setting.TEXT_QUIET_UNTIL)); });
    }
    /** The limits of the two settings keep the quiet time across midnight. */
    static boolean quiet(int hour, int from, int until) { return hour >= from || hour < until; }

    /** Linked accounts (the newest of each sign-in and of each person) with a number in use, in a fixed order. */
    private static final String READY = "from mh_account a cross join lateral (" + IN_USE + ") u where a.tenant_id=? and a.seq=(select max(x.seq) from mh_account x where x.tenant_id=a.tenant_id and x.subject=a.subject) and a.seq=(select max(y.seq) from mh_account y where y.tenant_id=a.tenant_id and y.person_id=a.person_id)"
        + " and coalesce((select f.due from mh_preference f where f.tenant_id=a.tenant_id and f.account_id=a.account_id order by f.seq desc limit 1),true)";
    private record Ready(UUID account, UUID person, UUID request) {}
    /** Puts reminders in the queue for the next people after {@code after}. Returns the last one seen, or null when everybody was seen. */
    UUID plan(Principal self, UUID after, int limit) {
        UUID t = self.scope().tenantId();
        List<Ready> ready = tx.execute(s -> { gate.requireAuthenticated(self, "TEXT_REMINDER"); return db.query("select a.account_id,a.person_id,u.request_id " + READY + " and a.account_id>? order by a.account_id limit ?", (rs, i) -> new Ready(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), t, after, limit); });
        for (Ready r : ready) try { tx.executeWithoutResult(s -> plan(self, r)); } catch (RuntimeException ex) { // one unreadable record must not keep everybody after it waiting
            LoggerFactory.getLogger(TextMessageService.class).error("Reminders of one account could not be prepared", ex);
        }
        return ready.size() < limit ? null : ready.getLast().account();
    }
    private void plan(Principal self, Ready r) {
        gate.requireAuthenticated(self, "TEXT_REMINDER"); UUID t = self.scope().tenantId(); lock(t, "recipient:" + r.person());
        Instant until = Instant.now().plus(Duration.ofDays(Settings.value(db, t, Setting.TEXT_LEAD_DAYS)));
        UUID text = UUID.randomUUID(); List<Object[]> doses = new ArrayList<>();
        for (UUID person : people.people(self, new MyHealthService.Account(r.account(), r.person(), null)))
            for (var f : immunisation.linkedRecord(self, person).followUp()) {
                if (f.dueOn() == null || f.status().equals("GIVEN") || f.dueOn().isAfter(until)) continue;
                LocalDate due = f.dueOn().atZone(ZoneId.systemDefault()).toLocalDate();
                if (db.queryForList("select 1 from mh_text_dose where tenant_id=? and recipient_id=? and person_id=? and vaccine_code=? and dose_number=? and due_on=?", Integer.class, t, r.person(), person, f.vaccineCode(), f.doseNumber(), due).isEmpty())
                    doses.add(new Object[] {t, r.person(), person, f.vaccineCode(), f.doseNumber(), due, text});
            }
        if (doses.isEmpty()) return;
        Integer week = db.queryForObject("select count(*)::int from mh_text where tenant_id=? and recipient_id=? and created_at>clock_timestamp()-interval '7 days'", Integer.class, t, r.person());
        if (week != null && week >= Settings.value(db, t, Setting.TEXTS_A_WEEK)) return; // looked at again tomorrow
        db.update("insert into mh_text(tenant_id,text_id,recipient_id,request_id) values (?,?,?,?)", t, text, r.person(), r.request());
        db.batchUpdate("insert into mh_text_dose(tenant_id,recipient_id,person_id,vaccine_code,dose_number,due_on,text_id) values (?,?,?,?,?,?,?)", doses);
    }

    private static final String LAST = " left join lateral (select e.state,e.next_at,e.reason,e.http_status,e.occurred_at from mh_text_event e where e.tenant_id=m.tenant_id and e.text_id=m.text_id order by e.seq desc limit 1) l on true ";
    private static final String WAITING = "(l.state is null or l.state in ('STARTED','RETRY','REQUEUED'))";
    /** Sends what waits and is due. Returns how many the provider accepted. */
    int sendWaiting(Principal self, int limit) {
        outside(); UUID t = self.scope().tenantId(); int sent = 0;
        List<UUID> due = tx.execute(s -> { gate.requireAuthenticated(self, "TEXT_REMINDER"); return db.queryForList("select m.text_id from mh_text m" + LAST + "where m.tenant_id=? and " + WAITING + " and (l.next_at is null or l.next_at<=clock_timestamp()) order by m.seq limit ?", UUID.class, t, limit); });
        for (UUID id : due) {
            Claim c = tx.execute(s -> claim(self, id));
            if (c == null) continue;
            TextSender.Outcome o;
            try { o = sender.send(c.phone(), REMINDER.get(c.language()), id); } catch (RuntimeException ex) { o = TextSender.Outcome.retry(null, "PROVIDER_UNREACHABLE"); }
            TextSender.Outcome result = o;
            tx.executeWithoutResult(s -> complete(self, c, result));
            if (o.kind() == TextSender.Kind.SENT) sent++;
        }
        return sent;
    }
    private Latest latest(UUID t, UUID id) { return db.query("select state,attempt_id,next_at from mh_text_event where tenant_id=? and text_id=? order by seq desc limit 1", (rs, i) -> new Latest(rs.getString(1), rs.getObject(2, UUID.class), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant()), t, id).stream().findFirst().orElse(null); }
    /** Attempts since it was last put in the queue. */
    private int used(UUID t, UUID id) { return db.queryForObject("select count(*)::int from mh_text_event e where e.tenant_id=? and e.text_id=? and e.state='STARTED' and e.seq>coalesce((select max(q.seq) from mh_text_event q where q.tenant_id=e.tenant_id and q.text_id=e.text_id and q.state='REQUEUED'),0)", Integer.class, t, id); }
    private void event(Principal p, UUID id, UUID attempt, String state, Integer http, String reason, String ref, Instant next) {
        db.update("insert into mh_text_event(tenant_id,text_id,attempt_id,state,http_status,reason,provider_ref,next_at,actor) values (?,?,?,?,?,?,?,?,?)", p.scope().tenantId(), id, attempt, state, http, reason, ref, next == null ? null : Timestamp.from(next), p.actor());
    }
    private void end(Principal p, UUID id, String state, String reason) { event(p, id, null, state, null, reason, null, null); audit.record(p, "TEXT_REMINDER", "mh_text", id.toString(), PURPOSE, state + "_" + reason); }
    private Claim claim(Principal self, UUID id) {
        gate.requireAuthenticated(self, "TEXT_REMINDER"); UUID t = self.scope().tenantId(); lock(t, "message:" + id);
        Latest l = latest(t, id);
        if (l != null && (!Set.of("STARTED", "RETRY", "REQUEUED").contains(l.state()) || l.next() != null && l.next().isAfter(Instant.now()))) return null;
        // The person may have stopped, changed the number or linked another phone since: then this message is never sent.
        var to = db.query("select u.phone,u.language " + READY + " and a.person_id=(select m.recipient_id from mh_text m where m.tenant_id=a.tenant_id and m.text_id=?) and u.request_id=(select m.request_id from mh_text m where m.tenant_id=a.tenant_id and m.text_id=?)", (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, t, id, id);
        if (to.isEmpty()) { end(self, id, "CANCELLED", "NO_LONGER_WANTED"); return null; }
        if (used(t, id) >= settings.maxAttempts()) { end(self, id, "FAILED", "SMS_NO_ANSWER"); return null; }
        UUID attempt = UUID.randomUUID(); event(self, id, attempt, "STARTED", null, null, null, Instant.now().plus(settings.lease()));
        return new Claim(id, attempt, to.getFirst()[0], to.getFirst()[1]);
    }
    private void complete(Principal self, Claim c, TextSender.Outcome o) {
        gate.requireAuthenticated(self, "TEXT_REMINDER"); UUID t = self.scope().tenantId(), id = c.text(); lock(t, "message:" + id);
        Latest l = latest(t, id);
        // A late answer of an attempt that was given up counts only if the message was sent.
        if (!c.attempt().equals(l.attempt()) && (o.kind() != TextSender.Kind.SENT || "SENT".equals(l.state()))) return;
        int used = used(t, id); String state = o.kind() == TextSender.Kind.RETRY && used >= settings.maxAttempts() ? "FAILED" : o.kind().name();
        event(self, id, c.attempt(), state, o.httpStatus(), o.reason(), o.providerRef(), state.equals("RETRY") ? Instant.now().plus(settings.backoff(used)) : null);
        audit.record(self, "TEXT_REMINDER", "mh_text", id.toString(), PURPOSE, state + (o.reason() == null ? "" : "_" + o.reason()));
    }

    // ------------------------------------------------------------------ staff: is it working?
    public Delivery delivery(Principal p) { return tx.execute(s -> { gate.require(p, "CITIZEN_TEXTS_READ", CitizenOfficeService.INBOX); return delivered(p.scope().tenantId()); }); }
    private Delivery delivered(UUID t) {
        return db.queryForObject("select count(*) filter (where l.state='SENT' and l.occurred_at>clock_timestamp()-interval '30 days'),count(*) filter (where " + WAITING + ") from mh_text m" + LAST + "where m.tenant_id=?", (rs, i) -> new Delivery(sender.configured(t), rs.getLong(1), rs.getLong(2),
            db.query("select m.text_id,l.occurred_at,l.reason,l.http_status from mh_text m" + LAST + "where m.tenant_id=? and l.state='FAILED' order by l.occurred_at desc limit 100", (r, j) -> new Failure(r.getObject(1, UUID.class), r.getTimestamp(2).toInstant(), r.getString(3), (Integer) r.getObject(4)), t)), t);
    }
    /** Puts a message that was given up back in the queue. */
    public Delivery again(Principal p, UUID id) {
        return tx.execute(s -> {
            gate.require(p, "CITIZEN_TEXT_RETRY", CitizenOfficeService.INBOX); UUID t = p.scope().tenantId(); lock(t, "message:" + id);
            if (db.queryForList("select 1 from mh_text where tenant_id=? and text_id=?", Integer.class, t, id).isEmpty()) throw new FoundationExceptions.Missing();
            Latest l = latest(t, id); if (l == null || !l.state().equals("FAILED")) throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
            event(p, id, null, "REQUEUED", null, null, null, null); audit.record(p, "CITIZEN_TEXT_RETRY", "mh_text", id.toString(), "immunisation_programme", "REQUEUED");
            return delivered(t);
        });
    }
}
