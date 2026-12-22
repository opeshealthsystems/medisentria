package com.opeshealth.medisentria.foundation.support;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.foundation.settings.DeploymentLimits;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-22 support and incident management (SupportCase). Workflow: a tenant administrator opens an issue; a support agent classifies and routes it; the agent may request
 * time-limited support access to a named scope, which a privacy officer other than the requester approves with step-up; the agent resolves the case and any open access is
 * revoked in the same transaction. Invariants: no unrestricted impersonation (access is always to a named, non-wildcard scope, for at most eight hours, approved by somebody else,
 * and expires on its own); attached data must be declared redacted and free text is refused when it looks like it carries identifiers; security incidents cannot be classified
 * without a response plan reference. Tables are append-only with forced RLS; state is derived from the latest event. Native implementation (binding reuse decision: NATIVE).
 * Support access grants mint a scoped, self-expiring session in the identity module (revoked on revoke/resolve). Gaps: the response plan reference is not checked against a plan
 * register; the redaction check is a heuristic guard, not a de-identification service.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class SupportCaseService {
    static final Set<String> PURPOSE = Set.of("support_operations");
    public static final Gate.Requirement OPEN = Gate.Requirement.of(Set.of("tenant_admin"), PURPOSE, false);
    public static final Gate.Requirement HANDLE = Gate.Requirement.of(Set.of("support_agent"), PURPOSE, false);
    public static final Gate.Requirement APPROVE_ACCESS = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, true);
    public static final Gate.Requirement REVOKE = Gate.Requirement.of(Set.of("support_agent", "privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("support_agent", "tenant_admin", "privacy_officer"), PURPOSE, false);
    static final Set<String> CATEGORIES = Set.of("GENERAL", "ACCESS", "DATA_QUALITY", "PERFORMANCE", "INTEGRATION", "SECURITY");
    static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    static final Set<String> STATES = Set.of("OPENED", "CLASSIFIED", "RESOLVED");
    /** Response targets, in hours from opening to classification, by severity. */
    static final Map<String, Setting> SLA_SETTINGS = Map.of("CRITICAL", Setting.SUPPORT_HOURS_CRITICAL, "HIGH", Setting.SUPPORT_HOURS_HIGH, "MEDIUM", Setting.SUPPORT_HOURS_MEDIUM, "LOW", Setting.SUPPORT_HOURS_LOW);
    private static final Pattern IDENTIFIER_LIKE = Pattern.compile("(\\d{7,})|([A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})|(\\+?\\d[\\d ]{8,}\\d)");

    public record Event(String type, String category, String severity, String evidenceRef, String scopeRef, Integer minutes, String actor, Instant at) {}
    public record CaseView(UUID caseId, String ticketRef, String summary, String attachmentRef, String redactionRef, String openedCategory, String openedSeverity,
        String category, String severity, String routeRef, String responsePlanRef, String status, String accessStatus, String accessScopeRef, Instant accessExpiresAt,
        String accessRequestedBy, String accessApprovedBy, String closureRef, String openedBy, List<Event> timeline, Instant createdAt) {}
    public record CategoryCount(String category, long cases) {}
    public record Report(String definitionVersion, long cases, long open, long resolved, long responded, long withinSla, long breached, Double meanHoursToResponse,
        long securityIncidents, long accessGrants, List<CategoryCount> recurring, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final DeploymentLimits deployment;
    private final Gate gate;
    private final AuditService audit;
    private final com.opeshealth.medisentria.foundation.identity.IdentityService identity;
    public SupportCaseService(JdbcTemplate db, Gate gate, AuditService audit, com.opeshealth.medisentria.foundation.identity.IdentityService identity, DeploymentLimits deployment) { this.db = db; this.gate = gate; this.audit = audit; this.identity = identity; this.deployment = deployment; }

    /** Identity session reference minted for one support access grant: distinct per grant (the n-th grant of the case), stable for replays of that grant. */
    public static String sessionRef(UUID caseId, int grantNumber) { return "support-case:" + caseId + ":" + grantNumber; }
    static String sessionRef(CaseView v) { return sessionRef(v.caseId(), (int) v.timeline().stream().filter(e -> e.type().equals("ACCESS_GRANTED")).count()); }

    /** Whether the case's support access is currently backed by a live, scoped identity session (and the requested scope matches). */
    @Transactional(readOnly = true)
    public boolean accessActive(Principal p, UUID id, String scopeRef) {
        gate.require(p, "SUPPORT_CASE_READ", READ);
        CaseView v = view(p, id);
        return v.accessStatus().equals("GRANTED") && scopeRef != null && scopeRef.equals(v.accessScopeRef()) && identity.supportSessionActive(p, sessionRef(v), Instant.now());
    }

    /** True when free text looks like it carries an identifier (long digit runs, e-mail addresses, telephone numbers). */
    static boolean looksIdentifying(String text) { return text != null && IDENTIFIER_LIKE.matcher(text).find(); }

    /** Scope references that would amount to unrestricted impersonation. */
    static boolean unrestricted(String scopeRef) {
        String s = scopeRef.toLowerCase(Locale.ROOT);
        return s.contains("*") || s.equals("all") || s.endsWith(":all") || s.equals("tenant") || s.endsWith(":tenant") || s.contains("impersonat");
    }

    /** Case status from the timeline: the latest CLASSIFIED or RESOLVED event, else OPENED. */
    static String state(List<Event> timeline) {
        String s = "OPENED";
        for (Event e : timeline) if (e.type().equals("CLASSIFIED") || e.type().equals("RESOLVED")) s = e.type();
        return s;
    }

    /** Access status: NONE, REQUESTED, GRANTED, EXPIRED or REVOKED, from the latest access event; a grant past its expiry is EXPIRED. */
    static String access(List<Event> timeline, Instant now) {
        String s = "NONE"; Instant expires = null;
        for (Event e : timeline) switch (e.type()) {
            case "ACCESS_REQUESTED" -> { s = "REQUESTED"; expires = null; }
            case "ACCESS_GRANTED" -> { s = "GRANTED"; expires = e.at().plus(Duration.ofMinutes(e.minutes())); }
            case "ACCESS_REVOKED" -> { s = "REVOKED"; expires = null; }
            default -> {}
        }
        if (s.equals("GRANTED") && !now.isBefore(expires)) s = "EXPIRED";
        return s;
    }

    private CaseView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select ticket_ref,summary,attachment_ref,redaction_ref,category,severity,opened_by,created_at from sc_case where tenant_id=? and case_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        List<Event> tl = db.query("select event_type,category,severity,evidence_ref,scope_ref,minutes,actor,occurred_at from sc_event where tenant_id=? and case_id=? order by seq",
            (rs, n) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), (Integer) rs.getObject(6), rs.getString(7), rs.getTimestamp(8).toInstant()), t, id);
        String category = (String) o[4], severity = (String) o[5], route = null, plan = null, closure = null, scope = null, reqBy = null, apprBy = null;
        Instant expires = null;
        for (Event e : tl) switch (e.type()) {
            case "CLASSIFIED" -> { category = e.category(); severity = e.severity(); route = e.scopeRef(); plan = e.evidenceRef(); }
            case "ACCESS_REQUESTED" -> { scope = e.scopeRef(); reqBy = e.actor(); apprBy = null; expires = null; }
            case "ACCESS_GRANTED" -> { apprBy = e.actor(); expires = e.at().plus(Duration.ofMinutes(e.minutes())); }
            case "RESOLVED" -> closure = e.evidenceRef();
            default -> {}
        }
        String acc = access(tl, Instant.now());
        if (!acc.equals("GRANTED") && !acc.equals("EXPIRED")) expires = null;
        return new CaseView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], category, severity, route, plan, state(tl), acc,
            acc.equals("NONE") ? null : scope, expires, reqBy, apprBy, closure, (String) o[6], tl, (Instant) o[7]);
    }

    private void event(Principal p, UUID id, String type, String category, String severity, String evidence, String scope, Integer minutes) {
        db.update("insert into sc_event(tenant_id,case_id,event_type,category,severity,evidence_ref,scope_ref,minutes,actor) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, type, category, severity, evidence, scope, minutes, p.actor());
    }

    private static FoundationExceptions.Conflict invalid(CaseView v) { return new FoundationExceptions.Conflict("INVALID_STATE_" + v.status()); }
    private RuntimeException refuse(Principal p, String action, UUID id, String reason) { return gate.reject(p, action, "sc_case", id.toString(), "support_operations", reason); }

    /** A tenant administrator opens an issue. Attachments must cite a redaction reference; free text that looks like it carries identifiers is refused. Replays are idempotent. */
    @Transactional
    public CaseView open(Principal p, UUID caseId, String ticketRef, String category, String severity, String summary, String attachmentRef, String redactionRef) {
        gate.require(p, "SUPPORT_CASE_OPEN", OPEN);
        Check.required(caseId, "caseId"); Check.match(ticketRef, Check.REF, "ticketRef"); Check.in(category, CATEGORIES, "category"); Check.in(severity, SEVERITIES, "severity");
        String text = Check.text(summary, 2000, "summary");
        if (attachmentRef != null) Check.match(attachmentRef, Check.REF, "attachmentRef");
        if (redactionRef != null) Check.match(redactionRef, Check.REF, "redactionRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select ticket_ref,category,severity,summary,attachment_ref,redaction_ref from sc_case where tenant_id=? and case_id=?",
            (rs, n) -> Arrays.asList(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, caseId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(Arrays.asList(ticketRef, category, severity, text, attachmentRef, redactionRef))) return view(p, caseId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (attachmentRef != null && redactionRef == null) throw refuse(p, "SUPPORT_CASE_OPEN", caseId, "ATTACHMENT_NOT_REDACTED");
        if (looksIdentifying(text)) throw refuse(p, "SUPPORT_CASE_OPEN", caseId, "UNREDACTED_CONTENT");
        if (!db.queryForList("select 1 from sc_case where tenant_id=? and ticket_ref=?", Integer.class, t, ticketRef).isEmpty())
            throw refuse(p, "SUPPORT_CASE_OPEN", caseId, "TICKET_ALREADY_OPEN");
        db.update("insert into sc_case(tenant_id,case_id,ticket_ref,category,severity,summary,attachment_ref,redaction_ref,opened_by) values (?,?,?,?,?,?,?,?,?)",
            t, caseId, ticketRef, category, severity, text, attachmentRef, redactionRef, p.actor());
        audit.record(p, "SUPPORT_CASE_OPEN", "sc_case", caseId.toString(), "support_operations", "OPENED");
        return view(p, caseId);
    }

    /** A support agent classifies and routes the case. A security incident must cite the response plan it is routed to. */
    @Transactional
    public CaseView classify(Principal p, UUID id, String category, String severity, String routeRef, String responsePlanRef) {
        gate.require(p, "SUPPORT_CASE_CLASSIFY", HANDLE);
        Check.in(category, CATEGORIES, "category"); Check.in(severity, SEVERITIES, "severity"); Check.match(routeRef, Check.REF, "routeRef");
        if (responsePlanRef != null) Check.match(responsePlanRef, Check.REF, "responsePlanRef");
        CaseView v = view(p, id);
        if (v.status().equals("CLASSIFIED") && category.equals(v.category()) && severity.equals(v.severity()) && routeRef.equals(v.routeRef()) && Objects.equals(responsePlanRef, v.responsePlanRef())) return v;
        if (v.status().equals("RESOLVED")) throw invalid(v);
        if (category.equals("SECURITY") && responsePlanRef == null) throw refuse(p, "SUPPORT_CASE_CLASSIFY", id, "SECURITY_RESPONSE_PLAN_REQUIRED");
        event(p, id, "CLASSIFIED", category, severity, responsePlanRef, routeRef, null);
        audit.record(p, "SUPPORT_CASE_CLASSIFY", "sc_case", id.toString(), "support_operations", "CLASSIFIED");
        return view(p, id);
    }

    /** A support agent asks for time-limited access to one named scope. Wildcard or tenant-wide scopes and durations over eight hours are refused. */
    @Transactional
    public CaseView requestAccess(Principal p, UUID id, String scopeRef, int minutes, String justificationRef) {
        gate.require(p, "SUPPORT_ACCESS_REQUEST", HANDLE);
        Check.text(scopeRef, 200, "scopeRef"); Check.match(justificationRef, Check.REF, "justificationRef");
        if (minutes < 1) throw new IllegalArgumentException("Invalid minutes");
        CaseView v = view(p, id);
        if (v.accessStatus().equals("REQUESTED") && scopeRef.equals(v.accessScopeRef()) && p.actor().equals(v.accessRequestedBy())) return v;
        if (!v.status().equals("CLASSIFIED")) throw invalid(v);
        if (unrestricted(scopeRef)) throw refuse(p, "SUPPORT_ACCESS_REQUEST", id, "UNRESTRICTED_IMPERSONATION");
        Check.match(scopeRef, Check.REF, "scopeRef");
        if (minutes > deployment.supportAccessMinutes()) throw refuse(p, "SUPPORT_ACCESS_REQUEST", id, "ACCESS_TOO_LONG");
        if (v.accessStatus().equals("REQUESTED") || v.accessStatus().equals("GRANTED")) throw refuse(p, "SUPPORT_ACCESS_REQUEST", id, "ACCESS_ALREADY_OPEN");
        event(p, id, "ACCESS_REQUESTED", null, null, justificationRef, scopeRef, minutes);
        audit.record(p, "SUPPORT_ACCESS_REQUEST", "sc_case", id.toString(), "support_operations", "ACCESS_REQUESTED");
        return view(p, id);
    }

    /** A privacy officer other than the requester approves the requested access, with step-up. The grant expires after the requested minutes. */
    @Transactional
    public CaseView approveAccess(Principal p, UUID id, String approvalRef) {
        gate.require(p, "SUPPORT_ACCESS_APPROVE", APPROVE_ACCESS);
        Check.match(approvalRef, Check.REF, "approvalRef");
        CaseView v = view(p, id);
        if (v.accessStatus().equals("GRANTED") && p.actor().equals(v.accessApprovedBy())) return v;
        if (!v.accessStatus().equals("REQUESTED") || !v.status().equals("CLASSIFIED")) throw new FoundationExceptions.Conflict("INVALID_STATE_ACCESS_" + v.accessStatus());
        if (p.actor().equals(v.accessRequestedBy()) || p.actor().equals(v.openedBy())) throw refuse(p, "SUPPORT_ACCESS_APPROVE", id, "SELF_APPROVAL");
        Integer minutes = v.timeline().reversed().stream().filter(e -> e.type().equals("ACCESS_REQUESTED")).findFirst().orElseThrow().minutes();
        event(p, id, "ACCESS_GRANTED", null, null, approvalRef, v.accessScopeRef(), minutes);
        identity.issueSupportSession(p, v.accessRequestedBy(), sessionRef(view(p, id)), v.accessScopeRef(), Instant.now().plus(Duration.ofMinutes(minutes)));
        audit.record(p, "SUPPORT_ACCESS_APPROVE", "sc_case", id.toString(), "support_operations", "ACCESS_GRANTED");
        return view(p, id);
    }

    /** A support agent or privacy officer revokes requested or granted access. */
    @Transactional
    public CaseView revokeAccess(Principal p, UUID id, String reasonCode) {
        gate.require(p, "SUPPORT_ACCESS_REVOKE", REVOKE);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        CaseView v = view(p, id);
        if (v.accessStatus().equals("REVOKED")) return v;
        if (v.accessStatus().equals("NONE")) throw new FoundationExceptions.Conflict("INVALID_STATE_ACCESS_NONE");
        event(p, id, "ACCESS_REVOKED", null, null, reasonCode, v.accessScopeRef(), null);
        identity.revokeSupportSession(p, sessionRef(v));
        audit.record(p, "SUPPORT_ACCESS_REVOKE", "sc_case", id.toString(), "support_operations", "ACCESS_REVOKED");
        return view(p, id);
    }

    /** A support agent resolves the case with a closure reference; any requested, granted or expired access is revoked in the same transaction. */
    @Transactional
    public CaseView resolve(Principal p, UUID id, String closureRef) {
        gate.require(p, "SUPPORT_CASE_RESOLVE", HANDLE);
        Check.match(closureRef, Check.REF, "closureRef");
        CaseView v = view(p, id);
        if (v.status().equals("RESOLVED")) { if (closureRef.equals(v.closureRef())) return v; throw invalid(v); }
        if (!v.status().equals("CLASSIFIED")) throw invalid(v);
        if (!v.accessStatus().equals("NONE") && !v.accessStatus().equals("REVOKED")) {
            event(p, id, "ACCESS_REVOKED", null, null, "CASE_RESOLVED", v.accessScopeRef(), null);
            identity.revokeSupportSession(p, sessionRef(v));
            audit.record(p, "SUPPORT_ACCESS_REVOKE", "sc_case", id.toString(), "support_operations", "ACCESS_REVOKED");
        }
        event(p, id, "RESOLVED", null, null, closureRef, null, null);
        audit.record(p, "SUPPORT_CASE_RESOLVE", "sc_case", id.toString(), "support_operations", "RESOLVED");
        return view(p, id);
    }

    @Transactional
    public CaseView detail(Principal p, UUID id) { gate.require(p, "SUPPORT_CASE_READ", READ); return view(p, id); }

    /** Cases newest first, filtered by status, period of opening and a search over ticket reference and summary. */
    @Transactional
    public List<CaseView> cases(Principal p, String status, Instant from, Instant to, String search) { return Keyset.all((c, n) -> casesPage(p, status, from, to, search, c, n)); }

    @Transactional
    public Keyset.Page<CaseView> casesPage(Principal p, String status, Instant from, Instant to, String search, String cursor, Integer limit) {
        gate.require(p, "SUPPORT_CASE_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 200) throw new IllegalArgumentException("Invalid search");
        // Stored-column predicates run in SQL before the page cut; the derived status is filtered after each row is built, so the page is filled (Keyset.filled).
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return Keyset.filled(cursor, limit, (c, n) -> Keyset.ofIds(db, "sc_case", "case_id", "created_at",
                " and (?::timestamptz is null or created_at>=?::timestamptz) and (?::timestamptz is null or created_at<?::timestamptz) and (?='' or lower(ticket_ref) like ? or lower(summary) like ?)",
                p.scope().tenantId(), new Object[] { ts(from), ts(from), ts(to), ts(to), q, like, like }, c, n, i -> view(p, i)),
            v -> status == null || status.isBlank() || v.status().equals(status));
    }

    private static java.sql.Timestamp ts(Instant i) { return i == null ? null : java.sql.Timestamp.from(i); }

    /** Response SLA and recurring incidents. Response is the first classification. Cases still unanswered past their target count as breached. Mean is null, never zero, when none responded. */
    @Transactional
    public Report report(Principal p, Instant from, Instant to) {
        gate.require(p, "SUPPORT_CASE_REPORT", READ);
        Instant now = Instant.now();
        var all = db.queryForList("select case_id from sc_case where tenant_id=?", UUID.class, p.scope().tenantId()).stream().map(i -> view(p, i))
            .filter(v -> from == null || !v.createdAt().isBefore(from)).filter(v -> to == null || v.createdAt().isBefore(to)).toList();
        long responded = 0, within = 0, breached = 0; List<Double> hours = new ArrayList<>();
        for (CaseView v : all) {
            // The target in force when the case was opened, so a later change never rewrites whether it was met.
            Duration target = Duration.ofHours(Settings.valueAt(db, p.scope().tenantId(), SLA_SETTINGS.get(v.openedSeverity()), v.createdAt()));
            var first = v.timeline().stream().filter(e -> e.type().equals("CLASSIFIED")).findFirst();
            if (first.isPresent()) {
                responded++;
                Duration took = Duration.between(v.createdAt(), first.get().at());
                hours.add(took.toMillis() / 3600000.0);
                if (took.compareTo(target) <= 0) within++; else breached++;
            } else if (Duration.between(v.createdAt(), now).compareTo(target) > 0) breached++;
        }
        Double mean = hours.isEmpty() ? null : Math.round(hours.stream().mapToDouble(Double::doubleValue).average().getAsDouble() * 100) / 100.0;
        Map<String, Long> byCat = new TreeMap<>();
        for (CaseView v : all) byCat.merge(v.category(), 1L, Long::sum);
        List<CategoryCount> recurring = byCat.entrySet().stream().filter(e -> e.getValue() >= 2).map(e -> new CategoryCount(e.getKey(), e.getValue())).toList();
        long grants = all.stream().flatMap(v -> v.timeline().stream()).filter(e -> e.type().equals("ACCESS_GRANTED")).count();
        Instant watermark = all.stream().flatMap(v -> java.util.stream.Stream.concat(java.util.stream.Stream.of(v.createdAt()), v.timeline().stream().map(Event::at))).max(Comparator.naturalOrder()).orElse(null);
        return new Report("support-sla-v1", all.size(), all.stream().filter(v -> !v.status().equals("RESOLVED")).count(), all.stream().filter(v -> v.status().equals("RESOLVED")).count(),
            responded, within, breached, mean, all.stream().filter(v -> "SECURITY".equals(v.category())).count(), grants, recurring, watermark);
    }
}
