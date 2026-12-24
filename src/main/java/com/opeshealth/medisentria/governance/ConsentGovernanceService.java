package com.opeshealth.medisentria.governance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-08 consent and information governance. The authoritative aggregate is a ProcessingPolicy (lawful purpose, controller, legal basis, scope, recipient, retention,
 * version). Consent and legal-mandate evidence is a local cache of references whose authority is OHN (binding reuse decision EXCLUDE: adapter and cache only); this module
 * never originates consent. Invariants: consent is never a substitute for a statutory basis and is never blanket; a policy is activated only by a reviewer other than its
 * author, with step-up and an approval reference; a withdrawal creates one propagation notice per recipient, pending until that recipient acknowledges; an erasure request
 * never deletes lawful evidence (it can only be restricted or refused). Gap: the OHN consent adapter is not wired; source references are recorded as supplied.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ConsentGovernanceService {
    static final Set<String> PURPOSE = Set.of("information_governance");
    static final String P = "information_governance";
    public static final Gate.Requirement AUTHOR = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("government_reviewer", "privacy_officer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("privacy_officer", "government_reviewer"), PURPOSE, false);
    static final Set<String> BASES = Set.of("STATUTE", "LEGAL_MANDATE", "PUBLIC_TASK", "CONSENT");
    static final Set<String> BLANKET = Set.of("*", "ALL", "all", "any", "ANY");

    public record ConsentView(UUID consentId, String subjectRef, String evidenceKind, String sourceRef, boolean withdrawn, Instant createdAt) {}
    public record NoticeView(UUID noticeId, UUID consentId, String recipientRef, boolean acknowledged, String receiptRef) {}
    public record RightsView(UUID caseId, String subjectRef, String caseType, String outcome, String decisionRef, String openedBy) {}
    public record PolicyView(UUID policyId, String policyRef, int version, String purposeCode, String controllerRef, String legalBasis, String statutoryRef, boolean statutoryRequired,
        String scopeRef, String recipientRef, String retentionPolicy, String status, String approvalRef, String createdBy, Instant createdAt,
        List<ConsentView> consents, List<NoticeView> notices, List<RightsView> rightsCases) {}
    public record Report(long policies, long draft, long active, long suspended, long retired, long consents, long withdrawn, long noticesPending, long rightsOpen, long rightsDecided, long erasureRestricted) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public ConsentGovernanceService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private PolicyView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select policy_ref,version,purpose_code,controller_ref,legal_basis,statutory_ref,statutory_required,scope_ref,recipient_ref,retention_policy,created_by,created_at,"
            + "(select s.state from ig_policy_state s where s.tenant_id=g.tenant_id and s.policy_id=g.policy_id order by s.seq desc limit 1) st,"
            + "(select s.approval_ref from ig_policy_state s where s.tenant_id=g.tenant_id and s.policy_id=g.policy_id and s.state='ACTIVE' order by s.seq desc limit 1) ap"
            + " from ig_policy g where tenant_id=? and policy_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getTimestamp(12).toInstant(), rs.getString("st"), rs.getString("ap") }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var consents = db.query("select c.consent_id,c.subject_ref,c.evidence_kind,c.source_ref,exists(select 1 from ig_withdrawal w where w.tenant_id=c.tenant_id and w.consent_id=c.consent_id),c.created_at from ig_consent c where c.tenant_id=? and c.policy_id=? order by c.created_at,c.consent_id",
            (rs, n) -> new ConsentView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getTimestamp(6).toInstant()), t, id);
        var notices = db.query("select n.notice_id,n.consent_id,n.recipient_ref,a.receipt_ref from ig_notice n join ig_consent c on c.tenant_id=n.tenant_id and c.consent_id=n.consent_id left join ig_notice_ack a on a.tenant_id=n.tenant_id and a.notice_id=n.notice_id where n.tenant_id=? and c.policy_id=? order by n.created_at,n.notice_id",
            (rs, n) -> new NoticeView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4) != null, rs.getString(4)), t, id);
        var cases = db.query("select k.case_id,k.subject_ref,k.case_type,d.outcome,d.decision_ref,k.opened_by from ig_rights_case k left join ig_rights_decision d on d.tenant_id=k.tenant_id and d.case_id=k.case_id where k.tenant_id=? and k.policy_id=? order by k.created_at,k.case_id",
            (rs, n) -> new RightsView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, id);
        return new PolicyView(id, (String) o[0], (Integer) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], (Boolean) o[6], (String) o[7], (String) o[8], (String) o[9],
            o[12] == null ? "DRAFT" : (String) o[12], (String) o[13], (String) o[10], (Instant) o[11], consents, notices, cases);
    }

    /** Registers a lawful purpose and controller as a new policy version (DRAFT). Consent is refused where statute is required, and blanket consent scopes are refused. */
    @Transactional
    public PolicyView register(Principal p, UUID policyId, String policyRef, int version, String purposeCode, String controllerRef, String legalBasis, String statutoryRef,
                               boolean statutoryRequired, String scopeRef, String recipientRef, String retentionPolicy) {
        gate.require(p, "CONSENT_POLICY_REGISTER", AUTHOR);
        Check.required(policyId, "policyId"); Check.match(policyRef, Check.CODE, "policyRef"); if (version < 1) throw new IllegalArgumentException("Invalid version");
        Check.match(purposeCode, Check.CODE, "purposeCode"); Check.match(controllerRef, Check.REF, "controllerRef"); Check.in(legalBasis, BASES, "legalBasis");
        if (statutoryRef != null) Check.match(statutoryRef, Check.REF, "statutoryRef");
        Check.text(scopeRef, 200, "scopeRef"); Check.match(recipientRef, Check.REF, "recipientRef"); Check.match(retentionPolicy, Check.CODE, "retentionPolicy");
        UUID t = p.scope().tenantId();
        var prior = db.query("select policy_ref,version,purpose_code,controller_ref,legal_basis,coalesce(statutory_ref,''),statutory_required,scope_ref,recipient_ref,retention_policy from ig_policy where tenant_id=? and policy_id=?",
            (rs, n) -> List.of(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getString(8), rs.getString(9), rs.getString(10)), t, policyId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(List.of(policyRef, version, purposeCode, controllerRef, legalBasis, statutoryRef == null ? "" : statutoryRef, statutoryRequired, scopeRef.trim(), recipientRef, retentionPolicy))) return view(p, policyId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (statutoryRequired && !legalBasis.equals("STATUTE") && !legalBasis.equals("LEGAL_MANDATE"))
            throw gate.reject(p, "CONSENT_POLICY_REGISTER", "ig_policy", policyId.toString(), P, "CONSENT_NOT_STATUTORY_SUBSTITUTE");
        if ((legalBasis.equals("STATUTE") || legalBasis.equals("LEGAL_MANDATE")) && statutoryRef == null)
            throw gate.reject(p, "CONSENT_POLICY_REGISTER", "ig_policy", policyId.toString(), P, "STATUTORY_REFERENCE_REQUIRED");
        if (legalBasis.equals("CONSENT") && BLANKET.contains(scopeRef.trim()))
            throw gate.reject(p, "CONSENT_POLICY_REGISTER", "ig_policy", policyId.toString(), P, "BLANKET_CONSENT_REFUSED");
        if (!db.queryForList("select 1 from ig_policy where tenant_id=? and policy_ref=? and version=?", Integer.class, t, policyRef, version).isEmpty()) throw new FoundationExceptions.Conflict("POLICY_VERSION_EXISTS");
        db.update("insert into ig_policy(tenant_id,policy_id,policy_ref,version,purpose_code,controller_ref,legal_basis,statutory_ref,statutory_required,scope_ref,recipient_ref,retention_policy,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, policyId, policyRef, version, purposeCode, controllerRef, legalBasis, statutoryRef, statutoryRequired, scopeRef.trim(), recipientRef, retentionPolicy, p.actor());
        audit.record(p, "CONSENT_POLICY_REGISTER", "ig_policy", policyId.toString(), P, "REGISTERED");
        return view(p, policyId);
    }

    /** A reviewer other than the author activates, suspends or retires the policy under an approval reference (step-up). Activating a new version retires older active versions. */
    @Transactional
    public PolicyView transition(Principal p, UUID id, String target, String approvalRef) {
        gate.require(p, "CONSENT_POLICY_REVIEW", REVIEW);
        Check.in(target, Set.of("ACTIVE", "SUSPENDED", "RETIRED"), "state"); Check.match(approvalRef, Check.REF, "approvalRef");
        for (String lockRef : db.queryForList("select policy_ref from ig_policy where tenant_id=? and policy_id=?", String.class, p.scope().tenantId(), id))
            db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "ig_policy:" + p.scope().tenantId() + ":" + lockRef);
        PolicyView v = view(p, id);
        if (v.status().equals(target)) return v;
        if (v.status().equals("RETIRED")) throw new FoundationExceptions.Conflict("INVALID_STATE_RETIRED");
        if (target.equals("SUSPENDED") && !v.status().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (p.actor().equals(v.createdBy())) throw gate.reject(p, "CONSENT_POLICY_REVIEW", "ig_policy", id.toString(), P, "REVIEWER_IS_AUTHOR");
        UUID t = p.scope().tenantId();
        if (target.equals("ACTIVE")) {
            for (UUID other : db.queryForList("select policy_id from ig_policy where tenant_id=? and policy_ref=? and policy_id<>?", UUID.class, t, v.policyRef(), id))
                if (view(p, other).status().equals("ACTIVE")) db.update("insert into ig_policy_state(tenant_id,policy_id,state,approval_ref,actor) values (?,?,'RETIRED',?,?)", t, other, approvalRef, p.actor());
        }
        db.update("insert into ig_policy_state(tenant_id,policy_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "CONSENT_POLICY_REVIEW", "ig_policy", id.toString(), P, target);
        return view(p, id);
    }

    /** Caches a consent or legal-mandate reference whose authority is OHN. Only for an active policy; consent evidence only where the policy's basis is consent. */
    @Transactional
    public PolicyView recordConsent(Principal p, UUID id, UUID consentId, String subjectRef, String evidenceKind, String sourceRef) {
        gate.require(p, "CONSENT_RECORD", AUTHOR);
        Check.required(consentId, "consentId"); Check.match(subjectRef, Check.REF, "subjectRef"); Check.in(evidenceKind, Set.of("CONSENT", "LEGAL_MANDATE"), "evidenceKind"); Check.match(sourceRef, Check.REF, "sourceRef");
        PolicyView v = view(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select policy_id,subject_ref,evidence_kind,source_ref from ig_consent where tenant_id=? and consent_id=?", (rs, n) -> List.of(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), t, consentId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(id, subjectRef, evidenceKind, sourceRef))) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!v.status().equals("ACTIVE")) throw gate.reject(p, "CONSENT_RECORD", "ig_policy", id.toString(), P, "POLICY_NOT_ACTIVE");
        if (evidenceKind.equals("CONSENT") && !v.legalBasis().equals("CONSENT")) throw gate.reject(p, "CONSENT_RECORD", "ig_policy", id.toString(), P, "CONSENT_NOT_STATUTORY_SUBSTITUTE");
        if (!db.queryForList("select 1 from ig_consent where tenant_id=? and source_system='OHN' and source_ref=?", Integer.class, t, sourceRef).isEmpty()) throw new FoundationExceptions.Conflict("SOURCE_REF_EXISTS");
        db.update("insert into ig_consent(tenant_id,consent_id,policy_id,subject_ref,evidence_kind,source_system,source_ref,recorded_by) values (?,?,?,?,?,'OHN',?,?)", t, consentId, id, subjectRef, evidenceKind, sourceRef, p.actor());
        audit.record(p, "CONSENT_RECORD", "ig_consent", consentId.toString(), P, "RECORDED");
        return view(p, id);
    }

    /** Records a withdrawal (OHN source reference) and creates one propagation notice for the policy's recipient. Prior evidence is retained. */
    @Transactional
    public PolicyView withdraw(Principal p, UUID id, UUID consentId, String sourceRef) {
        gate.require(p, "CONSENT_WITHDRAW", AUTHOR);
        Check.required(consentId, "consentId"); Check.match(sourceRef, Check.REF, "sourceRef");
        PolicyView v = view(p, id);
        ConsentView c = v.consents().stream().filter(x -> x.consentId().equals(consentId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (c.withdrawn()) return v;
        if (!c.evidenceKind().equals("CONSENT")) throw gate.reject(p, "CONSENT_WITHDRAW", "ig_consent", consentId.toString(), P, "MANDATE_NOT_WITHDRAWABLE");
        UUID t = p.scope().tenantId();
        db.update("insert into ig_withdrawal(tenant_id,consent_id,source_ref,actor) values (?,?,?,?)", t, consentId, sourceRef, p.actor());
        db.update("insert into ig_notice(tenant_id,notice_id,consent_id,recipient_ref) values (?,?,?,?)", t, UUID.randomUUID(), consentId, v.recipientRef());
        audit.record(p, "CONSENT_WITHDRAW", "ig_consent", consentId.toString(), P, "WITHDRAWN");
        return view(p, id);
    }

    /** Records the recipient's receipt for a withdrawal notice; until then the revocation counts as not yet propagated. */
    @Transactional
    public PolicyView acknowledgeNotice(Principal p, UUID id, UUID noticeId, String receiptRef) {
        gate.require(p, "CONSENT_NOTICE_ACK", AUTHOR);
        Check.required(noticeId, "noticeId"); Check.match(receiptRef, Check.REF, "receiptRef");
        PolicyView v = view(p, id);
        NoticeView n = v.notices().stream().filter(x -> x.noticeId().equals(noticeId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (n.acknowledged()) { if (n.receiptRef().equals(receiptRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        db.update("insert into ig_notice_ack(tenant_id,notice_id,receipt_ref,actor) values (?,?,?,?)", p.scope().tenantId(), noticeId, receiptRef, p.actor());
        audit.record(p, "CONSENT_NOTICE_ACK", "ig_notice", noticeId.toString(), P, "ACKNOWLEDGED");
        return view(p, id);
    }

    @Transactional
    public PolicyView openRightsCase(Principal p, UUID id, UUID caseId, String subjectRef, String caseType) {
        gate.require(p, "RIGHTS_CASE_OPEN", AUTHOR);
        Check.required(caseId, "caseId"); Check.match(subjectRef, Check.REF, "subjectRef"); Check.in(caseType, Set.of("ACCESS", "ERASURE", "RESTRICTION", "OBJECTION"), "caseType");
        PolicyView v = view(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select policy_id,subject_ref,case_type from ig_rights_case where tenant_id=? and case_id=?", (rs, n) -> List.of(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), t, caseId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(id, subjectRef, caseType))) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        db.update("insert into ig_rights_case(tenant_id,case_id,policy_id,subject_ref,case_type,opened_by) values (?,?,?,?,?,?)", t, caseId, id, subjectRef, caseType, p.actor());
        audit.record(p, "RIGHTS_CASE_OPEN", "ig_rights_case", caseId.toString(), P, "OPENED");
        return view(p, id);
    }

    /** A reviewer other than the opener decides a rights case. Erasure under a statutory or mandate basis can never be fulfilled: lawful evidence is restricted, not deleted. */
    @Transactional
    public PolicyView decideRightsCase(Principal p, UUID id, UUID caseId, String outcome, String decisionRef) {
        gate.require(p, "RIGHTS_CASE_DECIDE", REVIEW);
        Check.required(caseId, "caseId"); Check.in(outcome, Set.of("FULFILLED", "RESTRICTED", "REFUSED_LAWFUL_EVIDENCE"), "outcome"); Check.match(decisionRef, Check.REF, "decisionRef");
        PolicyView v = view(p, id);
        RightsView k = v.rightsCases().stream().filter(x -> x.caseId().equals(caseId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (k.outcome() != null) { if (k.outcome().equals(outcome) && k.decisionRef().equals(decisionRef)) return v; throw new FoundationExceptions.Conflict("ALREADY_DECIDED"); }
        if (p.actor().equals(k.openedBy())) throw gate.reject(p, "RIGHTS_CASE_DECIDE", "ig_rights_case", caseId.toString(), P, "REVIEWER_IS_AUTHOR");
        if (k.caseType().equals("ERASURE") && outcome.equals("FULFILLED") && !v.legalBasis().equals("CONSENT"))
            throw gate.reject(p, "RIGHTS_CASE_DECIDE", "ig_rights_case", caseId.toString(), P, "ERASURE_OF_LAWFUL_EVIDENCE");
        db.update("insert into ig_rights_decision(tenant_id,case_id,outcome,decision_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), caseId, outcome, decisionRef, p.actor());
        audit.record(p, "RIGHTS_CASE_DECIDE", "ig_rights_case", caseId.toString(), P, outcome);
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public PolicyView detail(Principal p, UUID id) { gate.require(p, "CONSENT_POLICY_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads policiesPage. */
    @Transactional(readOnly = true)
    public List<PolicyView> policies(Principal p) { return Keyset.all((c, n) -> policiesPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<PolicyView> policiesPage(Principal p, String cursor, Integer limit) { return policiesPage(p, null, null, cursor, limit); }

    /** The status and the search run in SQL over the whole register, so a rare match is found at once and never hidden behind a page cut. */
    @Transactional(readOnly = true)
    public Keyset.Page<PolicyView> policiesPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "CONSENT_POLICY_LIST", READ);
        String st = status == null || status.isBlank() ? null : status, q = search == null ? "" : search.trim().toLowerCase(java.util.Locale.ROOT);
        if (st != null) Check.in(st, Set.of("DRAFT", "ACTIVE", "SUSPENDED", "RETIRED"), "status");
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        return Keyset.ofIds(db, "ig_policy", "policy_id", "created_at", " and (?::text is null or coalesce((select e.state from ig_policy_state e where e.tenant_id=ig_policy.tenant_id and e.policy_id=ig_policy.policy_id order by e.seq desc limit 1),'DRAFT')=?) and (?='' or strpos(lower(policy_ref),?)>0 or strpos(lower(purpose_code),?)>0 or strpos(lower(controller_ref),?)>0)", p.scope().tenantId(), new Object[] { st, st, q, q, q, q }, cursor, limit, i -> view(p, i));
    }

    /** Policy inventory and rights cases. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "CONSENT_POLICY_REPORT", READ);
        UUID t = p.scope().tenantId();
        Map<String, Long> st = new HashMap<>();
        db.query("select coalesce(l.state,'DRAFT'),count(*) from ig_policy g left join (select distinct on (policy_id) policy_id,state from ig_policy_state where tenant_id=? order by policy_id,seq desc) l on l.policy_id=g.policy_id where g.tenant_id=? group by 1",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> st.put(rs.getString(1), rs.getLong(2)), t, t);
        long[] n = db.queryForObject("select (select count(*) from ig_consent where tenant_id=?),(select count(*) from ig_withdrawal where tenant_id=?),"
            + "(select count(*) from ig_notice n where n.tenant_id=? and not exists(select 1 from ig_notice_ack a where a.tenant_id=n.tenant_id and a.notice_id=n.notice_id)),"
            + "(select count(*) from ig_rights_case where tenant_id=?),(select count(*) from ig_rights_decision where tenant_id=?),"
            + "(select count(*) from ig_rights_case k join ig_rights_decision d on d.tenant_id=k.tenant_id and d.case_id=k.case_id where k.tenant_id=? and k.case_type='ERASURE' and d.outcome<>'FULFILLED')",
            (rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6) }, t, t, t, t, t, t);
        return new Report(st.values().stream().mapToLong(Long::longValue).sum(), st.getOrDefault("DRAFT", 0L), st.getOrDefault("ACTIVE", 0L), st.getOrDefault("SUSPENDED", 0L), st.getOrDefault("RETIRED", 0L),
            n[0], n[1], n[2], n[3] - n[4], n[4], n[5]);
    }

    /**
     * Governed export of the policy register: one row per policy with aggregate counts only. No subject, recipient or
     * evidence references leave the system through this export; every export is audited.
     */
    @Transactional
    public String exportCsv(Principal p) {
        gate.require(p, "CONSENT_POLICY_EXPORT", READ);
        var all = db.queryForList("select policy_id from ig_policy where tenant_id=? order by created_at", UUID.class, p.scope().tenantId()).stream().map(i -> view(p, i)).toList();
        StringBuilder out = new StringBuilder("policy_ref,version,purpose_code,legal_basis,statutory_required,status,consents,withdrawn,notices_pending,rights_open,rights_decided\n");
        for (PolicyView v : all) {
            long withdrawn = v.consents().stream().filter(ConsentView::withdrawn).count();
            long pending = v.notices().stream().filter(n -> !n.acknowledged()).count();
            long decided = v.rightsCases().stream().filter(k -> k.outcome() != null).count();
            out.append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(v.policyRef())).append(',').append(v.version()).append(',')
                .append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(v.purposeCode())).append(',')
                .append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(v.legalBasis())).append(',').append(v.statutoryRequired()).append(',')
                .append(v.status()).append(',').append(v.consents().size()).append(',').append(withdrawn).append(',').append(pending).append(',')
                .append(v.rightsCases().size() - decided).append(',').append(decided).append('\n');
        }
        audit.record(p, "CONSENT_POLICY_EXPORT", "ig_policy", p.scope().tenantId().toString(), P, "EXPORTED_" + all.size());
        return out.toString();
    }
}
