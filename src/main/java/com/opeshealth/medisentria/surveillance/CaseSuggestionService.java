package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-03 suggested case signals. A governed link (proposed by one person, approved by another) says which laboratory code and result suggests which condition. Verifying a result that such a link
 * covers queues one suggestion for it; a surveillance officer accepts it, which reports an ordinary candidate case, or dismisses it with a reason. Nothing is ever reported or classified by itself.
 * Only results verified after a link is approved are suggested. The queue is limited to the facilities the officer may see, by the facility the result was received at.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CaseSuggestionService {
    private static final String PURPOSE = "disease_surveillance";
    private static final Pattern URI = Pattern.compile("(https?://|urn:)[A-Za-z0-9_.:/#?=&%-]{1,190}");
    static final Set<String> STATES = Set.of("OPEN", "LAPSED", "ACCEPTED", "DISMISSED");

    public record LinkCommand(UUID linkId, String systemUri, String testCode, String interpretation, String codeSystem, String codeVersion, String conditionCode, String basisRef) {}
    public record LinkView(UUID linkId, String systemUri, String testCode, String interpretation, String codeSystem, String codeVersion, String conditionCode, String basisRef, int version, String proposedBy, String state, boolean effective) {}
    /** state: OPEN, ACCEPTED, DISMISSED, or LAPSED when the result was amended or withdrawn before anyone decided. */
    public record SuggestionView(UUID suggestionId, UUID resultId, int resultVersion, String specimenRef, String testCode, String interpretation, String codeSystem, String codeVersion, String conditionCode,
                                 int linkVersion, String state, UUID signalId, String reasonCode, String decidedBy, Instant receivedAt, Instant createdAt) {}
    public record AcceptCommand(UUID signalId, String patientLink, Instant eventTime, LocalDate onsetDate) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService surveillance;
    public CaseSuggestionService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService surveillance) { this.db = db; this.gate = gate; this.audit = audit; this.surveillance = surveillance; }

    // ---------- governed links ----------
    private static String has(String alias, String state) { return "exists(select 1 from lab_condition_link_event e where e.tenant_id=" + alias + ".tenant_id and e.link_id=" + alias + ".link_id and e.state='" + state + "')"; }
    /** In force: approved, not ended, and no newer version of the same link approved. An ended newer version does not bring an older one back. */
    static final String IN_FORCE = "(" + has("k", "APPROVED") + " and not " + has("k", "ENDED") + " and not exists(select 1 from lab_condition_link k2 where k2.tenant_id=k.tenant_id and k2.system_uri=k.system_uri and k2.test_code=k.test_code"
        + " and k2.interpretation=k.interpretation and k2.link_version>k.link_version and " + has("k2", "APPROVED") + "))";
    private static final String LINK_SELECT = "select k.*,(case when " + has("k", "ENDED") + " then 'ENDED' when " + has("k", "APPROVED") + " then 'APPROVED' when " + has("k", "REJECTED") + " then 'REJECTED' else 'PROPOSED' end) as state," + IN_FORCE + " as effective from lab_condition_link k ";
    private static final RowMapper<LinkView> LINK_MAP = (rs, i) -> new LinkView(rs.getObject("link_id", UUID.class), rs.getString("system_uri"), rs.getString("test_code"), rs.getString("interpretation"), rs.getString("code_system"),
        rs.getString("code_version"), rs.getString("condition_code"), rs.getString("basis_ref"), rs.getInt("link_version"), rs.getString("proposed_by"), rs.getString("state"), rs.getBoolean("effective"));

    private LinkView linkOf(Principal p, UUID id) {
        return db.query(LINK_SELECT + "where k.tenant_id=? and k.link_id=?", LINK_MAP, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
    }
    private boolean rule(UUID tenant, String system, String version, String code) {
        return !db.queryForList("select 1 from case_policy c where c.tenant_id=? and c.code_system=? and c.code_version=? and c.disease_code=? and exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED')"
            + " and not exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='REJECTED') limit 1", Integer.class, tenant, system, version, code).isEmpty();
    }

    @Transactional
    public LinkView proposeLink(Principal p, LinkCommand c) {
        gate.require(p, "LAB_CONDITION_LINK_PROPOSE", SurveillanceService.POLICY_PROPOSE);
        Check.required(c, "command"); Check.required(c.linkId(), "linkId");
        Check.match(c.systemUri(), URI, "systemUri"); Check.match(c.testCode(), Check.CODE, "testCode"); Check.in(c.interpretation(), Set.of("POSITIVE", "INDETERMINATE"), "interpretation");
        Check.text(c.codeSystem(), 160, "codeSystem"); Check.text(c.codeVersion(), 80, "codeVersion"); Check.text(c.conditionCode(), 80, "conditionCode"); Check.match(c.basisRef(), Check.REF, "basisRef");
        UUID t = p.scope().tenantId();
        var prior = db.query(LINK_SELECT + "where k.tenant_id=? and k.link_id=?", LINK_MAP, t, c.linkId());
        if (!prior.isEmpty()) {
            LinkView o = prior.getFirst();
            if (new LinkCommand(o.linkId(), o.systemUri(), o.testCode(), o.interpretation(), o.codeSystem(), o.codeVersion(), o.conditionCode(), o.basisRef()).equals(c)) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!rule(t, c.codeSystem(), c.codeVersion(), c.conditionCode())) throw gate.reject(p, "LAB_CONDITION_LINK_PROPOSE", "lab_condition_link", c.linkId().toString(), PURPOSE, "NO_APPROVED_POLICY");
        var active = db.queryForList("select release_id from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1", UUID.class, t, c.systemUri());
        if (!active.isEmpty() && db.queryForList("select 1 from terminology_code where tenant_id=? and release_id=? and code=? limit 1", Integer.class, t, active.getFirst(), c.testCode()).isEmpty())
            throw gate.reject(p, "LAB_CONDITION_LINK_PROPOSE", "lab_condition_link", c.linkId().toString(), PURPOSE, "CODE_NOT_IN_PUBLISHED_RELEASE");
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "lab_condition_link|" + t + "|" + c.systemUri() + "|" + c.testCode() + "|" + c.interpretation());
        int next = db.queryForObject("select coalesce(max(link_version),0)+1 from lab_condition_link where tenant_id=? and system_uri=? and test_code=? and interpretation=?", Integer.class, t, c.systemUri(), c.testCode(), c.interpretation());
        db.update("insert into lab_condition_link(tenant_id,link_id,system_uri,test_code,interpretation,code_system,code_version,condition_code,basis_ref,link_version,proposed_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, c.linkId(), c.systemUri(), c.testCode(), c.interpretation(), c.codeSystem(), c.codeVersion(), c.conditionCode(), c.basisRef(), next, p.actor());
        audit.record(p, "LAB_CONDITION_LINK_PROPOSE", "lab_condition_link", c.linkId().toString(), PURPOSE, "PROPOSED");
        return linkOf(p, c.linkId());
    }

    /** APPROVE or REJECT a proposal, or END a link in force. Never by the person who proposed it. */
    @Transactional
    public LinkView decideLink(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "LAB_CONDITION_LINK_DECIDE", SurveillanceService.POLICY_DECIDE);
        Check.required(id, "linkId"); Check.in(decision, Set.of("APPROVE", "REJECT", "END"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        LinkView v = linkOf(p, id);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "ENDED"; };
        if (v.state().equals(target)) return v;
        if (!v.state().equals(decision.equals("END") ? "APPROVED" : "PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "LAB_CONDITION_LINK_DECIDE", "lab_condition_link", id.toString(), PURPOSE, "SELF_APPROVAL");
        if (target.equals("APPROVED") && !db.queryForList("select 1 from lab_condition_link k where k.tenant_id=? and k.system_uri=? and k.test_code=? and k.interpretation=? and k.link_version>? and " + has("k", "APPROVED") + " limit 1", Integer.class,
                p.scope().tenantId(), v.systemUri(), v.testCode(), v.interpretation(), v.version()).isEmpty())
            throw gate.reject(p, "LAB_CONDITION_LINK_DECIDE", "lab_condition_link", id.toString(), PURPOSE, "SUPERSEDED_VERSION");
        db.update("insert into lab_condition_link_event(tenant_id,link_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "LAB_CONDITION_LINK_DECIDE", "lab_condition_link", id.toString(), PURPOSE, target);
        return linkOf(p, id);
    }

    @Transactional(readOnly = true)
    public Keyset.Page<LinkView> linksPage(Principal p, String cursor, Integer limit) {
        gate.requireScoped(p, "LAB_CONDITION_LINK_LIST", SurveillanceService.READ); // holds no facility or person data
        int size = Keyset.size(limit);
        String pending = "(" + IN_FORCE + " or not exists(select 1 from lab_condition_link_event e where e.tenant_id=k.tenant_id and e.link_id=k.link_id))";
        return Keyset.register(cursor,
            () -> db.query(LINK_SELECT + "where k.tenant_id=? and " + pending + " order by effective, k.test_code, k.created_at desc", LINK_MAP, p.scope().tenantId()),
            () -> Keyset.page(db.query(LINK_SELECT + "where k.tenant_id=? and not " + pending + " and " + Keyset.seek("k.created_at", "k.link_id") + Keyset.order("k.created_at", "k.link_id") + "limit ?",
                Keyset.keyed(LINK_MAP, "created_at", "link_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId())), size));
    }

    // ---------- suggestions ----------
    /**
     * Called in the transaction that verifies a result. Queues one suggestion when a link in force covers the result, unless the same specimen and test already led to a case for that condition:
     * then the case itself shows that its result was amended.
     */
    void onVerified(Principal p, UUID resultId) {
        UUID t = p.scope().tenantId();
        var link = db.queryForList("select k.link_id from lab_condition_link k join lab_result r on r.tenant_id=k.tenant_id and r.system_uri=k.system_uri and r.test_code=k.test_code and r.interpretation=k.interpretation"
            + " where k.tenant_id=? and r.result_id=? and " + IN_FORCE + " and " + LaboratoryService.EFFECTIVE, UUID.class, t, resultId);
        if (link.isEmpty() || liveCase(t, resultId, link.getFirst())) return;
        UUID id = UUID.randomUUID();
        int made = db.update("insert into case_suggestion(tenant_id,suggestion_id,result_id,link_id,facility_id) select tenant_id,?,result_id,?,facility_id from lab_result where tenant_id=? and result_id=? on conflict (tenant_id,result_id) do nothing",
            id, link.getFirst(), t, resultId);
        if (made == 1) audit.record(p, "CASE_SUGGESTION_CREATE", "case_suggestion", id.toString(), PURPOSE, "OPEN");
    }

    /** Whether a case that is not withdrawn already cites this specimen, or any version of this result, for the linked condition. */
    private boolean liveCase(UUID tenant, UUID resultId, UUID linkId) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from lab_result r join lab_result v on v.tenant_id=r.tenant_id and v.specimen_ref=r.specimen_ref and v.test_code=r.test_code"
            + " join lab_condition_link k on k.tenant_id=r.tenant_id and k.link_id=? join case_signal s on s.tenant_id=r.tenant_id and s.evidence_ref in (v.result_id::text,v.specimen_ref)"
            + " and s.code_system=k.code_system and s.code_version=k.code_version and s.condition_code=k.condition_code"
            + " where r.tenant_id=? and r.result_id=? and not exists(select 1 from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.state='RETRACTED'))", Boolean.class, linkId, tenant, resultId));
    }

    private static final String SUGGESTION_SELECT = "select g.suggestion_id,g.created_at,g.link_id,g.facility_id,r.result_id,r.source_version,r.specimen_ref,r.test_code,r.interpretation,r.received_at,k.code_system,k.code_version,k.condition_code,k.link_version,"
        + "coalesce(e.state,case when " + LaboratoryService.EFFECTIVE + " then 'OPEN' else 'LAPSED' end) as state,e.signal_id,e.reason_code,e.actor"
        + " from case_suggestion g join lab_result r on r.tenant_id=g.tenant_id and r.result_id=g.result_id join lab_condition_link k on k.tenant_id=g.tenant_id and k.link_id=g.link_id"
        + " left join case_suggestion_event e on e.tenant_id=g.tenant_id and e.suggestion_id=g.suggestion_id where g.tenant_id=? and (?::uuid[] is null or g.facility_id = any(?::uuid[])) ";
    private static final RowMapper<SuggestionView> SUGGESTION_MAP = (rs, i) -> new SuggestionView(rs.getObject("suggestion_id", UUID.class), rs.getObject("result_id", UUID.class), rs.getInt("source_version"), rs.getString("specimen_ref"),
        rs.getString("test_code"), rs.getString("interpretation"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("condition_code"), rs.getInt("link_version"), rs.getString("state"), rs.getObject("signal_id", UUID.class),
        rs.getString("reason_code"), rs.getString("actor"), rs.getTimestamp("received_at").toInstant(), rs.getTimestamp("created_at").toInstant());

    private static UUID[] arr(Set<UUID> f) { return f == null ? null : f.toArray(UUID[]::new); }
    private SuggestionView suggestion(Principal p, UUID id, UUID[] fac) {
        var rows = db.query(SUGGESTION_SELECT + "and g.suggestion_id=?", SUGGESTION_MAP, p.scope().tenantId(), fac, fac, id);
        if (!rows.isEmpty()) return rows.getFirst();
        if (fac != null && !db.queryForList("select 1 from case_suggestion where tenant_id=? and suggestion_id=?", Integer.class, p.scope().tenantId(), id).isEmpty())
            throw gate.outOfScope(p, "CASE_SUGGESTION_ACCESS", "case_suggestion", id.toString(), PURPOSE);
        throw new FoundationExceptions.Missing();
    }

    @Transactional(readOnly = true)
    public Keyset.Page<SuggestionView> suggestionsPage(Principal p, String state, String cursor, Integer limit) {
        UUID[] fac = arr(gate.requireScoped(p, "CASE_SUGGESTION_LIST", SurveillanceService.READ));
        String wanted = state == null || state.isBlank() ? null : Check.in(state, STATES, "state");
        int size = Keyset.size(limit);
        return Keyset.page(db.query("select * from (" + SUGGESTION_SELECT + ") x where (?::text is null or x.state=?) and " + Keyset.seek("x.created_at", "x.suggestion_id") + Keyset.order("x.created_at", "x.suggestion_id") + "limit ?",
            Keyset.keyed(SUGGESTION_MAP, "created_at", "suggestion_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId(), fac, fac, wanted, wanted)), size);
    }

    /** One decision per suggestion: decisions on the same one wait for each other. */
    private void lock(Principal p, UUID id) { db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "case_suggestion|" + p.scope().tenantId() + "|" + id); }

    /** The officer adds the person and the date; the case is then reported like any other (candidate, classified by someone else), citing the exact result and its version. */
    @Transactional
    public SuggestionView accept(Principal p, UUID id, AcceptCommand c) {
        UUID[] fac = arr(gate.requireScoped(p, "CASE_SUGGESTION_ACCEPT", SurveillanceService.INGEST));
        Check.required(id, "suggestionId"); Check.required(c, "command"); Check.required(c.signalId(), "signalId");
        lock(p, id);
        SuggestionView v = suggestion(p, id, fac);
        if (v.state().equals("ACCEPTED") && c.signalId().equals(v.signalId())) return v;
        if (!v.state().equals("OPEN")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        var row = db.queryForMap("select link_id,facility_id from case_suggestion where tenant_id=? and suggestion_id=?", p.scope().tenantId(), id);
        if (liveCase(p.scope().tenantId(), v.resultId(), (UUID) row.get("link_id"))) throw gate.reject(p, "CASE_SUGGESTION_ACCEPT", "case_suggestion", id.toString(), PURPOSE, "CASE_EXISTS_FOR_RESULT");
        UUID facility = row.get("facility_id") == null ? p.scope().facilityId() : (UUID) row.get("facility_id");
        // A used id must never attach an unrelated case to this suggestion.
        if (!db.queryForList("select 1 from case_signal where tenant_id=? and signal_id=?", Integer.class, p.scope().tenantId(), c.signalId()).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        surveillance.ingestAt(p, new IngestCommand(c.signalId(), v.resultId().toString(), "v" + v.resultVersion(), c.patientLink(), v.codeSystem(), v.codeVersion(), v.conditionCode(), c.eventTime(), c.onsetDate()), facility);
        db.update("insert into case_suggestion_event(tenant_id,suggestion_id,state,signal_id,actor) values (?,?,'ACCEPTED',?,?)", p.scope().tenantId(), id, c.signalId(), p.actor());
        audit.record(p, "CASE_SUGGESTION_ACCEPT", "case_suggestion", id.toString(), PURPOSE, "ACCEPTED");
        return suggestion(p, id, fac);
    }

    @Transactional
    public SuggestionView dismiss(Principal p, UUID id, String reasonCode) {
        UUID[] fac = arr(gate.requireScoped(p, "CASE_SUGGESTION_DISMISS", SurveillanceService.INGEST));
        Check.required(id, "suggestionId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        lock(p, id);
        SuggestionView v = suggestion(p, id, fac);
        if (v.state().equals("DISMISSED") && reasonCode.equals(v.reasonCode())) return v;
        if (!v.state().equals("OPEN")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        db.update("insert into case_suggestion_event(tenant_id,suggestion_id,state,reason_code,actor) values (?,?,'DISMISSED',?,?)", p.scope().tenantId(), id, reasonCode, p.actor());
        audit.record(p, "CASE_SUGGESTION_DISMISS", "case_suggestion", id.toString(), PURPOSE, "DISMISSED");
        return suggestion(p, id, fac);
    }
}
