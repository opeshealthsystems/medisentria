package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitView;
import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.ImmunisationService.*;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService.CertificateView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The citizen app (SPEC.md V5, V10 to V12). No role is involved: the right to read comes from the link a health centre made between this sign-in and one person. Every read starts from that person;
 * the identifier of anybody else reads as not found. The newest link of a person replaces the older ones, so a lost phone is cut off by giving a new code.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MyHealthService {
    static final String PURPOSE = "own_record";
    static final int WRONG_CODES = 5, CONCERNS_A_DAY = 5, MESSAGES_A_DAY = 30;

    public record Card(UUID personId, String givenName, String familyName, LocalDate birthDate, String gender, List<Dose> doses, List<FollowUp> next, List<String> notKnown) {}
    /** A dose without the names or references of staff. */
    public record Dose(String vaccineCode, int doseNumber, Instant givenAt, String batch, String centre, String source) {}
    public record Region(String code, String name) {}
    public record Preferences(String regionCode, boolean due, boolean notices, boolean answers) {}
    public record Overview(boolean linked, Card me, Instant linkedAt, List<Card> children, List<CertificateView> certificates, int unread, Preferences preferences, List<HealthTextService.Name> vaccineNames) {}
    public record Preview(String givenName, String familyName, LocalDate birthDate, List<Child> children) {}
    public record Child(String givenName, String familyName, LocalDate birthDate) {}
    public record CodeCommand(String code, LocalDate birthDate) {}
    public record Centre(UUID centreId, String name, String place, String code, List<String> days, String opens, String closes, List<String> vaccines) {}
    /** level: HIGHER, USUAL, LOWER or TOO_FEW. Never a number. */
    public record Trend(String conditionCode, String level) {}
    public record Notice(UUID noticeId, String titleEn, String titleFr, String bodyEn, String bodyFr, String regionCode, LocalDate publishedOn) {}
    public record Area(Region region, List<Region> regions, List<Trend> trends, List<Notice> notices, List<HealthTextService.Advice> advice) {}
    public record ConcernCommand(UUID concernId, String kind, String regionCode, String place, LocalDate since, String howMany, String details, boolean withMyName) {}
    public record Step(String state, Instant at) {}
    public record Concern(UUID concernId, String kind, String place, LocalDate since, String howMany, String details, Instant sentAt, List<Step> steps) {}
    public record ThreadCommand(UUID threadId, UUID centreId, String topic, String body) {}
    public record MessageCommand(UUID messageId, String body) {}
    public record Message(UUID messageId, boolean fromStaff, String body, Instant at) {}
    public record Conversation(UUID threadId, String about, String centre, String topic, String lastBody, Instant lastAt, boolean unread, List<Message> messages) {}
    public record CorrectionCommand(UUID correctionId, UUID personId, String field, String wanted, String proof) {}
    public record Correction(UUID correctionId, String field, String wanted, Instant sentAt, String state) {}
    /** role: the job of whoever acted, never a name. */
    public record Access(Instant at, String action, String role) {}

    record Account(UUID id, UUID person, Instant since) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final ImmunisationService immunisation;
    private final VaccinationCertificateService certificates;
    private final GeographyService geography;
    private final FacilityService facilities;
    MyHealthService(JdbcTemplate db, Gate gate, AuditService audit, ImmunisationService immunisation, VaccinationCertificateService certificates, GeographyService geography, FacilityService facilities) {
        this.db = db; this.gate = gate; this.audit = audit; this.immunisation = immunisation; this.certificates = certificates; this.geography = geography; this.facilities = facilities;
    }

    // ------------------------------------------------------------------ who is asking
    private Optional<Account> find(Principal p) {
        return db.query("select a.account_id,a.person_id,a.created_at from mh_account a where a.tenant_id=? and a.subject=? and a.seq=(select max(x.seq) from mh_account x where x.tenant_id=a.tenant_id and x.subject=a.subject)"
                + " and a.seq=(select max(y.seq) from mh_account y where y.tenant_id=a.tenant_id and y.person_id=a.person_id)",
            (rs, i) -> new Account(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant()), p.scope().tenantId(), p.actor()).stream().findFirst();
    }
    Account account(Principal p, String action) {
        gate.requireAuthenticated(p, action);
        return find(p).orElseThrow(() -> gate.reject(p, action, "mh_account", "none", PURPOSE, "NOT_LINKED"));
    }
    /** The newest entry of a link decides; a link ends on the child's 18th birthday. */
    static final String CHILDREN = "select n.person_id,n.given_name,n.family_name,n.birth_date from mh_family f join imm_person n on n.tenant_id=f.tenant_id and n.person_id=f.child_id where f.tenant_id=? and f.guardian_id=? and f.state='LINKED'"
        + " and f.seq=(select max(x.seq) from mh_family x where x.tenant_id=f.tenant_id and x.guardian_id=f.guardian_id and x.child_id=f.child_id) and n.birth_date>current_date-interval '18 years' order by n.birth_date desc,n.person_id";
    List<UUID> people(Principal p, Account a) {
        List<UUID> out = new ArrayList<>(List.of(a.person()));
        out.addAll(db.query(CHILDREN, (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), a.person()));
        return out;
    }

    // ------------------------------------------------------------------ linking the phone
    static String hash(UUID tenant, String code) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((tenant + ":" + code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")).getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private record Code(UUID id, UUID person) {}
    private Code code(Principal p, CodeCommand c) {
        gate.requireAuthenticated(p, "MY_HEALTH_LINK");
        Check.required(c, "command"); Check.text(c.code(), 20, "code"); Check.required(c.birthDate(), "birthDate");
        UUID t = p.scope().tenantId();
        Long wrong = db.queryForObject("select count(*) from audit_event where tenant_id=? and actor=? and action='MY_HEALTH_LINK' and decision='DENY' and reason_code='CODE_NOT_ACCEPTED' and occurred_at>clock_timestamp()-interval '24 hours'", Long.class, t, p.actor());
        if (wrong != null && wrong >= WRONG_CODES) throw gate.reject(p, "MY_HEALTH_LINK", "mh_code", "none", PURPOSE, "TOO_MANY_WRONG_CODES");
        // One answer for every kind of failure, so that nobody learns whether a code or a birth date was right.
        return db.query("select c.code_id,c.person_id from mh_code c join imm_person n on n.tenant_id=c.tenant_id and n.person_id=c.person_id where c.tenant_id=? and c.code_hash=? and n.birth_date=? and c.expires_at>clock_timestamp()"
                + " and not exists(select 1 from mh_account a where a.tenant_id=c.tenant_id and a.code_id=c.code_id) and not exists(select 1 from mh_code x where x.tenant_id=c.tenant_id and x.person_id=c.person_id and x.created_at>c.created_at)",
            (rs, i) -> new Code(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), t, hash(t, c.code()), c.birthDate()).stream().findFirst()
            .orElseThrow(() -> gate.reject(p, "MY_HEALTH_LINK", "mh_code", "none", PURPOSE, "CODE_NOT_ACCEPTED"));
    }
    @Transactional
    public Preview preview(Principal p, CodeCommand c) {
        Code k = code(p, c); UUID t = p.scope().tenantId();
        var kids = db.query(CHILDREN, (rs, i) -> new Child(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)), t, k.person());
        return db.queryForObject("select given_name,family_name,birth_date from imm_person where tenant_id=? and person_id=?", (rs, i) -> new Preview(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class), kids), t, k.person());
    }
    @Transactional
    public Overview link(Principal p, CodeCommand c) {
        UUID t = p.scope().tenantId();
        lock(p, "mh_link:" + p.actor());
        Code k = code(p, c); UUID id = UUID.randomUUID();
        lock(p, "mh_code:" + k.id()); code(p, c); // still unused once we hold the lock
        db.update("insert into mh_account(tenant_id,account_id,subject,person_id,code_id) values (?,?,?,?,?)", t, id, p.actor(), k.person(), k.id());
        audit.record(p, "MY_HEALTH_LINK", "mh_account", id.toString(), PURPOSE, "LINKED");
        return overview(p);
    }

    // ------------------------------------------------------------------ record
    private Card card(Principal p, UUID person) {
        PersonView v = immunisation.linkedRecord(p, person);
        Map<String, String> names = db.query("select distinct on (facility_id) facility_id::text,name from mh_centre where tenant_id=? order by facility_id,seq desc", rs -> { Map<String, String> m = new HashMap<>(); while (rs.next()) m.put(rs.getString(1), rs.getString(2)); return m; }, p.scope().tenantId());
        var doses = v.doses().stream().filter(d -> !d.voided()).map(d -> new Dose(d.vaccineCode(), d.doseNumber(), d.administeredAt(), d.batchRef(), names.get(d.facilityRef().replace("facility:", "")), d.source())).toList();
        return new Card(person, v.givenName(), v.familyName(), v.birthDate(), v.gender(), doses, v.followUp(), v.unknownHistory());
    }
    @Transactional
    public Overview overview(Principal p) {
        gate.requireAuthenticated(p, "MY_HEALTH_READ");
        var found = find(p);
        if (found.isEmpty()) return new Overview(false, null, null, List.of(), List.of(), 0, null, List.of());
        Account a = found.get(); List<UUID> people = people(p, a);
        return new Overview(true, card(p, a.person()), a.since(), people.stream().skip(1).map(x -> card(p, x)).toList(), certificates.linkedCertificates(p, people), (int) threads(p, a).stream().filter(Conversation::unread).count(), preferences(p, a), HealthTextService.vaccines(db, p.scope().tenantId()));
    }
    @Transactional
    public CertificateView block(Principal p, UUID certificate, String reason) {
        Account a = account(p, "MY_HEALTH_CERTIFICATE_BLOCK");
        Check.in(reason, Set.of("HOLDER_LOST_IT", "HOLDER_REPORTS_MISUSE", "HOLDER_REPORTS_WRONG_DETAILS"), "reasonCode");
        CertificateView v = certificates.blockOwn(p, certificate, people(p, a), reason);
        audit.record(p, "MY_HEALTH_CERTIFICATE_BLOCK", "cert_certificate", certificate.toString(), PURPOSE, reason);
        return v;
    }
    private Preferences preferences(Principal p, Account a) {
        return db.query("select region_code,due,notices,answers from mh_preference where tenant_id=? and account_id=? order by seq desc limit 1", (rs, i) -> new Preferences(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3), rs.getBoolean(4)), p.scope().tenantId(), a.id())
            .stream().findFirst().orElse(new Preferences(null, true, true, true));
    }
    @Transactional
    public Preferences prefer(Principal p, Preferences c) {
        Account a = account(p, "MY_HEALTH_PREFERENCES"); Check.required(c, "command");
        if (c.regionCode() != null) region(p, c.regionCode());
        db.update("insert into mh_preference(tenant_id,account_id,region_code,due,notices,answers) values (?,?,?,?,?,?)", p.scope().tenantId(), a.id(), c.regionCode(), c.due(), c.notices(), c.answers());
        audit.record(p, "MY_HEALTH_PREFERENCES", "mh_account", a.id().toString(), PURPOSE, "SAVED");
        return preferences(p, a);
    }
    private static final Map<String, Integer> JOBS = Map.of("vaccinator", 1, "epi_officer", 2, "clinical_reviewer", 3, "government_reviewer", 4);
    /** Everyone who opened or changed the record of the person or their children, newest first: the job, never the name. */
    @Transactional(readOnly = true)
    public List<Access> whoLooked(Principal p) {
        Account a = account(p, "MY_HEALTH_ACCESS_LOG"); UUID t = p.scope().tenantId(); List<UUID> people = people(p, a);
        String in = Check.placeholders(people.size());
        List<Object> args = new ArrayList<>(List.of(t)); args.addAll(people.stream().map(UUID::toString).toList());
        for (int i = 0; i < 2; i++) { args.add(t); args.addAll(people); }
        args.add(p.actor());
        return db.query("select e.occurred_at,e.action,(select string_agg(distinct g.role,',') from access_grant g where g.tenant_id=e.tenant_id and g.subject=e.actor and g.purpose='immunisation_programme') from audit_event e where e.tenant_id=? and e.decision='ALLOW'"
                + " and e.resource_ref in (select unnest(array[" + in + "]::text[]) union all select d.dose_id::text from imm_dose d where d.tenant_id=? and d.person_id in (" + in + ") union all select c.certificate_id::text from cert_certificate c where c.tenant_id=? and c.person_id in (" + in + "))"
                + " and e.actor<>? and e.action not like 'MY\\_HEALTH%' order by e.seq desc limit 100",
            (rs, i) -> new Access(rs.getTimestamp(1).toInstant(), rs.getString(2), rs.getString(3) == null ? null : Arrays.stream(rs.getString(3).split(",")).min(Comparator.comparingInt(x -> JOBS.getOrDefault(x, 9))).orElse(null)), args.toArray());
    }

    // ------------------------------------------------------------------ centres, area, notices
    static final String CENTRE = "select c.facility_id,c.name,c.place,s.official_code,c.days,to_char(c.opens,'HH24:MI'),to_char(c.closes,'HH24:MI'),c.vaccines from mh_centre c join facility_submission s on s.tenant_id=c.tenant_id and s.facility_ref=c.facility_id"
        + " and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) where c.tenant_id=? and c.listed and c.seq=(select max(y.seq) from mh_centre y where y.tenant_id=c.tenant_id and y.facility_id=c.facility_id)"
        + " and (select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1)='ACTIVATED' order by c.name,c.facility_id";
    static List<Centre> centres(JdbcTemplate db, UUID t) {
        return db.query(CENTRE, (rs, i) -> new Centre(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), List.of(rs.getString(5).split(",")), rs.getString(6), rs.getString(7), List.of(rs.getString(8).split(","))), t);
    }
    @Transactional(readOnly = true)
    public List<Centre> centres(Principal p) { account(p, "MY_HEALTH_CENTRES"); return centres(db, p.scope().tenantId()); }

    private List<UnitView> units(Principal p) { return geography.unitsEffective(p.scope(), LocalDate.now()); }
    private Region region(Principal p, String code) {
        return units(p).stream().filter(u -> u.level().equals("REGION") && u.code().equals(code)).map(u -> new Region(u.code(), u.name())).findFirst().orElseThrow(() -> new IllegalArgumentException("Invalid regionCode"));
    }
    /** The last 30 days against the average of the eleven periods before, for one region, in words. Below the small-number limit nothing is compared. */
    @Transactional(readOnly = true)
    public Area area(Principal p, String wanted) {
        Account a = account(p, "MY_HEALTH_AREA"); UUID t = p.scope().tenantId();
        Map<String, UnitView> units = units(p).stream().collect(Collectors.toMap(UnitView::code, u -> u, (x, y) -> x));
        List<Region> regions = units.values().stream().filter(u -> u.level().equals("REGION")).map(u -> new Region(u.code(), u.name())).sorted(Comparator.comparing(Region::name)).toList();
        String code = wanted != null ? wanted : preferences(p, a).regionCode();
        Region region = regions.stream().filter(r -> r.code().equals(code)).findFirst().orElse(null);
        if (region == null) return new Area(null, regions, List.of(), notices(t, null), List.of());
        List<UUID> inside = facilities.activeFacilityAreas(p.scope()).stream().filter(f -> region.code().equals(regionOf(units, f.geographyCode()))).map(FacilityService.AreaFacility::facilityRef).toList();
        List<Trend> trends = new ArrayList<>();
        if (!inside.isEmpty()) {
            int least = Settings.smallCountThreshold(db, t);
            List<Object> args = new ArrayList<>(List.of(t)); args.addAll(inside); args.add(t);
            db.query("select r.condition_code,count(x.event_time) filter (where x.event_time>now()-interval '30 days'),count(x.event_time) filter (where x.event_time<=now()-interval '30 days')/11.0 from (select distinct k.tenant_id,k.disease_code as condition_code from case_policy k"
                    + " join case_policy_event e on e.tenant_id=k.tenant_id and e.policy_id=k.policy_id and e.state='APPROVED') r left join case_signal x on x.tenant_id=? and x.condition_code=r.condition_code and x.event_time>now()-interval '360 days' and x.event_time<=now() and x.facility_id in (" + Check.placeholders(inside.size()) + ")"
                    + " and (select e.state from case_signal_event e where e.tenant_id=x.tenant_id and e.signal_id=x.signal_id order by e.seq desc limit 1)='CLASSIFIED' where r.tenant_id=? group by r.condition_code order by r.condition_code",
                rs -> { trends.add(new Trend(rs.getString(1), level(rs.getLong(2), rs.getDouble(3), least))); }, args.toArray());
        }
        return new Area(region, regions, trends, notices(t, region.code()), HealthTextService.advice(db, t));
    }
    static String level(long now, double usual, int least) { return now < least || usual < least ? "TOO_FEW" : now >= usual * 1.25 ? "HIGHER" : now <= usual * 0.75 ? "LOWER" : "USUAL"; }
    private static String regionOf(Map<String, UnitView> units, String code) {
        UnitView u = code == null ? null : units.get(code);
        for (int i = 0; u != null && i < 5; i++) { if (u.level().equals("REGION")) return u.code(); u = u.parentCode() == null ? null : units.get(u.parentCode()); }
        return null;
    }
    private List<Notice> notices(UUID t, String region) {
        return db.query("select n.notice_id,n.title_en,n.title_fr,n.body_en,n.body_fr,n.region_code,(e.occurred_at at time zone current_setting('TimeZone'))::date from mh_notice n join mh_notice_event e on e.tenant_id=n.tenant_id and e.notice_id=n.notice_id and e.state='APPROVED'"
                + " where n.tenant_id=? and n.valid_until>=current_date and (n.region_code is null or n.region_code=?) and not exists(select 1 from mh_notice_event w where w.tenant_id=n.tenant_id and w.notice_id=n.notice_id and w.state='WITHDRAWN') order by e.seq desc limit 30",
            (rs, i) -> new Notice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class)), t, region);
    }

    // ------------------------------------------------------------------ concerns: a sign to check, never a case
    @Transactional
    public List<Concern> report(Principal p, ConcernCommand c) {
        Account a = account(p, "MY_HEALTH_CONCERN"); UUID t = p.scope().tenantId();
        Check.required(c, "command"); Check.required(c.concernId(), "concernId"); Check.text(c.place(), 200, "place"); Check.required(c.since(), "since"); region(p, c.regionCode());
        Check.in(c.kind(), Set.of("PEOPLE_SICK", "ANIMALS", "BIRDS", "CROPS", "WATER", "OTHER"), "kind"); Check.in(c.howMany(), Set.of("1_TO_4", "5_TO_10", "OVER_10", "UNKNOWN"), "howMany");
        if (c.since().isAfter(LocalDate.now()) || c.since().isBefore(LocalDate.now().minusYears(1))) throw new IllegalArgumentException("Invalid since");
        String details = c.details() == null || c.details().isBlank() ? null : Check.text(c.details(), 1000, "details");
        lock(p, "mh_send:" + p.actor());
        if (!db.queryForList("select 1 from mh_concern where tenant_id=? and concern_id=?", Integer.class, t, c.concernId()).isEmpty()) return concerns(p, a); // sent twice by a weak connection
        limit(p, "MY_HEALTH_CONCERN", CONCERNS_A_DAY);
        db.update("insert into mh_concern(tenant_id,concern_id,account_id,kind,region_code,place,since,how_many,details) values (?,?,?,?,?,?,?,?,?)", t, c.concernId(), c.withMyName() ? a.id() : null, c.kind(), c.regionCode(), c.place().trim(), c.since(), c.howMany(), details);
        if (c.withMyName()) db.update("insert into mh_thread(tenant_id,thread_id,account_id,about,topic) values (?,?,?,'CONCERN',?)", t, c.concernId(), a.id(), c.kind());
        // Without a name the audit trail says that this person sent a concern, for the daily limit, but not which one.
        audit.record(p, "MY_HEALTH_CONCERN", "mh_concern", c.withMyName() ? c.concernId().toString() : "without-name", PURPOSE, "SENT");
        return concerns(p, a);
    }
    @Transactional(readOnly = true)
    public List<Concern> concerns(Principal p) { return concerns(p, account(p, "MY_HEALTH_CONCERN")); }
    private List<Concern> concerns(Principal p, Account a) {
        UUID t = p.scope().tenantId();
        return db.query("select concern_id,kind,place,since,how_many,details,created_at from mh_concern where tenant_id=? and account_id=? order by created_at desc limit 50", (rs, i) -> new Concern(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(),
            db.query("select state,occurred_at from mh_concern_event where tenant_id=? and concern_id=? order by seq", (r, j) -> new Step(r.getString(1), r.getTimestamp(2).toInstant()), t, rs.getObject(1, UUID.class))), t, a.id());
    }
    private void limit(Principal p, String action, int most) {
        Long n = db.queryForObject("select count(*) from audit_event where tenant_id=? and actor=? and action=? and decision='ALLOW' and occurred_at>clock_timestamp()-interval '24 hours'", Long.class, p.scope().tenantId(), p.actor(), action);
        if (n != null && n >= most) throw gate.reject(p, action, "mh_account", "none", PURPOSE, "DAILY_LIMIT_REACHED");
    }

    // ------------------------------------------------------------------ messages
    private static final String UNREAD = "exists(select 1 from mh_message m where m.tenant_id=h.tenant_id and m.thread_id=h.thread_id and m.from_staff and m.seq>coalesce((select max(z.message_seq) from mh_seen z where z.tenant_id=h.tenant_id and z.thread_id=h.thread_id),0))";
    private List<Conversation> threads(Principal p, Account a) {
        return db.query("select h.thread_id,h.about,(select c.name from mh_centre c where c.tenant_id=h.tenant_id and c.facility_id=h.facility_id order by c.seq desc limit 1),h.topic,l.body,coalesce(l.created_at,h.created_at)," + UNREAD
                + " from mh_thread h left join lateral (select m.body,m.created_at from mh_message m where m.tenant_id=h.tenant_id and m.thread_id=h.thread_id order by m.seq desc limit 1) l on true where h.tenant_id=? and h.account_id=? order by 6 desc limit 100",
            (rs, i) -> new Conversation(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getBoolean(7), List.of()), p.scope().tenantId(), a.id());
    }
    static List<Message> messages(JdbcTemplate db, UUID t, UUID thread) {
        return db.query("select * from (select seq,message_id,from_staff,body,created_at from mh_message where tenant_id=? and thread_id=? order by seq desc limit 200) x order by seq", (rs, i) -> new Message(rs.getObject(2, UUID.class), rs.getBoolean(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, thread);
    }
    @Transactional(readOnly = true)
    public List<Conversation> threads(Principal p) { return threads(p, account(p, "MY_HEALTH_MESSAGES")); }
    /** Opening a conversation marks what is shown as read. */
    @Transactional
    public Conversation thread(Principal p, UUID id) {
        Account a = account(p, "MY_HEALTH_MESSAGES"); UUID t = p.scope().tenantId();
        Conversation c = threads(p, a).stream().filter(x -> x.threadId().equals(id)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (c.unread()) db.update("insert into mh_seen(tenant_id,thread_id,message_seq) select ?,?,max(seq) from mh_message where tenant_id=? and thread_id=? on conflict do nothing", t, id, t, id);
        return new Conversation(c.threadId(), c.about(), c.centre(), c.topic(), c.lastBody(), c.lastAt(), false, messages(db, t, id));
    }
    @Transactional
    public Conversation ask(Principal p, ThreadCommand c) {
        Account a = account(p, "MY_HEALTH_MESSAGE"); UUID t = p.scope().tenantId();
        Check.required(c, "command"); Check.required(c.threadId(), "threadId"); Check.in(c.topic(), Set.of("VACCINE_CHILD", "VACCINE_ADULT", "CERTIFICATE", "OTHER"), "topic"); Check.text(c.body(), 1000, "body");
        if (centres(db, t).stream().noneMatch(x -> x.centreId().equals(c.centreId()))) throw new IllegalArgumentException("Invalid centreId");
        lock(p, "mh_send:" + p.actor());
        if (db.queryForList("select 1 from mh_thread where tenant_id=? and thread_id=?", Integer.class, t, c.threadId()).isEmpty()) {
            db.update("insert into mh_thread(tenant_id,thread_id,account_id,about,facility_id,topic) values (?,?,?,'CENTRE',?,?)", t, c.threadId(), a.id(), c.centreId(), c.topic());
            say(p, c.threadId(), c.threadId(), c.body());
        }
        return thread(p, c.threadId());
    }
    @Transactional
    public Conversation write(Principal p, UUID thread, MessageCommand c) {
        Account a = account(p, "MY_HEALTH_MESSAGE"); UUID t = p.scope().tenantId();
        Check.required(c, "command"); Check.required(c.messageId(), "messageId"); Check.text(c.body(), 1000, "body");
        if (threads(p, a).stream().noneMatch(x -> x.threadId().equals(thread))) throw new FoundationExceptions.Missing();
        lock(p, "mh_send:" + p.actor());
        if (db.queryForList("select 1 from mh_message where tenant_id=? and message_id=?", Integer.class, t, c.messageId()).isEmpty()) say(p, thread, c.messageId(), c.body());
        return thread(p, thread);
    }
    private void say(Principal p, UUID thread, UUID id, String body) {
        limit(p, "MY_HEALTH_MESSAGE", MESSAGES_A_DAY);
        db.update("insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body) values (?,?,?,false,?,?)", p.scope().tenantId(), id, thread, p.actor(), body.trim());
        audit.record(p, "MY_HEALTH_MESSAGE", "mh_thread", thread.toString(), PURPOSE, "SENT");
    }

    // ------------------------------------------------------------------ corrections: a request, never a change
    @Transactional
    public List<Correction> correct(Principal p, CorrectionCommand c) {
        Account a = account(p, "MY_HEALTH_CORRECTION"); UUID t = p.scope().tenantId();
        Check.required(c, "command"); Check.required(c.correctionId(), "correctionId"); Check.in(c.field(), Set.of("NAME", "BIRTH_DATE", "SEX", "DOSE", "ACCESS", "OTHER"), "field"); Check.text(c.wanted(), 500, "wanted"); Check.text(c.proof(), 200, "proof");
        if (!people(p, a).contains(c.personId())) throw new FoundationExceptions.Missing();
        lock(p, "mh_send:" + p.actor());
        if (db.queryForList("select 1 from mh_correction where tenant_id=? and correction_id=?", Integer.class, t, c.correctionId()).isEmpty()) {
            db.update("insert into mh_correction(tenant_id,correction_id,account_id,person_id,field,wanted,proof) values (?,?,?,?,?,?,?)", t, c.correctionId(), a.id(), c.personId(), c.field(), c.wanted().trim(), c.proof().trim());
            db.update("insert into mh_thread(tenant_id,thread_id,account_id,about,topic) values (?,?,?,'CORRECTION',?)", t, c.correctionId(), a.id(), c.field());
            say(p, c.correctionId(), c.correctionId(), c.wanted());
            audit.record(p, "MY_HEALTH_CORRECTION", "mh_correction", c.correctionId().toString(), PURPOSE, c.field());
        }
        return corrections(p, a);
    }
    @Transactional(readOnly = true)
    public List<Correction> corrections(Principal p) { return corrections(p, account(p, "MY_HEALTH_CORRECTION")); }
    private List<Correction> corrections(Principal p, Account a) {
        return db.query("select c.correction_id,c.field,c.wanted,c.created_at,coalesce((select e.state from mh_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id),'SENT') from mh_correction c where c.tenant_id=? and c.account_id=? order by c.created_at desc limit 50",
            (rs, i) -> new Correction(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getString(5)), p.scope().tenantId(), a.id());
    }
    private void lock(Principal p, String key) { gate.requireAuthenticated(p, "MY_HEALTH_LINK"); db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, p.scope().tenantId() + key); }
}
