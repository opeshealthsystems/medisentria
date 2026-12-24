package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-16 tuberculosis programme, built on the same shared pieces as the HIV programme (binding reuse decision: native, one shared governed
 * programme engine). (1) No diagnosis is made here: an enrolment links an episode that the shared episode engine (MS-05) currently counts as
 * CONFIRMED. (2) The programme definition is the MS-35 pack ACTIVE for programme "tuberculosis" today, and the enrolment keeps that version.
 * (3) Milestones are references to source evidence with fixed result codes; no regimen, drug or dose is entered, and a milestone only counts
 * once a different person verifies it. (4) A record is held by one facility; a transfer moves it only when a different person acknowledges it,
 * so the record is never counted at two facilities, and no outcome can be recorded while a transfer is waiting. (5) The treatment outcome is
 * reconciled by verification; once one outcome is verified the record is closed. Reports suppress small cells. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class TuberculosisService {
    static final String PURPOSE_NAME = "tb_programme";
    static final String PROGRAMME_REF = "tuberculosis";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final int SUPPRESSION_THRESHOLD = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
    static final Map<String, Set<String>> RESULTS = Map.of(
        "DIAGNOSTIC_TEST", Set.of("POSITIVE", "NEGATIVE", "INVALID_SAMPLE"),
        "TREATMENT_START", Set.of("STARTED"),
        "FOLLOW_UP_VISIT", Set.of("ATTENDED", "MISSED"),
        "OUTCOME", Set.of("CURED", "TREATMENT_COMPLETED", "TREATMENT_FAILED", "DIED", "LOST_TO_FOLLOW_UP", "NOT_EVALUATED"));
    static final Set<String> VERIFY_DECISIONS = Set.of("VERIFIED", "REJECTED");
    static final Set<String> ACK_DECISIONS = Set.of("ACCEPTED", "DECLINED");
    public static final Gate.Requirement ENROL = Gate.Requirement.of(Set.of("tb_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("tb_programme_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement TRANSFER = Gate.Requirement.of(Set.of("tb_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = Gate.Requirement.of(Set.of("tb_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("tb_programme_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("tb_programme_officer", "assigned_clinician"), PURPOSE, false);

    public record MilestoneView(UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn, String actor, String verification, String verifiedBy) {}
    public record TransferView(UUID transferId, String transferRef, String fromFacility, String toFacility, String actor, Instant occurredAt, String decision, String decidedBy) {}
    public record FollowUpView(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode, String actor, boolean done, boolean overdue) {}
    public record RecordView(UUID recordId, String enrolmentRef, UUID episodeId, String patientLink, String programmeRef, UUID packId, String policyVersion,
                             String caseClassification, boolean stillConfirmed, String holdingFacility, TransferView pendingTransfer, String outcome,
                             List<MilestoneView> milestones, List<TransferView> transfers, FollowUpView followUp, String enrolledBy) {}
    public record Eligible(UUID episodeId, String patientLink, String conditionCode) {}
    public record Cell(String indicator, Long value, boolean suppressed) {}
    public record FacilityCell(String facilityRef, Long enrolled, boolean suppressed) {}
    public record Report(String programmeRef, String definitionVersion, int suppressionThreshold, List<Cell> indicators, String treatmentSuccessPercent,
                         List<FacilityCell> byFacility, long pendingTransfers, long unverifiedMilestones, long followUpOverdue, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    private final PackService packs;
    public TuberculosisService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes, PackService packs) {
        this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; this.packs = packs;
    }

    private RuntimeException reject(Principal p, String action, String type, Object id, String reason) {
        return gate.reject(p, action, type, String.valueOf(id), PURPOSE_NAME, reason);
    }

    // ------------------------------------------------------------------ enrolment
    @Transactional
    public RecordView enrol(Principal p, UUID recordId, UUID episodeId, String enrolmentRef, String facilityRef) {
        Set<String> scopes = gate.requireScopes(p, "TB_ENROL", ENROL);
        Check.required(recordId, "recordId"); Check.required(episodeId, "episodeId"); Check.match(enrolmentRef, Check.REF, "enrolmentRef"); Check.match(facilityRef, Check.REF, "facilityRef");
        var byId = db.query("select episode_id,enrolment_ref,facility_ref from tb_enrolment where tenant_id=? and record_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, p.scope().tenantId(), recordId);
        if (!byId.isEmpty()) {
            Object[] o = byId.getFirst();
            if (o[0].equals(episodeId) && o[1].equals(enrolmentRef) && o[2].equals(facilityRef)) return scoped(p, scopes, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from tb_enrolment where tenant_id=? and (episode_id=? or enrolment_ref=?)", Integer.class, p.scope().tenantId(), episodeId, enrolmentRef).isEmpty())
            throw new FoundationExceptions.Conflict("EPISODE_ALREADY_LINKED");
        if (!Gate.covers(scopes, facilityRef)) throw reject(p, "TB_ENROL", "disease_episode", episodeId, "FACILITY_OUT_OF_SCOPE");
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) throw reject(p, "TB_ENROL", "disease_episode", episodeId, "NO_ACTIVE_DEFINITION");
        var e = episodes.episodeFor(p, episodeId);
        if (!(e.codeSystem().equals(pack.codeSystem()) && e.codeVersion().equals(pack.codeVersion()) && e.conditionCode().equals(pack.diseaseCode())))
            throw reject(p, "TB_ENROL", "disease_episode", episodeId, "DEFINITION_MISMATCH");
        if (!"CONFIRMED".equals(e.effectiveClassification())) throw reject(p, "TB_ENROL", "disease_episode", episodeId, "EPISODE_NOT_CONFIRMED");
        db.update("insert into tb_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,facility_ref,created_by) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), recordId, episodeId, pack.packId(), enrolmentRef, facilityRef, p.actor());
        audit.record(p, "TB_ENROL", "tb_enrolment", recordId.toString(), PURPOSE_NAME, "ENROLLED");
        return record(p, recordId);
    }

    /** Confirmed episodes matching the active pack that are not yet linked. */
    @Transactional(readOnly = true)
    public List<Eligible> eligible(Principal p) {
        gate.require(p, "TB_ELIGIBLE", ENROL);
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) return List.of();
        List<Eligible> out = new ArrayList<>();
        // Confirmation is derived by the episode engine, so it is checked batch by batch until enough are found; none is lost behind a cap.
        for (var e : ProgrammePaging.confirmed(db, p.scope().tenantId(), "select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and not exists (select 1 from tb_enrolment r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id) order by e.opened_at desc, e.episode_id limit ? offset ?",
            List.of(p.scope().tenantId(), pack.codeSystem(), pack.codeVersion(), pack.diseaseCode()))) {
            out.add(new Eligible(e.episodeId(), e.patientLink(), e.conditionCode()));
        }
        return out;
    }

    // ------------------------------------------------------------------ milestones and outcome reconciliation
    @Transactional
    public RecordView addMilestone(Principal p, UUID recordId, UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {
        Set<String> scopes = gate.requireScopes(p, "TB_MILESTONE", RECORD);
        Check.required(recordId, "recordId"); Check.required(milestoneId, "milestoneId"); Check.in(kind, RESULTS.keySet(), "kind");
        Check.match(sourceEvidence, Check.REF, "sourceEvidence"); Check.in(resultCode, RESULTS.get(kind), "resultCode"); Check.required(occurredOn, "occurredOn");
        RecordView v = scoped(p, scopes, recordId);
        var existing = db.query("select record_id,kind,source_evidence,result_code,occurred_on from tb_milestone where tenant_id=? and milestone_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, p.scope().tenantId(), milestoneId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(kind) && o[2].equals(sourceEvidence) && o[3].equals(resultCode) && ((Instant) o[4]).toEpochMilli() == occurredOn.toEpochMilli()) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (occurredOn.isAfter(Instant.now().plusSeconds(300))) throw reject(p, "TB_MILESTONE", "tb_enrolment", recordId, "FUTURE_DATE");
        if (v.outcome() != null) throw reject(p, "TB_MILESTONE", "tb_enrolment", recordId, "OUTCOME_RECORDED");
        if (kind.equals("OUTCOME") && v.pendingTransfer() != null) throw reject(p, "TB_MILESTONE", "tb_enrolment", recordId, "TB_TRANSFER_PENDING");
        db.update("insert into tb_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), milestoneId, recordId, kind, sourceEvidence, resultCode, java.sql.Timestamp.from(occurredOn.truncatedTo(java.time.temporal.ChronoUnit.MICROS)), p.actor());
        audit.record(p, "TB_MILESTONE", "tb_enrolment", recordId.toString(), PURPOSE_NAME, kind);
        return record(p, recordId);
    }

    /** A different person checks the milestone against its source evidence. Verifying an outcome reconciles it and closes the record. */
    @Transactional
    public RecordView verifyMilestone(Principal p, UUID recordId, UUID milestoneId, String decision, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "TB_VERIFY", VERIFY);
        Check.required(recordId, "recordId"); Check.required(milestoneId, "milestoneId"); Check.in(decision, VERIFY_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = scoped(p, scopes, recordId);
        MilestoneView m = v.milestones().stream().filter(x -> x.milestoneId().equals(milestoneId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (m.verification() != null) {
            String prior = db.queryForObject("select reason_code from tb_milestone_verification where tenant_id=? and milestone_id=?", String.class, p.scope().tenantId(), milestoneId);
            if (m.verification().equals(decision) && reasonCode.equals(prior) && p.actor().equals(m.verifiedBy())) return v;
            throw new FoundationExceptions.Conflict("MILESTONE_ALREADY_REVIEWED");
        }
        if (m.actor().equals(p.actor())) throw reject(p, "TB_VERIFY", "tb_milestone", milestoneId, "SELF_VERIFY");
        if (m.kind().equals("OUTCOME") && decision.equals("VERIFIED")) {
            if (v.outcome() != null) throw reject(p, "TB_VERIFY", "tb_milestone", milestoneId, "OUTCOME_RECORDED");
            if (v.pendingTransfer() != null) throw reject(p, "TB_VERIFY", "tb_milestone", milestoneId, "TB_TRANSFER_PENDING");
        }
        db.update("insert into tb_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), milestoneId, decision, reasonCode, p.actor());
        audit.record(p, "TB_VERIFY", "tb_milestone", milestoneId.toString(), PURPOSE_NAME, decision);
        return record(p, recordId);
    }

    // ------------------------------------------------------------------ transfer
    @Transactional
    public RecordView requestTransfer(Principal p, UUID recordId, UUID transferId, String transferRef, String toFacility) {
        Set<String> scopes = gate.requireScopes(p, "TB_TRANSFER", TRANSFER);
        Check.required(recordId, "recordId"); Check.required(transferId, "transferId"); Check.match(transferRef, Check.REF, "transferRef"); Check.match(toFacility, Check.REF, "toFacility");
        RecordView v = scoped(p, scopes, recordId);
        var existing = db.query("select record_id,transfer_ref,to_facility from tb_transfer where tenant_id=? and transfer_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, p.scope().tenantId(), transferId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(transferRef) && o[2].equals(toFacility)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from tb_transfer where tenant_id=? and transfer_ref=?", Integer.class, p.scope().tenantId(), transferRef).isEmpty())
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        if (!Gate.covers(scopes, v.holdingFacility())) throw reject(p, "TB_TRANSFER", "tb_enrolment", recordId, "FACILITY_OUT_OF_SCOPE"); // only the holding side sends
        if (v.outcome() != null) throw reject(p, "TB_TRANSFER", "tb_enrolment", recordId, "OUTCOME_RECORDED");
        if (v.pendingTransfer() != null) throw reject(p, "TB_TRANSFER", "tb_enrolment", recordId, "TB_TRANSFER_PENDING");
        if (toFacility.equals(v.holdingFacility())) throw reject(p, "TB_TRANSFER", "tb_enrolment", recordId, "TRANSFER_SAME_FACILITY");
        db.update("insert into tb_transfer(tenant_id,transfer_id,record_id,transfer_ref,from_facility,to_facility,actor) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), transferId, recordId, transferRef, v.holdingFacility(), toFacility, p.actor());
        audit.record(p, "TB_TRANSFER", "tb_enrolment", recordId.toString(), PURPOSE_NAME, "REQUESTED");
        return record(p, recordId);
    }

    /** The receiving side acknowledges. Until then the sending facility keeps the record; a different person must acknowledge. */
    @Transactional
    public RecordView acknowledgeTransfer(Principal p, UUID recordId, UUID transferId, String decision, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "TB_TRANSFER_ACKNOWLEDGE", TRANSFER);
        Check.required(recordId, "recordId"); Check.required(transferId, "transferId"); Check.in(decision, ACK_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = scoped(p, scopes, recordId);
        TransferView t = v.transfers().stream().filter(x -> x.transferId().equals(transferId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (t.decision() != null) {
            String prior = db.queryForObject("select reason_code from tb_transfer_acknowledgement where tenant_id=? and transfer_id=?", String.class, p.scope().tenantId(), transferId);
            if (t.decision().equals(decision) && reasonCode.equals(prior) && p.actor().equals(t.decidedBy())) return v;
            throw new FoundationExceptions.Conflict("TRANSFER_ALREADY_DECIDED");
        }
        if (!Gate.covers(scopes, t.toFacility())) throw reject(p, "TB_TRANSFER_ACKNOWLEDGE", "tb_transfer", transferId, "FACILITY_OUT_OF_SCOPE");
        if (t.actor().equals(p.actor())) throw reject(p, "TB_TRANSFER_ACKNOWLEDGE", "tb_transfer", transferId, "TRANSFER_SELF_ACKNOWLEDGE");
        db.update("insert into tb_transfer_acknowledgement(tenant_id,transfer_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), transferId, decision, reasonCode, p.actor());
        audit.record(p, "TB_TRANSFER_ACKNOWLEDGE", "tb_transfer", transferId.toString(), PURPOSE_NAME, decision);
        return record(p, recordId);
    }

    // ------------------------------------------------------------------ follow-up
    @Transactional
    public RecordView assignFollowUp(Principal p, UUID recordId, UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "TB_FOLLOW_UP_ASSIGN", ASSIGN);
        Check.required(recordId, "recordId"); Check.required(assignmentId, "assignmentId"); Check.match(assignee, Check.OPAQUE, "assignee");
        Check.required(dueOn, "dueOn"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = scoped(p, scopes, recordId);
        var existing = db.query("select record_id,assignee,due_on,reason_code from tb_follow_up where tenant_id=? and assignment_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4) }, p.scope().tenantId(), assignmentId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(assignee) && o[2].equals(dueOn) && o[3].equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (dueOn.isBefore(LocalDate.now())) throw reject(p, "TB_FOLLOW_UP_ASSIGN", "tb_enrolment", recordId, "DUE_DATE_IN_PAST");
        if (v.outcome() != null) throw reject(p, "TB_FOLLOW_UP_ASSIGN", "tb_enrolment", recordId, "OUTCOME_RECORDED");
        if (assignee.equals(p.actor())) throw reject(p, "TB_FOLLOW_UP_ASSIGN", "tb_enrolment", recordId, "ASSIGN_TO_SELF");
        if (!hasClinicianGrant(p, assignee, v.holdingFacility())) throw reject(p, "TB_FOLLOW_UP_ASSIGN", "tb_enrolment", recordId, "ASSIGNEE_NOT_CLINICIAN");
        db.update("insert into tb_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), assignmentId, recordId, assignee, java.sql.Date.valueOf(dueOn), reasonCode, p.actor());
        audit.record(p, "TB_FOLLOW_UP_ASSIGN", "tb_enrolment", recordId.toString(), PURPOSE_NAME, "ASSIGNED");
        return record(p, recordId);
    }

    private boolean hasClinicianGrant(Principal p, String subject, String facilityRef) {
        return !db.queryForList("select 1 from access_grant g where g.tenant_id=? and g.subject=? and g.role='assigned_clinician' and g.purpose=? and (g.resource_scope='tenant' or g.resource_scope=?) and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            Integer.class, p.scope().tenantId(), subject, PURPOSE_NAME, facilityRef).isEmpty();
    }

    // ------------------------------------------------------------------ reads
    @Transactional(readOnly = true)
    public RecordView detail(Principal p, UUID recordId) { return scoped(p, gate.requireScopes(p, "TB_READ", READ), recordId); }

    /** Facility scope: the holding facility, or the receiving facility of a pending transfer (so it can acknowledge). Others see not found. */
    static boolean visible(Set<String> scopes, RecordView v) {
        return Gate.covers(scopes, v.holdingFacility()) || (v.pendingTransfer() != null && Gate.covers(scopes, v.pendingTransfer().toFacility()));
    }

    private RecordView scoped(Principal p, Set<String> scopes, UUID recordId) {
        RecordView v = record(p, recordId);
        if (!visible(scopes, v)) throw gate.outOfScope(p, "TB_RECORD_ACCESS", "tb_enrolment", recordId.toString(), PURPOSE_NAME);
        return v;
    }

    @Transactional(readOnly = true)
    public List<RecordView> list(Principal p) { return list(p, 0); }

    /** One page of records visible to the caller (holding facility, or receiving side of a pending transfer), filtered in SQL before the limit. */
    @Transactional
    public List<RecordView> list(Principal p, int page) { return list(p, page, null, null, null); }

    /** The same list narrowed for work (see {@link ProgrammePaging#narrowed}) and in smaller pages; both apply in SQL before the limit. */
    @Transactional
    public List<RecordView> list(Principal p, int page, String show, String search, Integer limit) {
        Set<String> scopes = gate.requireScopes(p, "TB_LIST", READ);
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        String w = ProgrammePaging.show(show), like = ProgrammePaging.like(search);
        int size = ProgrammePaging.size(limit);
        return db.queryForList("select r.record_id from tb_enrolment r where r.tenant_id=? and (? or coalesce((select t.to_facility from tb_transfer t join tb_transfer_acknowledgement a on a.tenant_id=t.tenant_id and a.transfer_id=t.transfer_id and a.decision='ACCEPTED'"
            + " where t.tenant_id=r.tenant_id and t.record_id=r.record_id order by t.seq desc limit 1), r.facility_ref) = any(?)"
            + " or (select t.to_facility from tb_transfer t where t.tenant_id=r.tenant_id and t.record_id=r.record_id"
            + " and not exists (select 1 from tb_transfer_acknowledgement a where a.tenant_id=t.tenant_id and a.transfer_id=t.transfer_id) order by t.seq desc limit 1) = any(?))"
            + ProgrammePaging.narrowed("tb_milestone", "tb_milestone_verification", "milestone_id", "tb_follow_up", "m.kind='FOLLOW_UP_VISIT' and m.recorded_at>=f.occurred_at") + " order by r.created_at desc, r.record_id limit ? offset ?",
            UUID.class, p.scope().tenantId(), sa[0], sa[1], sa[1], w, w, w, w, w, like, like, size, ProgrammePaging.offset(page, size)).stream().map(id -> record(p, id)).toList();
    }

    /**
     * One row for each holding facility with every figure of the report (binds: tenant three times, today, tenant twice, then the facility scope). Holding = the last accepted transfer, otherwise the enrolling
     * facility; the latest verified outcome and the latest follow-up win by entry order. {@link #record} says the same for one record: keep in step, the comparison test checks both.
     */
    private static final String FIGURES = "with ms as (select m.record_id,count(*) filter (where v.decision is null) as unverified,coalesce(bool_or(v.decision='VERIFIED' and m.kind='DIAGNOSTIC_TEST' and m.result_code='POSITIVE'),false) as positive,"
        + "coalesce(bool_or(v.decision='VERIFIED' and m.kind='TREATMENT_START'),false) as started,(array_agg(m.result_code order by m.seq desc) filter (where v.decision='VERIFIED' and m.kind='OUTCOME'))[1] as outcome,max(m.recorded_at) filter (where m.kind='FOLLOW_UP_VISIT') as visited"
        + " from tb_milestone m left join tb_milestone_verification v on v.tenant_id=m.tenant_id and v.milestone_id=m.milestone_id where m.tenant_id=? group by m.record_id),"
        + " fu as (select distinct on (f.record_id) f.record_id,f.due_on,f.occurred_at from tb_follow_up f where f.tenant_id=? order by f.record_id,f.seq desc),"
        + " tr as (select t.record_id,(array_agg(t.to_facility order by t.seq desc) filter (where a.decision='ACCEPTED'))[1] as holding,bool_or(a.decision is null) as pending"
        + " from tb_transfer t left join tb_transfer_acknowledgement a on a.tenant_id=t.tenant_id and a.transfer_id=t.transfer_id where t.tenant_id=? group by t.record_id)"
        + " select c.holding,count(*),count(*) filter (where c.positive),count(*) filter (where c.started),count(*) filter (where c.pending),coalesce(sum(c.unverified),0),count(*) filter (where c.late),"
        + "count(*) filter (where c.outcome='CURED'),count(*) filter (where c.outcome='TREATMENT_COMPLETED'),count(*) filter (where c.outcome='TREATMENT_FAILED'),count(*) filter (where c.outcome='DIED'),"
        + "count(*) filter (where c.outcome='LOST_TO_FOLLOW_UP'),count(*) filter (where c.outcome='NOT_EVALUATED')"
        + " from (select coalesce(tr.holding,r.facility_ref) as holding,tr.pending,ms.positive,ms.started,ms.outcome,ms.unverified,(fu.due_on<?::date and (ms.visited is null or ms.visited<fu.occurred_at)) as late"
        + " from " + EpisodeService.states("select tenant_id,episode_id from tb_enrolment where tenant_id=?") + " x join tb_enrolment r on r.tenant_id=x.tenant_id and r.episode_id=x.episode_id"
        + " left join ms on ms.record_id=r.record_id left join fu on fu.record_id=r.record_id left join tr on tr.record_id=r.record_id where r.tenant_id=? and x.effective='CONFIRMED') c"
        + " where (? or c.holding = any(?)) group by c.holding";

    /** Approved outcome and follow-up indicators. Each record counts once, at the facility holding it; verified evidence only. Audited, so not read-only. */
    @Transactional
    public Report report(Principal p) {
        Set<String> scopes = gate.requireScopes(p, "TB_REPORT", REPORT);
        long[] n = new long[6];
        List<String> kinds = List.of("CURED", "TREATMENT_COMPLETED", "TREATMENT_FAILED", "DIED", "LOST_TO_FOLLOW_UP", "NOT_EVALUATED");
        Map<String, Long> outcomes = new LinkedHashMap<>();
        for (String o : kinds) outcomes.put(o, 0L);
        Map<String, Long> byFacility = new TreeMap<>();
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        UUID t = p.scope().tenantId();
        com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> { db.query(FIGURES, rs -> {
            for (int i = 0; i < n.length; i++) n[i] += rs.getLong(i + 2);
            for (int i = 0; i < kinds.size(); i++) outcomes.merge(kinds.get(i), rs.getLong(i + 8), Long::sum);
            byFacility.merge(rs.getString(1), rs.getLong(2), Long::sum);
        }, t, t, t, java.sql.Date.valueOf(LocalDate.now()), t, t, sa[0], sa[1]); return true; });
        long enrolled = n[0], bacConfirmed = n[1], started = n[2], pending = n[3], unverified = n[4], overdue = n[5];
        Instant watermark = db.queryForObject("select greatest((select max(created_at) from tb_enrolment where tenant_id=?),(select max(recorded_at) from tb_milestone where tenant_id=?),(select max(occurred_at) from tb_transfer_acknowledgement where tenant_id=?))",
            (rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), p.scope().tenantId(), p.scope().tenantId(), p.scope().tenantId());
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<Cell> cells = new ArrayList<>(List.of(cell("ENROLLED_CONFIRMED", enrolled, threshold), cell("BACTERIOLOGICALLY_CONFIRMED", bacConfirmed, threshold), cell("TREATMENT_STARTED", started, threshold)));
        outcomes.forEach((k, count) -> cells.add(cell("OUTCOME_" + k, count, threshold)));
        long success = outcomes.get("CURED") + outcomes.get("TREATMENT_COMPLETED"), evaluated = outcomes.values().stream().mapToLong(Long::longValue).sum();
        boolean anySmall = cells.stream().anyMatch(Cell::suppressed);
        String pct = anySmall || evaluated < threshold ? null : String.format(Locale.ROOT, "%.1f", 100.0 * success / evaluated);
        List<FacilityCell> fac = byFacility.entrySet().stream().map(e -> { Cell c = cell(e.getKey(), e.getValue(), threshold); return new FacilityCell(e.getKey(), c.value(), c.suppressed()); }).toList();
        audit.record(p, "TB_REPORT", "tb_report", PROGRAMME_REF, PURPOSE_NAME, "GENERATED");
        return new Report(PROGRAMME_REF, pack == null ? null : pack.versionLabel(), threshold, List.copyOf(cells), pct, fac, pending, unverified, overdue, watermark);
    }

    /** Small cells (1 to threshold-1) are withheld; zero is a true zero and is shown. */
    static Cell cell(String name, long value) { return cell(name, value, SUPPRESSION_THRESHOLD); }

    static Cell cell(String name, long value, int threshold) {
        boolean small = value > 0 && value < threshold;
        return new Cell(name, small ? null : value, small);
    }

    private RecordView record(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var head = db.query("select episode_id,pack_id,enrolment_ref,created_by,facility_ref from tb_enrolment where tenant_id=? and record_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5) }, t, id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        UUID episodeId = (UUID) head.getFirst()[0], packId = (UUID) head.getFirst()[1];
        var ep = episodes.episodeFor(p, episodeId);
        var pack = packs.packFor(p, packId);
        List<MilestoneView> ms = db.query("select m.milestone_id,m.kind,m.source_evidence,m.result_code,m.occurred_on,m.actor,v.decision,v.actor from tb_milestone m"
            + " left join tb_milestone_verification v on v.tenant_id=m.tenant_id and v.milestone_id=m.milestone_id where m.tenant_id=? and m.record_id=? order by m.seq",
            (rs, i) -> new MilestoneView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getString(8)), t, id);
        String outcome = null;
        for (MilestoneView m : ms) if (m.kind().equals("OUTCOME") && "VERIFIED".equals(m.verification())) outcome = m.resultCode();
        List<TransferView> transfers = db.query("select x.transfer_id,x.transfer_ref,x.from_facility,x.to_facility,x.actor,x.occurred_at,a.decision,a.actor from tb_transfer x"
            + " left join tb_transfer_acknowledgement a on a.tenant_id=x.tenant_id and a.transfer_id=x.transfer_id where x.tenant_id=? and x.record_id=? order by x.seq",
            (rs, i) -> new TransferView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8)), t, id);
        String holding = (String) head.getFirst()[4];
        TransferView pendingTransfer = null;
        for (TransferView x : transfers) {
            if (x.decision() == null) pendingTransfer = x;
            else if (x.decision().equals("ACCEPTED")) holding = x.toFacility();
        }
        var fu = db.query("select f.assignment_id,f.assignee,f.due_on,f.reason_code,f.actor,f.occurred_at from tb_follow_up f where f.tenant_id=? and f.record_id=? order by f.seq desc limit 1",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant() }, t, id);
        FollowUpView follow = null;
        if (!fu.isEmpty()) {
            Object[] o = fu.getFirst();
            boolean done = db.queryForObject("select count(*) from tb_milestone where tenant_id=? and record_id=? and kind='FOLLOW_UP_VISIT' and recorded_at>=?", Long.class,
                t, id, java.sql.Timestamp.from((Instant) o[5])) > 0;
            follow = new FollowUpView((UUID) o[0], (String) o[1], (LocalDate) o[2], (String) o[3], (String) o[4], done, !done && ((LocalDate) o[2]).isBefore(LocalDate.now()));
        }
        return new RecordView(id, (String) head.getFirst()[2], episodeId, ep.patientLink(), pack.programmeRef(), packId, pack.versionLabel(), ep.effectiveClassification(),
            "CONFIRMED".equals(ep.effectiveClassification()), holding, pendingTransfer, outcome, ms, transfers, follow, (String) head.getFirst()[3]);
    }

    /** Aggregate CSV of the same suppressed report; audited as an export. No record-level or patient data leaves. */
    @Transactional
    public String exportCsv(Principal p) {
        Report r = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (Cell c : r.indicators()) rows.add(Arrays.asList("indicator", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        for (FacilityCell f : r.byFacility()) rows.add(Arrays.asList("facility", f.facilityRef(), ProgrammeCsv.cell(f.enrolled(), f.suppressed())));
        rows.add(Arrays.asList("summary", "definitionVersion", r.definitionVersion()));
        rows.add(Arrays.asList("summary", "treatmentSuccessPercent", r.treatmentSuccessPercent()));
        rows.add(Arrays.asList("summary", "pendingTransfers", r.pendingTransfers()));
        rows.add(Arrays.asList("summary", "unverifiedMilestones", r.unverifiedMilestones()));
        rows.add(Arrays.asList("summary", "followUpOverdue", r.followUpOverdue()));
        rows.add(Arrays.asList("summary", "sourceWatermark", r.sourceWatermark()));
        audit.record(p, "TB_EXPORT", "tb_report", PROGRAMME_REF, PURPOSE_NAME, "EXPORTED");
        return ProgrammeCsv.of(List.of("section", "name", "value"), rows);
    }
}
