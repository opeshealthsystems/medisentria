package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.exchange.ExchangeTransport;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure.Figure;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-32 research and programme evaluation. Invariants: this module releases ONLY aggregate figures from the governed indicator source (there is no patient-level table, column or endpoint, and a
 * patient-level or identifiable request is refused); a request names its protocol, ethics approval, data-use agreement, recipient, approved variables, retention and expiry; it is proposed by a
 * researcher and decided once by a different data governance reviewer with step-up, and an approved request can be revoked or can expire, which stops further output; an output is
 * asked for only by the requester, checked against the approved variable list, the identifier rules (SafeHarborRules) and the small-count rule (Disclosure), approved by a reviewer who did not ask for it,
 * sent once per attempt and only "sent" until the receiver's receipt is reconciled (the ExportService pattern); a programme evaluation is a versioned record citing published indicators, and its
 * findings need approval by someone other than the author. Everything is append-only. Gap: figures are read as at generation time (the owning modules keep no period history yet), as in the export engine.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ResearchService {
    static final Set<String> PURPOSE = Set.of("research_evaluation");
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("researcher"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("data_governance_reviewer"), PURPOSE, true);
    public static final Gate.Requirement RELEASE = Gate.Requirement.of(Set.of("researcher"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("researcher", "data_governance_reviewer"), PURPOSE, false);
    private static final Pattern VARIABLE = Pattern.compile("[A-Za-z][A-Za-z0-9_]{1,59}");
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_-]{1,59}");
    private static final Pattern PERIOD = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    static final int MAX_VARIABLES = 50;

    public record ProposeCommand(UUID requestId, String title, String researchQuestion, String protocolRef, String ethicsRef, String dataUseAgreementRef, String recipientRef,
                                 List<String> variables, int retentionDays, LocalDate expiresOn) {}
    public record OutputSummary(UUID outputId, String period, String state, String createdBy) {}
    public record RequestView(UUID requestId, String title, String researchQuestion, String protocolRef, String ethicsRef, String dataUseAgreementRef, String recipientRef, List<String> variables,
                              int retentionDays, LocalDate expiresOn, String state, String contentHash, String proposedBy, Instant proposedAt, String decidedBy, String decisionRef, List<OutputSummary> outputs) {}
    public record FeedView(String source, Instant lastReceived, String freshness) {}
    public record FigureView(String variable, Long value, String status) {}
    public record OutputView(UUID outputId, UUID requestId, String period, String level, String definitionHash, String state, String createdBy, List<FigureView> figures, List<FeedView> feeds, int attempts) {}
    public record EvaluationCommand(UUID evaluationId, String evaluationKey, int version, String question, String comparisonStart, String comparisonEnd, List<UUID> indicatorIds, String findings) {}
    public record IndicatorRef(UUID indicatorId, String key, int version, String name, String state) {}
    public record EvaluationView(UUID evaluationId, String evaluationKey, int version, String question, String comparisonStart, String comparisonEnd, List<IndicatorRef> indicators, String findings,
                                 String state, boolean superseded, String contentHash, String createdBy, String decidedBy) {}
    public record StudyRow(UUID requestId, String title, String recipientRef, String state, LocalDate expiresOn, int retentionDays, long outputsReleased, long outputsPending) {}
    public record Report(Map<String, Long> requestsByState, Map<String, Long> outputsByState, Map<String, Long> evaluationsByState, List<StudyRow> approvedStudies, List<StudyRow> expiringWithin30Days,
                         long figuresSuppressed, long figuresNotConfigured, int smallCountThreshold) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    private final List<ExchangeTransport> transports;
    public ResearchService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators, List<ExchangeTransport> transports) { this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators; this.transports = transports; }

    private static final String REQ_STATE = "coalesce((select e.state from rs_request_event e where e.tenant_id=r.tenant_id and e.request_id=r.request_id order by e.seq desc limit 1),'PROPOSED')";
    private static final String OUT_STATE = "coalesce((select e.state from rs_output_event e where e.tenant_id=o.tenant_id and e.output_id=o.output_id order by e.seq desc limit 1),'DRAFT')";
    private static final String EVAL_STATE = "coalesce((select e.state from rs_evaluation_event e where e.tenant_id=v.tenant_id and e.evaluation_id=v.evaluation_id limit 1),'PROPOSED')";

    private static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    private static List<String> sorted(Collection<String> c) { return c.stream().map(String::trim).distinct().sorted().toList(); }
    private static String hash(String s) { return ExportService.sha256(s); }
    /** The definition under which figures were computed: the governed keys, the disclosure policy and the identifier rule list size, so the same hash means the same computation. */
    static String definitionHash(int threshold) { return hash(String.join(",", Indicators.KEYS) + "|threshold=" + threshold + "|groups=" + Disclosure.GROUPS + "|identifierCategories=" + SafeHarborRules.CATEGORIES.size()); }

    // ---- requests -------------------------------------------------------------------------------------------------------------------------------------------------------------

    private record Head(UUID id, String title, String question, String protocol, String ethics, String dua, String recipient, int retention, LocalDate expires, String hash, String state, String createdBy, Instant createdAt) {}
    private Head head(UUID t, UUID id) {
        var h = db.query("select r.request_id,r.title,r.research_question,r.protocol_ref,r.ethics_ref,r.data_use_agreement_ref,r.recipient_ref,r.retention_days,r.expires_on,r.content_hash," + REQ_STATE
            + " as st,r.created_by,r.created_at from rs_request r where r.tenant_id=? and r.request_id=?",
            (rs, i) -> new Head(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getInt(8), rs.getObject(9, LocalDate.class), rs.getString(10),
                rs.getString("st"), rs.getString(12), rs.getTimestamp(13).toInstant()), t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        return h.getFirst();
    }
    private static boolean expired(Head h) { return h.expires().isBefore(today()); }
    private List<String> variables(UUID t, UUID id) { return db.queryForList("select variable_key from rs_request_variable where tenant_id=? and request_id=? order by variable_key", String.class, t, id); }
    private List<OutputSummary> outputs(UUID t, UUID id) {
        return db.query("select o.output_id,o.period," + OUT_STATE + " as st,o.created_by from rs_output o where o.tenant_id=? and o.request_id=? order by o.created_at,o.output_id",
            (rs, i) -> new OutputSummary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString("st"), rs.getString(4)), t, id);
    }
    private RequestView requestView(UUID t, UUID id) {
        Head h = head(t, id);
        String[] decided = db.query("select actor,approval_ref from rs_request_event where tenant_id=? and request_id=? order by seq desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, t, id).stream().findFirst().orElse(new String[] { null, null });
        String state = h.state().equals("APPROVED") && expired(h) ? "EXPIRED" : h.state();
        return new RequestView(h.id(), h.title(), h.question(), h.protocol(), h.ethics(), h.dua(), h.recipient(), variables(t, id), h.retention(), h.expires(), state, h.hash(), h.createdBy(), h.createdAt(), decided[0], decided[1], outputs(t, id));
    }
    private static String requestHash(ProposeCommand c, List<String> vars) {
        return hash(String.join("|", c.title().trim(), c.researchQuestion().trim(), c.protocolRef(), c.ethicsRef(), c.dataUseAgreementRef(), c.recipientRef(), String.join(",", vars), String.valueOf(c.retentionDays()), String.valueOf(c.expiresOn())));
    }

    /** Proposes a research request. Replay with the same identifier and content returns the stored request; the same identifier with different content is a conflict. */
    @Transactional
    public RequestView propose(Principal p, ProposeCommand c) {
        gate.require(p, "RESEARCH_PROPOSE", PROPOSE);
        Check.required(c.requestId(), "requestId"); Check.text(c.title(), 200, "title"); Check.text(c.researchQuestion(), 1000, "researchQuestion");
        Check.match(c.protocolRef(), Check.REF, "protocolRef"); Check.match(c.ethicsRef(), Check.REF, "ethicsRef"); Check.match(c.dataUseAgreementRef(), Check.REF, "dataUseAgreementRef"); Check.match(c.recipientRef(), Check.REF, "recipientRef");
        if (c.retentionDays() < 1 || c.retentionDays() > 3650) throw new IllegalArgumentException("Invalid retentionDays");
        Check.required(c.expiresOn(), "expiresOn");
        if (c.expiresOn().isAfter(today().plusYears(5))) throw new IllegalArgumentException("Invalid expiresOn");
        if (c.variables() == null || c.variables().isEmpty() || c.variables().size() > MAX_VARIABLES) throw new IllegalArgumentException("Invalid variables");
        for (String v : c.variables()) Check.match(v == null ? null : v.trim(), VARIABLE, "variable");
        List<String> vars = sorted(c.variables());
        UUID t = p.scope().tenantId();
        String contentHash = requestHash(c, vars);
        var prior = db.query("select content_hash from rs_request where tenant_id=? and request_id=?", (rs, n) -> rs.getString(1), t, c.requestId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(contentHash)) return requestView(t, c.requestId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String ref = c.requestId().toString();
        if (!SafeHarborRules.violations(vars, List.of(c.title(), c.researchQuestion())).isEmpty()) throw gate.reject(p, "RESEARCH_PROPOSE", "rs_request", ref, "research_evaluation", "IDENTIFIER_REQUESTED");
        if (!Indicators.KEYS.containsAll(vars)) throw gate.reject(p, "RESEARCH_PROPOSE", "rs_request", ref, "research_evaluation", "UNKNOWN_VARIABLE");
        if (!c.expiresOn().isAfter(today())) throw gate.reject(p, "RESEARCH_PROPOSE", "rs_request", ref, "research_evaluation", "EXPIRY_NOT_IN_FUTURE");
        if (transports.stream().noneMatch(x -> x.supports(c.recipientRef()))) throw gate.reject(p, "RESEARCH_PROPOSE", "rs_request", ref, "research_evaluation", "UNKNOWN_DESTINATION");
        db.update("insert into rs_request(tenant_id,request_id,title,research_question,protocol_ref,ethics_ref,data_use_agreement_ref,recipient_ref,retention_days,expires_on,content_hash,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.requestId(), c.title().trim(), c.researchQuestion().trim(), c.protocolRef(), c.ethicsRef(), c.dataUseAgreementRef(), c.recipientRef(), c.retentionDays(), java.sql.Date.valueOf(c.expiresOn()), contentHash, p.actor());
        for (String v : vars) db.update("insert into rs_request_variable(tenant_id,request_id,variable_key) values (?,?,?)", t, c.requestId(), v);
        audit.record(p, "RESEARCH_PROPOSE", "rs_request", ref, "research_evaluation", "variables=" + vars.size());
        return requestView(t, c.requestId());
    }

    /** Approves or rejects a proposed request. Not by its proposer; approval needs step-up and a future expiry. */
    @Transactional
    public RequestView decide(Principal p, UUID requestId, String decision, String approvalRef) {
        gate.require(p, "RESEARCH_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        Head h = head(t, requestId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (h.state().equals(target)) return requestView(t, requestId);
        if (!h.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + h.state());
        String ref = requestId.toString();
        if (p.actor().equals(h.createdBy())) throw gate.reject(p, "RESEARCH_DECIDE", "rs_request", ref, "research_evaluation", "SELF_REVIEW_RESEARCH");
        if (target.equals("APPROVED") && expired(h)) throw gate.reject(p, "RESEARCH_DECIDE", "rs_request", ref, "research_evaluation", "ACCESS_EXPIRED");
        db.update("insert into rs_request_event(tenant_id,request_id,state,approval_ref,actor) values (?,?,?,?,?)", t, requestId, target, approvalRef, p.actor());
        audit.record(p, "RESEARCH_DECIDE", "rs_request", ref, "research_evaluation", target);
        return requestView(t, requestId);
    }

    /** Revokes an approved request: no further output can be approved or sent. Output already received is not recalled; the data-use agreement governs that. */
    @Transactional
    public RequestView revoke(Principal p, UUID requestId, String approvalRef) {
        gate.require(p, "RESEARCH_REVOKE", DECIDE);
        Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        Head h = head(t, requestId);
        if (h.state().equals("REVOKED")) return requestView(t, requestId);
        if (!h.state().equals("APPROVED")) throw gate.reject(p, "RESEARCH_REVOKE", "rs_request", requestId.toString(), "research_evaluation", "REQUEST_NOT_APPROVED");
        db.update("insert into rs_request_event(tenant_id,request_id,state,approval_ref,actor) values (?,?,'REVOKED',?,?)", t, requestId, approvalRef, p.actor());
        audit.record(p, "RESEARCH_REVOKE", "rs_request", requestId.toString(), "research_evaluation", "REVOKED");
        return requestView(t, requestId);
    }

    // ---- outputs --------------------------------------------------------------------------------------------------------------------------------------------------------------

    /** Why a request cannot currently release output, or null. */
    private static String accessProblem(Head h) {
        if (h.state().equals("REVOKED")) return "ACCESS_REVOKED";
        if (!h.state().equals("APPROVED")) return "REQUEST_NOT_APPROVED";
        if (expired(h)) return "ACCESS_EXPIRED";
        return null;
    }

    private OutputView outputView(UUID t, UUID id) {
        var h = db.query("select o.request_id,o.period,o.level,o.definition_hash,o.created_by," + OUT_STATE + " as st,(select count(*) from rs_attempt a where a.tenant_id=o.tenant_id and a.output_id=o.output_id) as n from rs_output o where o.tenant_id=? and o.output_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString("st"), rs.getInt("n") }, t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        var feeds = db.query("select source,last_received,freshness from rs_output_source where tenant_id=? and output_id=? order by source", (rs, i) -> new FeedView(rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getString(3)), t, id);
        var figs = db.query("select variable_key,figure_value,status from rs_output_figure where tenant_id=? and output_id=? order by variable_key", (rs, i) -> new FigureView(rs.getString(1), (Long) rs.getObject(2), rs.getString(3)), t, id);
        return new OutputView(id, (UUID) r[0], (String) r[1], (String) r[2], (String) r[3], (String) r[5], (String) r[4], figs, feeds, (Integer) r[6]);
    }

    /** Defence in depth at release: the stored variables are still inside the approved list and still name no identifier. Null when fine. */
    private String releaseProblem(UUID t, OutputView o) {
        List<String> approved = variables(t, o.requestId());
        List<String> asked = o.figures().stream().map(FigureView::variable).toList();
        if (!SafeHarborRules.violations(asked, List.of()).isEmpty()) return "IDENTIFIER_REQUESTED";
        if (!approved.containsAll(asked)) return "VARIABLE_NOT_APPROVED";
        // Computed before the small-count threshold was raised: it must not be approved or released as it stands.
        int threshold = Settings.smallCountThreshold(db, t);
        if (o.figures().stream().anyMatch(x -> x.value() != null && x.value() > 0 && x.value() < threshold)) return "SMALL_COUNT_THRESHOLD_RAISED";
        return null;
    }

    /**
     * Prepares a disclosure-controlled aggregate output for an approved request. level must be AGGREGATE: no patient-level or re-identifiable output exists. Only the requester asks, only for
     * approved variables, and only while the request is approved and unexpired. A missing figure is never zero; small counts are withheld.
     */
    @Transactional
    public OutputView createOutput(Principal p, UUID outputId, UUID requestId, String level, String period, List<String> variables) {
        gate.require(p, "RESEARCH_OUTPUT_CREATE", PROPOSE);
        Check.required(outputId, "outputId"); Check.required(requestId, "requestId"); Check.match(period, PERIOD, "period");
        if (variables == null || variables.isEmpty() || variables.size() > MAX_VARIABLES) throw new IllegalArgumentException("Invalid variables");
        for (String v : variables) Check.match(v == null ? null : v.trim(), VARIABLE, "variable");
        List<String> vars = sorted(variables);
        UUID t = p.scope().tenantId();
        String contentHash = hash(requestId + "|" + period + "|" + String.join(",", vars));
        var prior = db.query("select content_hash from rs_output where tenant_id=? and output_id=?", (rs, n) -> rs.getString(1), t, outputId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(contentHash)) return outputView(t, outputId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        Head h = head(t, requestId);
        String ref = outputId.toString();
        if (!"AGGREGATE".equals(level)) throw gate.reject(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", "PATIENT_LEVEL_OUTPUT_NOT_ALLOWED");
        if (!p.actor().equals(h.createdBy())) throw gate.reject(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", "OUTPUT_REQUESTER_MISMATCH");
        String access = accessProblem(h);
        if (access != null) throw gate.reject(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", access);
        if (!SafeHarborRules.violations(vars, List.of()).isEmpty()) throw gate.reject(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", "IDENTIFIER_REQUESTED");
        if (!variables(t, requestId).containsAll(vars)) throw gate.reject(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", "VARIABLE_NOT_APPROVED");
        Instant now = Instant.now();
        var wm = indicators.watermarks(p);
        List<FeedView> feeds = wm.entrySet().stream().map(e -> new FeedView(e.getKey(), e.getValue(), Disclosure.freshness(e.getValue(), now, Settings.feedStaleAfter(db, t)))).toList();
        // Disclosure is applied to the whole governed set, so a withheld figure cannot be recovered by differencing against one that is shown; only then is the request's subset kept.
        int threshold = Settings.smallCountThreshold(db, t);
        List<Figure> figs = Disclosure.apply(indicators.current(p), threshold).stream().filter(f -> vars.contains(f.key())).toList();
        db.update("insert into rs_output(tenant_id,output_id,request_id,period,level,definition_hash,content_hash,created_by) values (?,?,?,?,'AGGREGATE',?,?,?)", t, outputId, requestId, period, definitionHash(threshold), contentHash, p.actor());
        for (Figure f : figs) db.update("insert into rs_output_figure(tenant_id,output_id,variable_key,figure_value,status) values (?,?,?,?,?)", t, outputId, f.key(), f.value(), f.status());
        for (var f : feeds) db.update("insert into rs_output_source(tenant_id,output_id,source,last_received,freshness) values (?,?,?,?,?)", t, outputId, f.source(), f.lastReceived() == null ? null : Timestamp.from(f.lastReceived()), f.freshness());
        audit.record(p, "RESEARCH_OUTPUT_CREATE", "rs_output", ref, "research_evaluation", "variables=" + vars.size());
        return outputView(t, outputId);
    }

    /** Approves or rejects an output. Not by the person who asked for it; approval needs step-up and a request that is still approved. */
    @Transactional
    public OutputView decideOutput(Principal p, UUID outputId, String decision, String approvalRef) {
        gate.require(p, "RESEARCH_OUTPUT_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        OutputView o = outputView(t, outputId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (o.state().equals(target)) return o;
        if (!o.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + o.state());
        String ref = outputId.toString();
        if (p.actor().equals(o.createdBy())) throw gate.reject(p, "RESEARCH_OUTPUT_DECIDE", "rs_output", ref, "research_evaluation", "SELF_REVIEW_OUTPUT");
        if (target.equals("APPROVED")) {
            String access = accessProblem(head(t, o.requestId()));
            if (access != null) throw gate.reject(p, "RESEARCH_OUTPUT_DECIDE", "rs_output", ref, "research_evaluation", access);
            String bad = releaseProblem(t, o);
            if (bad != null) throw gate.reject(p, "RESEARCH_OUTPUT_DECIDE", "rs_output", ref, "research_evaluation", bad);
        }
        db.update("insert into rs_output_event(tenant_id,output_id,state,reference,actor) values (?,?,?,?,?)", t, outputId, target, approvalRef, p.actor());
        audit.record(p, "RESEARCH_OUTPUT_DECIDE", "rs_output", ref, "research_evaluation", target);
        return outputView(t, outputId);
    }

    /** Sends an approved output once per attempt id, to the recipient named in the request. The HTTP result only says the receiver accepted the transfer. */
    @Transactional
    public OutputView sendOutput(Principal p, UUID outputId, UUID attemptId) {
        gate.require(p, "RESEARCH_OUTPUT_SEND", RELEASE);
        Check.required(attemptId, "attemptId");
        UUID t = p.scope().tenantId();
        OutputView o = outputView(t, outputId);
        var prior = db.queryForList("select output_id from rs_attempt where tenant_id=? and attempt_id=?", UUID.class, t, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(outputId)) return o; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("SENT", "RECONCILED").contains(o.state())) return o;
        String ref = outputId.toString();
        if (!Set.of("APPROVED", "SEND_FAILED").contains(o.state())) throw gate.reject(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", "NOT_APPROVED_FOR_SENDING");
        Head h = head(t, o.requestId());
        if (!p.actor().equals(h.createdBy())) throw gate.reject(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", "OUTPUT_REQUESTER_MISMATCH");
        String access = accessProblem(h);
        if (access != null) throw gate.reject(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", access);
        String bad = releaseProblem(t, o);
        if (bad != null) throw gate.reject(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", bad);
        var transport = transports.stream().filter(tr -> tr.supports(h.recipient())).findFirst().orElseThrow(() -> gate.reject(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", "UNKNOWN_DESTINATION"));
        String payload = o.period() + ":" + o.figures().stream().map(f -> f.variable() + "=" + (f.value() == null ? f.status() : f.value())).collect(Collectors.joining("|"));
        int status = transport.send(h.recipient(), "research_evaluation", "v1", payload, hash(payload));
        db.update("insert into rs_attempt(tenant_id,attempt_id,output_id,http_status) values (?,?,?,?)", t, attemptId, outputId, status);
        db.update("insert into rs_output_event(tenant_id,output_id,state,reference,actor) values (?,?,?,?,?)", t, outputId, status >= 200 && status < 300 ? "SENT" : "SEND_FAILED", "status:" + status, p.actor());
        audit.record(p, "RESEARCH_OUTPUT_SEND", "rs_output", ref, "research_evaluation", "status=" + status);
        return outputView(t, outputId);
    }

    /** The receiver's receipt reference. Only after this is the output treated as received. */
    @Transactional
    public OutputView reconcileOutput(Principal p, UUID outputId, String receiptRef) {
        gate.require(p, "RESEARCH_OUTPUT_RECONCILE", RELEASE);
        Check.match(receiptRef, Check.REF, "receiptRef");
        UUID t = p.scope().tenantId();
        OutputView o = outputView(t, outputId);
        if (o.state().equals("RECONCILED")) return o;
        if (!o.state().equals("SENT")) throw gate.reject(p, "RESEARCH_OUTPUT_RECONCILE", "rs_output", outputId.toString(), "research_evaluation", "NOTHING_TO_RECONCILE");
        db.update("insert into rs_output_event(tenant_id,output_id,state,reference,actor) values (?,?,'RECONCILED',?,?)", t, outputId, receiptRef, p.actor());
        audit.record(p, "RESEARCH_OUTPUT_RECONCILE", "rs_output", outputId.toString(), "research_evaluation", "RECONCILED");
        return outputView(t, outputId);
    }

    // ---- programme evaluations ------------------------------------------------------------------------------------------------------------------------------------------------

    private EvaluationView evaluationView(UUID t, UUID id) {
        var h = db.query("select v.evaluation_key,v.version,v.question,v.comparison_start,v.comparison_end,v.findings,v.content_hash,v.created_by," + EVAL_STATE + " as st,"
            + "exists(select 1 from rs_evaluation w join rs_evaluation_event we on we.tenant_id=w.tenant_id and we.evaluation_id=w.evaluation_id and we.state='APPROVED' where w.tenant_id=v.tenant_id and w.evaluation_key=v.evaluation_key and w.version>v.version) as sup,"
            + "(select e.actor from rs_evaluation_event e where e.tenant_id=v.tenant_id and e.evaluation_id=v.evaluation_id limit 1) as decider from rs_evaluation v where v.tenant_id=? and v.evaluation_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString("st"), rs.getBoolean("sup"), rs.getString("decider") }, t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        var refs = db.query("select i.indicator_id,i.indicator_key,i.version,i.name,coalesce((select e.state from ni_indicator_event e where e.tenant_id=i.tenant_id and e.indicator_id=i.indicator_id order by e.seq desc limit 1),'DRAFT') as st"
            + " from rs_evaluation_indicator x join ni_indicator i on i.tenant_id=x.tenant_id and i.indicator_id=x.indicator_id where x.tenant_id=? and x.evaluation_id=? order by i.indicator_key,i.version",
            (rs, i) -> new IndicatorRef(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString("st")), t, id);
        return new EvaluationView(id, (String) r[0], (Integer) r[1], (String) r[2], (String) r[3], (String) r[4], refs, (String) r[5], (String) r[8], (Boolean) r[9], (String) r[6], (String) r[7], (String) r[10]);
    }
    private boolean publishedIndicator(UUID t, UUID indicatorId) {
        return db.queryForObject("select exists(select 1 from ni_indicator i where i.tenant_id=? and i.indicator_id=? and (select e.state from ni_indicator_event e where e.tenant_id=i.tenant_id and e.indicator_id=i.indicator_id order by e.seq desc limit 1)='PUBLISHED')", Boolean.class, t, indicatorId);
    }

    /** Proposes a version of a programme evaluation. Version n+1 needs an approved version n; every cited indicator must be a published MS-33 indicator; findings name no identifier. */
    @Transactional
    public EvaluationView proposeEvaluation(Principal p, EvaluationCommand c) {
        gate.require(p, "RESEARCH_EVALUATION_PROPOSE", PROPOSE);
        Check.required(c.evaluationId(), "evaluationId"); Check.match(c.evaluationKey(), KEY, "evaluationKey"); Check.text(c.question(), 1000, "question"); Check.text(c.findings(), 4000, "findings");
        Check.match(c.comparisonStart(), PERIOD, "comparisonStart"); Check.match(c.comparisonEnd(), PERIOD, "comparisonEnd");
        if (c.version() < 1 || c.version() > 1000) throw new IllegalArgumentException("Invalid version");
        if (c.comparisonStart().compareTo(c.comparisonEnd()) > 0) throw new IllegalArgumentException("Invalid comparison period");
        if (c.indicatorIds() == null || c.indicatorIds().isEmpty() || c.indicatorIds().size() > 20 || c.indicatorIds().stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("Invalid indicatorIds");
        List<UUID> ids = c.indicatorIds().stream().distinct().sorted().toList();
        UUID t = p.scope().tenantId();
        String contentHash = hash(String.join("|", c.evaluationKey(), String.valueOf(c.version()), c.question().trim(), c.comparisonStart(), c.comparisonEnd(), ids.toString(), c.findings().trim()));
        var prior = db.query("select content_hash from rs_evaluation where tenant_id=? and evaluation_id=?", (rs, n) -> rs.getString(1), t, c.evaluationId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(contentHash)) return evaluationView(t, c.evaluationId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String ref = c.evaluationId().toString();
        if (!SafeHarborRules.violations(List.of(), List.of(c.question(), c.findings())).isEmpty()) throw gate.reject(p, "RESEARCH_EVALUATION_PROPOSE", "rs_evaluation", ref, "research_evaluation", "IDENTIFIER_IN_FINDINGS");
        if (db.queryForObject("select exists(select 1 from rs_evaluation where tenant_id=? and evaluation_key=? and version=?)", Boolean.class, t, c.evaluationKey(), c.version())) throw gate.reject(p, "RESEARCH_EVALUATION_PROPOSE", "rs_evaluation", ref, "research_evaluation", "VERSION_EXISTS");
        if (c.version() > 1) {
            boolean ok = db.queryForObject("select exists(select 1 from rs_evaluation v join rs_evaluation_event e on e.tenant_id=v.tenant_id and e.evaluation_id=v.evaluation_id and e.state='APPROVED' where v.tenant_id=? and v.evaluation_key=? and v.version=?)", Boolean.class, t, c.evaluationKey(), c.version() - 1);
            if (!ok) throw gate.reject(p, "RESEARCH_EVALUATION_PROPOSE", "rs_evaluation", ref, "research_evaluation", "PREVIOUS_VERSION_NOT_APPROVED");
        }
        for (UUID i : ids) if (!publishedIndicator(t, i)) throw gate.reject(p, "RESEARCH_EVALUATION_PROPOSE", "rs_evaluation", ref, "research_evaluation", "INDICATOR_NOT_PUBLISHED");
        db.update("insert into rs_evaluation(tenant_id,evaluation_id,evaluation_key,version,question,comparison_start,comparison_end,findings,content_hash,created_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, c.evaluationId(), c.evaluationKey(), c.version(), c.question().trim(), c.comparisonStart(), c.comparisonEnd(), c.findings().trim(), contentHash, p.actor());
        for (UUID i : ids) db.update("insert into rs_evaluation_indicator(tenant_id,evaluation_id,indicator_id) values (?,?,?)", t, c.evaluationId(), i);
        audit.record(p, "RESEARCH_EVALUATION_PROPOSE", "rs_evaluation", ref, "research_evaluation", "version=" + c.version());
        return evaluationView(t, c.evaluationId());
    }

    /** Approves or rejects the findings of an evaluation version. Not by its author; approval needs step-up and every cited indicator still published. */
    @Transactional
    public EvaluationView decideEvaluation(Principal p, UUID evaluationId, String decision, String approvalRef) {
        gate.require(p, "RESEARCH_EVALUATION_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        EvaluationView v = evaluationView(t, evaluationId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        String ref = evaluationId.toString();
        if (p.actor().equals(v.createdBy())) throw gate.reject(p, "RESEARCH_EVALUATION_DECIDE", "rs_evaluation", ref, "research_evaluation", "SELF_REVIEW_EVALUATION");
        if (target.equals("APPROVED") && v.indicators().stream().anyMatch(i -> !publishedIndicator(t, i.indicatorId()))) throw gate.reject(p, "RESEARCH_EVALUATION_DECIDE", "rs_evaluation", ref, "research_evaluation", "INDICATOR_NOT_PUBLISHED");
        db.update("insert into rs_evaluation_event(tenant_id,evaluation_id,state,approval_ref,actor) values (?,?,?,?,?)", t, evaluationId, target, approvalRef, p.actor());
        audit.record(p, "RESEARCH_EVALUATION_DECIDE", "rs_evaluation", ref, "research_evaluation", target);
        return evaluationView(t, evaluationId);
    }

    // ---- reads ----------------------------------------------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RequestView detail(Principal p, UUID id) { gate.require(p, "RESEARCH_READ", READ); return requestView(p.scope().tenantId(), id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<RequestView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<RequestView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "RESEARCH_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "rs_request", "request_id", "created_at", "", t, new Object[0], cursor, limit, i -> requestView(t, i));
    }

    @Transactional(readOnly = true)
    public OutputView outputDetail(Principal p, UUID id) { gate.require(p, "RESEARCH_OUTPUT_READ", READ); return outputView(p.scope().tenantId(), id); }

    @Transactional(readOnly = true)
    public EvaluationView evaluationDetail(Principal p, UUID id) { gate.require(p, "RESEARCH_EVALUATION_READ", READ); return evaluationView(p.scope().tenantId(), id); }

    /** Every evaluation version, read page by page; the web reads evaluationsPage. */
    @Transactional(readOnly = true)
    public List<EvaluationView> evaluations(Principal p) { return Keyset.all((c, n) -> evaluationsPage(p, c, n)); }

    /** Newest first (key and version are shown on each row). */
    @Transactional(readOnly = true)
    public Keyset.Page<EvaluationView> evaluationsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "RESEARCH_EVALUATION_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "rs_evaluation", "evaluation_id", "created_at", "", t, new Object[0], cursor, limit, i -> evaluationView(t, i));
    }

    /** Approved studies and the data-use audit: every study, what has been released, what is waiting, what expires soon, and how many released figures were withheld or missing. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "RESEARCH_REPORT", READ);
        UUID t = p.scope().tenantId();
        Map<String, Long> reqs = new TreeMap<>(), outs = new TreeMap<>(), evals = new TreeMap<>();
        List<StudyRow> studies = new ArrayList<>(), soon = new ArrayList<>();
        LocalDate now = today();
        for (UUID id : db.queryForList("select request_id from rs_request where tenant_id=? order by created_at,request_id", UUID.class, t)) {
            RequestView r = requestView(t, id);
            reqs.merge(r.state(), 1L, Long::sum);
            long released = r.outputs().stream().filter(o -> Set.of("SENT", "RECONCILED").contains(o.state())).count();
            long pending = r.outputs().stream().filter(o -> Set.of("DRAFT", "APPROVED", "SEND_FAILED").contains(o.state())).count();
            for (OutputSummary o : r.outputs()) outs.merge(o.state(), 1L, Long::sum);
            StudyRow row = new StudyRow(r.requestId(), r.title(), r.recipientRef(), r.state(), r.expiresOn(), r.retentionDays(), released, pending);
            if (Set.of("APPROVED", "EXPIRED", "REVOKED").contains(r.state())) studies.add(row);
            if (r.state().equals("APPROVED") && !r.expiresOn().isAfter(now.plusDays(30))) soon.add(row);
        }
        for (UUID id : db.queryForList("select evaluation_id from rs_evaluation where tenant_id=?", UUID.class, t)) evals.merge(evaluationView(t, id).state(), 1L, Long::sum);
        long suppressed = db.queryForObject("select count(*) from rs_output_figure where tenant_id=? and status='SUPPRESSED'", Long.class, t);
        long missing = db.queryForObject("select count(*) from rs_output_figure where tenant_id=? and status='NOT_CONFIGURED'", Long.class, t);
        return new Report(reqs, outs, evals, studies, soon, suppressed, missing, Settings.smallCountThreshold(db, t));
    }
}
