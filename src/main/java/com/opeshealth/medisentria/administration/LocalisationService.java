package com.opeshealth.medisentria.administration;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-24 bilingual Cameroon configuration: the NationalPolicyRelease. A localisation steward drafts a release of English and French labels and national calendar days;
 * submission validates that every label exists in both languages and that the jurisdiction settings are the only supported ones (CM, Africa/Douala, XAF with no minor unit);
 * a government reviewer who did not draft it approves or returns it (step-up) and then activates it, which supersedes the previous active release of the same policy.
 * Invariants: Africa/Douala display with UTC storage; XAF integer posting; no switch to an unsupported international jurisdiction; append-only evidence; missing is never zero.
 * Gaps: official geography and reporting mappings are not validated against CORE-03/MS-34 here (only recorded by reference); the active release is not yet consumed by the
 * web i18n bundle, which remains compiled into the client.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class LocalisationService {
    static final Set<String> PURPOSE = Set.of("localisation");
    public static final Gate.Requirement DRAFT = Gate.Requirement.of(Set.of("localisation_steward"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("localisation_steward", "government_reviewer"), PURPOSE, false);

    public record Label(String key, String locale, String text, String actor) {}
    public record CalendarDay(LocalDate day, String nameEn, String nameFr) {}
    public record Event(String state, String reasonCode, String approvalRef, String actor, Instant at, String atDouala) {}
    public record ReleaseView(UUID releaseId, String policyRef, String version, String jurisdiction, String locales, String timezone, String currency, int currencyMinorUnits, String calendarRef,
        String status, boolean current, String draftedBy, String approvalRef, List<Label> labels, List<CalendarDay> calendar, List<String> missingTranslations, List<Event> events, Instant createdAt, String createdAtDouala) {}
    public record Row(String policyRef, String version, String status, boolean current, int labels, int missingTranslations) {}
    /** Drift: approved releases not yet active, and policies whose newest release is not the active one. Counts are zero only when measured. */
    public record Report(long releases, long active, long awaitingReview, long approvedNotActive, long missingTranslations, long policiesWithoutActive, long policiesDrifted, List<Row> rows) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public LocalisationService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private ReleaseView view(UUID t, UUID id) {
        var r = db.query("select policy_ref,version,jurisdiction,timezone,currency,currency_minor_units,calendar_ref,drafted_by,created_at from loc_release where tenant_id=? and release_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var labels = db.query("select label_key,locale,label_text,actor from loc_label where tenant_id=? and release_id=? order by label_key,locale", (rs, n) -> new Label(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), t, id);
        var days = db.query("select day,name_en,name_fr from loc_calendar_day where tenant_id=? and release_id=? order by day", (rs, n) -> new CalendarDay(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3)), t, id);
        var events = db.query("select state,reason_code,approval_ref,actor,occurred_at from loc_release_event where tenant_id=? and release_id=? order by seq",
            (rs, n) -> { Instant at = rs.getTimestamp(5).toInstant(); return new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), at, LocalisationRules.displayDouala(at)); }, t, id);
        Map<String, Set<String>> byKey = new HashMap<>();
        for (Label l : labels) byKey.computeIfAbsent(l.key(), k -> new HashSet<>()).add(l.locale());
        String status = LocalisationRules.status(events.isEmpty() ? null : events.getLast().state());
        String approval = events.stream().filter(e -> "APPROVED".equals(e.state())).map(Event::approvalRef).reduce((a, b) -> b).orElse(null);
        boolean current = "ACTIVE".equals(status) && id.equals(currentFor(t, (String) o[0]));
        Instant created = (Instant) o[8];
        return new ReleaseView(id, (String) o[0], (String) o[1], (String) o[2], String.join(",", LocalisationRules.locales()), (String) o[3], (String) o[4], (Integer) o[5], (String) o[6],
            status, current, (String) o[7], approval, labels, days, LocalisationRules.missingTranslations(byKey), events, created, LocalisationRules.displayDouala(created));
    }

    /** The release of a policy most recently activated, or null. */
    private UUID currentFor(UUID t, String policyRef) {
        var r = db.queryForList("select e.release_id from loc_release_event e join loc_release r on r.tenant_id=e.tenant_id and r.release_id=e.release_id where e.tenant_id=? and r.policy_ref=? and e.state='ACTIVE' order by e.seq desc limit 1", UUID.class, t, policyRef);
        return r.isEmpty() ? null : r.getFirst();
    }

    /** Drafts a release. Jurisdiction, timezone and currency may be omitted (national defaults) but never set to anything else. */
    @Transactional
    public ReleaseView draft(Principal p, UUID releaseId, String policyRef, String version, String calendarRef, String jurisdiction, String timezone, String currency) {
        gate.require(p, "LOC_RELEASE_DRAFT", DRAFT);
        Check.required(releaseId, "releaseId"); Check.match(policyRef, Check.REF, "policyRef"); Check.match(version, Check.CODE, "version"); Check.match(calendarRef, Check.REF, "calendarRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select policy_ref,version,calendar_ref from loc_release where tenant_id=? and release_id=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, releaseId);
        if (!prior.isEmpty()) {
            String[] o = prior.getFirst();
            if (o[0].equals(policyRef) && o[1].equals(version) && o[2].equals(calendarRef) && LocalisationRules.jurisdictionViolation(jurisdiction, timezone, currency) == null) return view(t, releaseId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String bad = LocalisationRules.jurisdictionViolation(jurisdiction, timezone, currency);
        if (bad != null) throw gate.reject(p, "LOC_RELEASE_DRAFT", "loc_release", releaseId.toString(), "localisation", bad);
        if (!db.queryForList("select 1 from loc_release where tenant_id=? and policy_ref=? and version=?", Integer.class, t, policyRef, version).isEmpty()) throw new FoundationExceptions.Conflict("RELEASE_VERSION_EXISTS");
        db.update("insert into loc_release(tenant_id,release_id,policy_ref,version,jurisdiction,timezone,currency,currency_minor_units,calendar_ref,drafted_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, releaseId, policyRef, version, LocalisationRules.jurisdiction(), LocalisationRules.timezone(), LocalisationRules.currency(), LocalisationRules.currencyMinorUnits(), calendarRef, p.actor());
        audit.record(p, "LOC_RELEASE_DRAFT", "loc_release", releaseId.toString(), "localisation", "DRAFTED");
        return view(t, releaseId);
    }

    private ReleaseView editableOrReject(Principal p, String action, UUID id) {
        ReleaseView v = view(p.scope().tenantId(), id);
        if (!LocalisationRules.editable(v.status())) throw gate.reject(p, action, "loc_release", id.toString(), "localisation", "RELEASE_NOT_EDITABLE");
        return v;
    }

    /** Adds one label text in one language. Replay of the same text returns the release; a different text for the same key and language needs a new version. */
    @Transactional
    public ReleaseView addLabel(Principal p, UUID id, String key, String locale, String text) {
        gate.require(p, "LOC_LABEL_ADD", DRAFT);
        Check.match(key, Check.CODE, "key"); Check.in(locale, Set.copyOf(LocalisationRules.locales()), "locale"); String clean = Check.text(text, 500, "text");
        UUID t = p.scope().tenantId();
        var prior = db.queryForList("select label_text from loc_label where tenant_id=? and release_id=? and label_key=? and locale=?", String.class, t, id, key, locale);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(clean)) return view(t, id); throw new FoundationExceptions.Conflict("LABEL_EXISTS"); }
        editableOrReject(p, "LOC_LABEL_ADD", id);
        db.update("insert into loc_label(tenant_id,release_id,label_key,locale,label_text,actor) values (?,?,?,?,?,?)", t, id, key, locale, clean, p.actor());
        audit.record(p, "LOC_LABEL_ADD", "loc_release", id.toString(), "localisation", "LABEL_ADDED");
        return view(t, id);
    }

    /** Adds a national calendar day with its English and French names. */
    @Transactional
    public ReleaseView addCalendarDay(Principal p, UUID id, LocalDate day, String nameEn, String nameFr) {
        gate.require(p, "LOC_CALENDAR_ADD", DRAFT);
        Check.required(day, "day"); String en = Check.text(nameEn, 200, "nameEn"), fr = Check.text(nameFr, 200, "nameFr");
        UUID t = p.scope().tenantId();
        var prior = db.query("select name_en,name_fr from loc_calendar_day where tenant_id=? and release_id=? and day=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2) }, t, id, day);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(en) && prior.getFirst()[1].equals(fr)) return view(t, id); throw new FoundationExceptions.Conflict("CALENDAR_DAY_EXISTS"); }
        editableOrReject(p, "LOC_CALENDAR_ADD", id);
        db.update("insert into loc_calendar_day(tenant_id,release_id,day,name_en,name_fr,actor) values (?,?,?,?,?,?)", t, id, day, en, fr, p.actor());
        audit.record(p, "LOC_CALENDAR_ADD", "loc_release", id.toString(), "localisation", "CALENDAR_DAY_ADDED");
        return view(t, id);
    }

    /** Submits for review after validation: at least one label, every label in English and French. */
    @Transactional
    public ReleaseView submit(Principal p, UUID id) {
        gate.require(p, "LOC_RELEASE_SUBMIT", DRAFT);
        UUID t = p.scope().tenantId();
        ReleaseView v = view(t, id);
        if ("SUBMITTED".equals(v.status())) return v;
        if (!LocalisationRules.editable(v.status())) throw gate.reject(p, "LOC_RELEASE_SUBMIT", "loc_release", id.toString(), "localisation", "RELEASE_NOT_EDITABLE");
        if (v.labels().isEmpty()) throw gate.reject(p, "LOC_RELEASE_SUBMIT", "loc_release", id.toString(), "localisation", "NO_LABELS");
        if (!v.missingTranslations().isEmpty()) throw gate.reject(p, "LOC_RELEASE_SUBMIT", "loc_release", id.toString(), "localisation", "MISSING_TRANSLATIONS");
        db.update("insert into loc_release_event(tenant_id,release_id,state,actor) values (?,?,'SUBMITTED',?)", t, id, p.actor());
        audit.record(p, "LOC_RELEASE_SUBMIT", "loc_release", id.toString(), "localisation", "SUBMITTED");
        return view(t, id);
    }

    /** APPROVE (with an approval reference) or RETURN (with a reason). Step-up; the drafter never decides their own release. */
    @Transactional
    public ReleaseView decide(Principal p, UUID id, String decision, String approvalRef, String reasonCode) {
        gate.require(p, "LOC_RELEASE_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "RETURN"), "decision");
        if (decision.equals("APPROVE")) Check.match(approvalRef, Check.REF, "approvalRef"); else Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        ReleaseView v = view(t, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "RETURNED";
        if (v.status().equals(target) && !v.events().isEmpty()) {
            Event last = v.events().getLast();
            if (last.actor().equals(p.actor()) && Objects.equals(last.approvalRef(), decision.equals("APPROVE") ? approvalRef : null) && Objects.equals(last.reasonCode(), decision.equals("APPROVE") ? null : reasonCode)) return v;
        }
        if (!"SUBMITTED".equals(v.status())) throw gate.reject(p, "LOC_RELEASE_DECIDE", "loc_release", id.toString(), "localisation", "RELEASE_NOT_SUBMITTED");
        if (v.draftedBy().equals(p.actor())) throw gate.reject(p, "LOC_RELEASE_DECIDE", "loc_release", id.toString(), "localisation", "SELF_APPROVAL");
        db.update("insert into loc_release_event(tenant_id,release_id,state,reason_code,approval_ref,actor) values (?,?,?,?,?,?)", t, id, target,
            decision.equals("APPROVE") ? null : reasonCode, decision.equals("APPROVE") ? approvalRef : null, p.actor());
        audit.record(p, "LOC_RELEASE_DECIDE", "loc_release", id.toString(), "localisation", target);
        return view(t, id);
    }

    /** Activates an approved release; it becomes the current release of its policy. Step-up; the drafter never activates. */
    @Transactional
    public ReleaseView activate(Principal p, UUID id) {
        gate.require(p, "LOC_RELEASE_ACTIVATE", DECIDE);
        UUID t = p.scope().tenantId();
        ReleaseView v = view(t, id);
        if ("ACTIVE".equals(v.status())) return v;
        if (!"APPROVED".equals(v.status())) throw gate.reject(p, "LOC_RELEASE_ACTIVATE", "loc_release", id.toString(), "localisation", "RELEASE_NOT_APPROVED");
        if (v.draftedBy().equals(p.actor())) throw gate.reject(p, "LOC_RELEASE_ACTIVATE", "loc_release", id.toString(), "localisation", "SELF_APPROVAL");
        db.update("insert into loc_release_event(tenant_id,release_id,state,approval_ref,actor) values (?,?,'ACTIVE',?,?)", t, id, v.approvalRef(), p.actor());
        audit.record(p, "LOC_RELEASE_ACTIVATE", "loc_release", id.toString(), "localisation", "ACTIVATED");
        return view(t, id);
    }

    @Transactional(readOnly = true)
    public List<ReleaseView> list(Principal p, String status, String search) { return Keyset.all((c, n) -> listPage(p, status, search, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReleaseView> listPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "LOC_RELEASE_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, Set.of("DRAFT", "SUBMITTED", "APPROVED", "RETURNED", "ACTIVE"), "status");
        UUID t = p.scope().tenantId();
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String st = status == null || status.isBlank() ? null : status;
        return Keyset.ofIds(db, "loc_release", "release_id", "created_at", " and (?::text is null or coalesce((select e.state from loc_release_event e where e.tenant_id=loc_release.tenant_id and e.release_id=loc_release.release_id order by e.seq desc limit 1),'DRAFT')=?) and (?='' or strpos(lower(policy_ref),?)>0 or strpos(lower(version),?)>0)", t, new Object[] { st, st, q, q, q }, cursor, limit, i -> view(t, i));
    }

    @Transactional(readOnly = true)
    public ReleaseView detail(Principal p, UUID id) {
        gate.require(p, "LOC_RELEASE_READ", READ);
        return view(p.scope().tenantId(), id);
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "LOC_REPORT_READ", READ);
        UUID t = p.scope().tenantId();
        // Two passes over the register, never one request per release: the texts of each release by language, then the releases with their latest state.
        Map<UUID, Map<String, Set<String>>> texts = new HashMap<>(); Map<UUID, Integer> held = new HashMap<>();
        db.query("select release_id,label_key,array_agg(distinct locale),count(*) from loc_label where tenant_id=? group by release_id,label_key", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            UUID id = rs.getObject(1, UUID.class);
            texts.computeIfAbsent(id, k -> new HashMap<>()).put(rs.getString(2), Set.of((String[]) rs.getArray(3).getArray())); held.merge(id, rs.getInt(4), Integer::sum);
        }, t);
        Map<String, UUID> inForce = new HashMap<>();
        db.query("select distinct on (r.policy_ref) r.policy_ref,e.release_id from loc_release_event e join loc_release r on r.tenant_id=e.tenant_id and r.release_id=e.release_id where e.tenant_id=? and e.state='ACTIVE' order by r.policy_ref,e.seq desc",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> inForce.put(rs.getString(1), rs.getObject(2, UUID.class)), t);
        List<Row> all = db.query("select r.release_id,r.policy_ref,r.version,(select e.state from loc_release_event e where e.tenant_id=r.tenant_id and e.release_id=r.release_id order by e.seq desc limit 1) from loc_release r where r.tenant_id=? order by r.created_at", (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class); String status = LocalisationRules.status(rs.getString(4));
            return new Row(rs.getString(2), rs.getString(3), status, "ACTIVE".equals(status) && id.equals(inForce.get(rs.getString(2))), held.getOrDefault(id, 0), LocalisationRules.missingTranslations(texts.getOrDefault(id, Map.of())).size());
        }, t);
        Map<String, List<Row>> byPolicy = new TreeMap<>();
        for (var v : all) byPolicy.computeIfAbsent(v.policyRef(), k -> new ArrayList<>()).add(v);
        long withoutActive = byPolicy.values().stream().filter(l -> l.stream().noneMatch(Row::current)).count();
        long drifted = byPolicy.values().stream().filter(l -> l.stream().anyMatch(Row::current) && !l.getLast().current()).count();
        return new Report(all.size(), all.stream().filter(Row::current).count(), all.stream().filter(v -> "SUBMITTED".equals(v.status())).count(),
            all.stream().filter(v -> "APPROVED".equals(v.status())).count(), all.stream().mapToLong(Row::missingTranslations).sum(), withoutActive, drifted, all);
    }
}
