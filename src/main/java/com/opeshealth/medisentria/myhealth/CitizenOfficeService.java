package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.myhealth.MyHealthService.*;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The staff side of the citizen app: codes and children, answers, concerns, corrections, the directory of centres and official notices. A concern is a sign to check: nothing here creates a case. */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CitizenOfficeService {
    private static final Set<String> IMM = Set.of("immunisation_programme");
    public static final Gate.Requirement LINK = Gate.Requirement.of(Set.of("vaccinator", "epi_officer"), IMM, false);
    public static final Gate.Requirement INBOX = Gate.Requirement.of(Set.of("epi_officer"), IMM, false);
    public static final Gate.Requirement CONCERNS = Gate.Requirement.of(Set.of("surveillance_officer", "district_officer"), Set.of("disease_surveillance"), false);
    public static final Gate.Requirement NOTICE_PROPOSE = Gate.Requirement.of(Set.of("epi_officer", "government_reviewer"), IMM, false);
    public static final Gate.Requirement NOTICE_DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), IMM, true);
    private static final String LETTERS = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The code is shown once and kept only as a fingerprint. */
    public record Code(String code, Instant expiresAt) {}
    public record ChildCommand(UUID childId, String evidenceRef, boolean end) {}
    public record Link(boolean appLinked, Instant linkedAt, List<ChildLink> children) {}
    public record ChildLink(UUID personId, String givenName, String familyName, LocalDate birthDate) {}
    public record Item(UUID id, String about, String topic, String centre, String person, UUID personId, String lastBody, Instant at, boolean waiting, String wanted, String proof, String state, List<Message> messages) {}
    public record ConcernItem(UUID concernId, String kind, String regionCode, String place, LocalDate since, String howMany, String details, boolean canAnswer, Instant sentAt, List<Step> steps, List<Message> messages) {}
    public record CentreCommand(UUID facilityId, String name, String place, List<String> days, LocalTime opens, LocalTime closes, List<String> vaccines, boolean listed) {}
    public record NoticeCommand(UUID noticeId, String titleEn, String titleFr, String bodyEn, String bodyFr, String regionCode, LocalDate validUntil) {}
    public record NoticeItem(UUID noticeId, String titleEn, String titleFr, String bodyEn, String bodyFr, String regionCode, LocalDate validUntil, String proposedBy, String state) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final GeographyService geography;
    CitizenOfficeService(JdbcTemplate db, Gate gate, AuditService audit, GeographyService geography) { this.db = db; this.gate = gate; this.audit = audit; this.geography = geography; }

    private void person(UUID t, UUID id) { if (id == null || db.queryForList("select 1 from imm_person where tenant_id=? and person_id=?", Integer.class, t, id).isEmpty()) throw new FoundationExceptions.Missing(); }

    // ------------------------------------------------------------------ on the person's record
    @Transactional
    public Code code(Principal p, UUID person, String identityRef) {
        gate.require(p, "CITIZEN_CODE_ISSUE", LINK); UUID t = p.scope().tenantId(); person(t, person); Check.match(identityRef, Check.REF, "identityRef");
        var s = new StringBuilder(); for (int i = 0; i < 8; i++) s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        Instant until = Instant.now().plus(Duration.ofDays(7)); UUID id = UUID.randomUUID();
        db.update("insert into mh_code(tenant_id,code_id,person_id,code_hash,expires_at,issued_by) values (?,?,?,?,?,?)", t, id, person, MyHealthService.hash(t, s.toString()), java.sql.Timestamp.from(until), p.actor());
        audit.record(p, "CITIZEN_CODE_ISSUE", "imm_person", person.toString(), "immunisation_programme", "IDENTITY_CHECKED", identityRef);
        return new Code(s.insert(4, '-').toString(), until);
    }
    @Transactional(readOnly = true)
    public Link link(Principal p, UUID person) { gate.require(p, "CITIZEN_LINK_READ", LINK); UUID t = p.scope().tenantId(); person(t, person); return linkOf(t, person); }
    private Link linkOf(UUID t, UUID person) {
        var since = db.query("select created_at from mh_account where tenant_id=? and person_id=? order by seq desc limit 1", (rs, i) -> rs.getTimestamp(1).toInstant(), t, person);
        return new Link(!since.isEmpty(), since.isEmpty() ? null : since.getFirst(), db.query(MyHealthService.CHILDREN, (rs, i) -> new ChildLink(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)), t, person));
    }
    @Transactional
    public Link child(Principal p, UUID guardian, ChildCommand c) {
        gate.require(p, "CITIZEN_CHILD_LINK", LINK); UUID t = p.scope().tenantId(); Check.required(c, "command"); person(t, guardian); person(t, c.childId()); Check.match(c.evidenceRef(), Check.REF, "evidenceRef");
        if (guardian.equals(c.childId())) throw gate.reject(p, "CITIZEN_CHILD_LINK", "imm_person", guardian.toString(), "immunisation_programme", "NOT_A_CHILD_OF_THIS_PERSON");
        if (!c.end() && !Boolean.TRUE.equals(db.queryForObject("select c.birth_date>current_date-interval '18 years' and g.birth_date<=c.birth_date-interval '12 years' from imm_person c join imm_person g on g.tenant_id=c.tenant_id and g.person_id=? where c.tenant_id=? and c.person_id=?", Boolean.class, guardian, t, c.childId())))
            throw gate.reject(p, "CITIZEN_CHILD_LINK", "imm_person", guardian.toString(), "immunisation_programme", "NOT_A_CHILD_OF_THIS_PERSON");
        db.update("insert into mh_family(tenant_id,guardian_id,child_id,state,evidence_ref,actor) values (?,?,?,?,?,?)", t, guardian, c.childId(), c.end() ? "ENDED" : "LINKED", c.evidenceRef(), p.actor());
        audit.record(p, "CITIZEN_CHILD_LINK", "imm_person", c.childId().toString(), "immunisation_programme", c.end() ? "ENDED" : "LINKED");
        return linkOf(t, guardian);
    }

    // ------------------------------------------------------------------ questions and corrections
    private static final String ITEMS = "select h.thread_id,h.about,h.topic,(select c.name from mh_centre c where c.tenant_id=h.tenant_id and c.facility_id=h.facility_id order by c.seq desc limit 1),n.given_name||' '||n.family_name,n.person_id,l.body,coalesce(l.created_at,h.created_at),coalesce(not l.from_staff,true),"
        + "k.wanted,k.proof,case when k.correction_id is null then null else coalesce((select e.state from mh_correction_event e where e.tenant_id=k.tenant_id and e.correction_id=k.correction_id),'SENT') end from mh_thread h join mh_account a on a.tenant_id=h.tenant_id and a.account_id=h.account_id"
        + " left join mh_correction k on k.tenant_id=h.tenant_id and k.correction_id=h.thread_id join imm_person n on n.tenant_id=h.tenant_id and n.person_id=coalesce(k.person_id,a.person_id)"
        + " left join lateral (select m.body,m.created_at,m.from_staff from mh_message m where m.tenant_id=h.tenant_id and m.thread_id=h.thread_id order by m.seq desc limit 1) l on true where h.tenant_id=? and h.about<>'CONCERN' ";
    private List<Item> items(UUID t, String more, Object... args) {
        List<Object> all = new ArrayList<>(List.of(t)); all.addAll(List.of(args));
        return db.query(ITEMS + more, (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getBoolean(9), rs.getString(10), rs.getString(11), rs.getString(12), List.of()), all.toArray());
    }
    private Item item(UUID t, UUID id) {
        Item x = items(t, "and h.thread_id=?", Check.required(id, "threadId")).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
        return new Item(x.id(), x.about(), x.topic(), x.centre(), x.person(), x.personId(), x.lastBody(), x.at(), x.waiting(), x.wanted(), x.proof(), x.state(), MyHealthService.messages(db, t, id));
    }
    /** Those waiting for an answer first, the oldest at the top. */
    @Transactional(readOnly = true)
    public List<Item> inbox(Principal p) { gate.require(p, "CITIZEN_INBOX_READ", INBOX); return items(p.scope().tenantId(), "order by 9 desc,case when coalesce(not l.from_staff,true) then coalesce(l.created_at,h.created_at) end asc,8 desc limit 200"); }
    @Transactional(readOnly = true)
    public Item open(Principal p, UUID id) { gate.require(p, "CITIZEN_INBOX_READ", INBOX); return item(p.scope().tenantId(), id); }
    private void say(Principal p, UUID thread, UUID message, String body) {
        Check.required(message, "messageId"); Check.text(body, 1000, "body");
        db.update("insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body) values (?,?,?,true,?,?) on conflict do nothing", p.scope().tenantId(), message, thread, p.actor(), body.trim());
    }
    @Transactional
    public Item answer(Principal p, UUID id, MessageCommand c) {
        gate.require(p, "CITIZEN_ANSWER", INBOX); UUID t = p.scope().tenantId(); Check.required(c, "command"); item(t, id);
        say(p, id, c.messageId(), c.body()); audit.record(p, "CITIZEN_ANSWER", "mh_thread", id.toString(), "immunisation_programme", "SENT");
        return item(t, id);
    }
    /** Closes the request with an answer. The record itself is corrected on the person's record, by the usual rules; this never changes it. */
    @Transactional
    public Item decide(Principal p, UUID id, String state, MessageCommand c) {
        gate.require(p, "CITIZEN_CORRECTION_DECIDE", INBOX); UUID t = p.scope().tenantId(); Check.in(state, Set.of("DONE", "REFUSED"), "state"); Check.required(c, "command");
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + "mh_correction:" + id);
        Item x = item(t, id); if (!"CORRECTION".equals(x.about())) throw new FoundationExceptions.Missing();
        if (!"SENT".equals(x.state())) throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
        db.update("insert into mh_correction_event(tenant_id,correction_id,state,actor) values (?,?,?,?)", t, id, state, p.actor()); say(p, id, c.messageId(), c.body());
        audit.record(p, "CITIZEN_CORRECTION_DECIDE", "mh_correction", id.toString(), "immunisation_programme", state);
        return item(t, id);
    }

    // ------------------------------------------------------------------ concerns
    private List<ConcernItem> concerns(UUID t, UUID one) {
        List<Object> args = new ArrayList<>(List.of(t)); if (one != null) args.add(one);
        return db.query("select concern_id,kind,region_code,place,since,how_many,details,account_id is not null,created_at from mh_concern c where tenant_id=? " + (one == null ? "" : "and concern_id=? ") + "order by exists(select 1 from mh_concern_event e where e.tenant_id=c.tenant_id and e.concern_id=c.concern_id and e.state='CLOSED'),created_at desc limit 200",
            (rs, i) -> { UUID id = rs.getObject(1, UUID.class); return new ConcernItem(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getString(6), rs.getString(7), rs.getBoolean(8), rs.getTimestamp(9).toInstant(),
                db.query("select state,occurred_at from mh_concern_event where tenant_id=? and concern_id=? order by seq", (r, j) -> new Step(r.getString(1), r.getTimestamp(2).toInstant()), t, id), one == null ? List.of() : MyHealthService.messages(db, t, id)); }, args.toArray());
    }
    @Transactional(readOnly = true)
    public List<ConcernItem> concerns(Principal p) { gate.require(p, "CITIZEN_CONCERN_READ", CONCERNS); return concerns(p.scope().tenantId(), null); }
    @Transactional
    public ConcernItem concern(Principal p, UUID id) {
        gate.require(p, "CITIZEN_CONCERN_READ", CONCERNS); UUID t = p.scope().tenantId();
        if (concerns(t, Check.required(id, "concernId")).isEmpty()) throw new FoundationExceptions.Missing();
        db.update("insert into mh_concern_event(tenant_id,concern_id,state,actor) values (?,?,'READ',?) on conflict do nothing", t, id, p.actor());
        return concerns(t, id).getFirst();
    }
    /** state READ only adds an answer; REFERRED names the signal or case an officer opened in the usual place; CLOSED ends it. */
    @Transactional
    public ConcernItem act(Principal p, UUID id, String state, String reference, MessageCommand c) {
        gate.require(p, "CITIZEN_CONCERN_DECIDE", CONCERNS); UUID t = p.scope().tenantId(); Check.in(state, Set.of("READ", "REFERRED", "CLOSED"), "state");
        if (state.equals("REFERRED")) Check.match(reference, Check.REF, "reference");
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + "mh_concern:" + id);
        ConcernItem x = concern(p, id);
        if (!state.equals("READ")) {
            if (x.steps().stream().anyMatch(s -> s.state().equals("CLOSED") || s.state().equals(state))) throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
            db.update("insert into mh_concern_event(tenant_id,concern_id,state,reference,actor) values (?,?,?,?,?)", t, id, state, state.equals("REFERRED") ? reference : null, p.actor());
        }
        if (c != null && c.body() != null && !c.body().isBlank()) {
            if (!x.canAnswer()) throw gate.reject(p, "CITIZEN_CONCERN_DECIDE", "mh_concern", id.toString(), "disease_surveillance", "SENT_WITHOUT_NAME");
            say(p, id, c.messageId(), c.body());
        }
        audit.record(p, "CITIZEN_CONCERN_DECIDE", "mh_concern", id.toString(), "disease_surveillance", state);
        return concerns(t, id).getFirst();
    }

    // ------------------------------------------------------------------ directory of centres
    @Transactional(readOnly = true)
    public List<Centre> centres(Principal p) { gate.require(p, "CITIZEN_CENTRE_LIST", INBOX); return MyHealthService.centres(db, p.scope().tenantId()); }
    @Transactional
    public List<Centre> centre(Principal p, CentreCommand c) {
        gate.require(p, "CITIZEN_CENTRE_SAVE", INBOX); UUID t = p.scope().tenantId(); Check.required(c, "command"); Check.required(c.facilityId(), "facilityId"); Check.text(c.name(), 120, "name"); Check.text(c.place(), 120, "place");
        List<String> order = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
        if (c.days() == null || c.days().isEmpty() || !order.containsAll(c.days())) throw new IllegalArgumentException("Invalid days");
        if (c.opens() == null || c.closes() == null || !c.closes().isAfter(c.opens())) throw new IllegalArgumentException("Invalid opens");
        if (c.vaccines() == null || c.vaccines().isEmpty() || c.vaccines().size() > 30) throw new IllegalArgumentException("Invalid vaccines");
        c.vaccines().forEach(v -> Check.match(v, Check.CODE, "vaccines")); String vaccines = String.join(",", new LinkedHashSet<>(c.vaccines())); if (vaccines.length() > 300) throw new IllegalArgumentException("Invalid vaccines");
        if (db.queryForList("select 1 from facility_submission where tenant_id=? and facility_ref=?", Integer.class, t, c.facilityId()).isEmpty()) throw new FoundationExceptions.Missing();
        db.update("insert into mh_centre(tenant_id,facility_id,name,place,days,opens,closes,vaccines,listed,actor) values (?,?,?,?,?,?,?,?,?,?)", t, c.facilityId(), c.name().trim(), c.place().trim(), String.join(",", order.stream().filter(c.days()::contains).toList()), c.opens(), c.closes(), vaccines, c.listed(), p.actor());
        audit.record(p, "CITIZEN_CENTRE_SAVE", "facility", c.facilityId().toString(), "immunisation_programme", c.listed() ? "LISTED" : "HIDDEN");
        return MyHealthService.centres(db, t);
    }

    // ------------------------------------------------------------------ official notices: one proposes, another approves
    private static final String NOTICE = "select n.*,coalesce((select e.state from mh_notice_event e where e.tenant_id=n.tenant_id and e.notice_id=n.notice_id order by e.seq desc limit 1),'PROPOSED') as state from mh_notice n where n.tenant_id=? ";
    private List<NoticeItem> notices(UUID t) {
        return db.query(NOTICE + "order by n.seq desc limit 100", (rs, i) -> new NoticeItem(rs.getObject("notice_id", UUID.class), rs.getString("title_en"), rs.getString("title_fr"), rs.getString("body_en"), rs.getString("body_fr"), rs.getString("region_code"), rs.getObject("valid_until", LocalDate.class), rs.getString("proposed_by"), rs.getString("state")), t);
    }
    @Transactional(readOnly = true)
    public List<NoticeItem> notices(Principal p) { gate.require(p, "CITIZEN_NOTICE_LIST", NOTICE_PROPOSE); return notices(p.scope().tenantId()); }
    @Transactional
    public List<NoticeItem> propose(Principal p, NoticeCommand c) {
        gate.require(p, "CITIZEN_NOTICE_PROPOSE", NOTICE_PROPOSE); UUID t = p.scope().tenantId(); Check.required(c, "command"); Check.required(c.noticeId(), "noticeId");
        Check.text(c.titleEn(), 120, "titleEn"); Check.text(c.titleFr(), 120, "titleFr"); Check.text(c.bodyEn(), 2000, "bodyEn"); Check.text(c.bodyFr(), 2000, "bodyFr");
        if (c.validUntil() == null || c.validUntil().isBefore(LocalDate.now()) || c.validUntil().isAfter(LocalDate.now().plusYears(1))) throw new IllegalArgumentException("Invalid validUntil");
        if (c.regionCode() != null && geography.unitsEffective(p.scope(), LocalDate.now()).stream().noneMatch(u -> u.level().equals("REGION") && u.code().equals(c.regionCode()))) throw new IllegalArgumentException("Invalid regionCode");
        if (db.update("insert into mh_notice(tenant_id,notice_id,title_en,title_fr,body_en,body_fr,region_code,valid_until,proposed_by) values (?,?,?,?,?,?,?,?,?) on conflict do nothing", t, c.noticeId(), c.titleEn().trim(), c.titleFr().trim(), c.bodyEn().trim(), c.bodyFr().trim(), c.regionCode(), c.validUntil(), p.actor()) == 1)
            audit.record(p, "CITIZEN_NOTICE_PROPOSE", "mh_notice", c.noticeId().toString(), "immunisation_programme", "PROPOSED");
        return notices(t);
    }
    @Transactional
    public List<NoticeItem> decideNotice(Principal p, UUID id, String state, String approvalRef) {
        gate.require(p, "CITIZEN_NOTICE_DECIDE", NOTICE_DECIDE); UUID t = p.scope().tenantId(); Check.in(state, Set.of("APPROVED", "REJECTED", "WITHDRAWN"), "state"); Check.match(approvalRef, Check.REF, "approvalRef");
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + "mh_notice:" + id);
        NoticeItem n = notices(t).stream().filter(x -> x.noticeId().equals(id)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (state.equals("WITHDRAWN") ? !n.state().equals("APPROVED") : !n.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
        if (!state.equals("WITHDRAWN") && n.proposedBy().equals(p.actor())) throw gate.reject(p, "CITIZEN_NOTICE_DECIDE", "mh_notice", id.toString(), "immunisation_programme", "SELF_APPROVAL");
        db.update("insert into mh_notice_event(tenant_id,notice_id,state,actor,approval_ref) values (?,?,?,?,?)", t, id, state, p.actor(), approvalRef);
        audit.record(p, "CITIZEN_NOTICE_DECIDE", "mh_notice", id.toString(), "immunisation_programme", state);
        return notices(t);
    }
}
