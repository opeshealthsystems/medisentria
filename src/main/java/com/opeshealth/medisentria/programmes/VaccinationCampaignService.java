package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-12 vaccination campaigns. Workflow: plan a target population and round, assign sites, stock and teams, record administration evidence, then reconcile wastage and coverage and approve
 * the close. Invariants: campaign evidence is AGGREGATE by site, team and day and never creates an individual vaccination record (this service has no path into the MS-11 dose tables; an
 * individual record is made only by the separate per-person step in MS-11); the vaccine must be part of the approved MS-11 schedule in force; coverage uses an APPROVED denominator only
 * (a target is approved by a second person with step-up) and is null, never zero, when none is approved; every lot assignment must balance (issued = administered + wasted + returned,
 * remaining doses written off as wastage with a reason) before a close, and the closer is neither the planner nor anyone without step-up. Evidence is entered only by the site lead
 * assigned to that site. All tables are append-only; a wrong evidence line is voided, not edited. Gap: site and team references are opaque references, not yet linked to the facility registry.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class VaccinationCampaignService {
    static final Set<String> PURPOSE = Set.of("vaccination_campaigns");
    public static final Gate.Requirement PLAN = Gate.Requirement.of(Set.of("campaign_planner"), PURPOSE, false);
    public static final Gate.Requirement EVIDENCE = Gate.Requirement.of(Set.of("campaign_site_lead"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("epi_officer"), PURPOSE, true);
    public static final Gate.Requirement RECONCILE = Gate.Requirement.of(Set.of("epi_officer"), PURPOSE, false);
    public static final Gate.Requirement CLOSE = Gate.Requirement.of(Set.of("epi_officer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("campaign_planner", "campaign_site_lead", "epi_officer", "report_reviewer"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("campaign_planner", "epi_officer", "report_reviewer"), PURPOSE, false);

    public record TargetView(UUID targetId, String areaRef, int targetSize, String sourceRef, String proposedBy, String state, String decidedBy, String approvalRef) {}
    public record EvidenceView(UUID evidenceId, UUID assignmentId, LocalDate day, int administered, int wasted, int returned, String evidenceRef, String recordedBy, boolean voided) {}
    public record AssignmentView(UUID assignmentId, String siteRef, String teamRef, String siteLead, String lotRef, int dosesIssued, int administered, int wasted, int returned, int writtenOff,
        int unaccounted, boolean reconciled, String writeOffReason) {}
    public record CampaignView(UUID campaignId, String campaignRef, String name, String vaccineCode, String scheduleVersion, String roundLabel, LocalDate startsOn, LocalDate endsOn, String planner, String status,
        List<TargetView> targets, List<AssignmentView> assignments, List<EvidenceView> evidence, Long approvedDenominator, long issued, long administered, long wasted, long returned,
        String coveragePercent, String wastagePercent, String reviewRef) {}
    public record RoundRow(String roundLabel, long campaigns, long closed, long issued, long administered, long wasted, long returned, Long approvedDenominator, long campaignsWithoutApprovedDenominator,
        String coveragePercent, String wastagePercent) {}
    public record ExceptionRow(UUID campaignId, String campaignRef, UUID assignmentId, String siteRef, String lotRef, long dosesIssued, long difference, String code, String reasonCode) {}
    public record Report(List<RoundRow> rounds, List<ExceptionRow> exceptions) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final ImmunisationService immunisation;
    public VaccinationCampaignService(JdbcTemplate db, Gate gate, AuditService audit, ImmunisationService immunisation) { this.db = db; this.gate = gate; this.audit = audit; this.immunisation = immunisation; }

    private static String percent(long n, Long d) { return d == null || d <= 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * n / d); }

    private CampaignView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select c.campaign_ref,c.name,c.vaccine_code,c.schedule_version,c.round_label,c.starts_on,c.ends_on,c.planner,(select z.review_ref from cp_closure z where z.tenant_id=c.tenant_id and z.campaign_id=c.campaign_id) from cp_campaign c where c.tenant_id=? and c.campaign_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), rs.getString(8), rs.getString(9) }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var targets = db.query("select g.target_id,g.area_ref,g.target_size,g.source_ref,g.proposed_by,d.decision,d.actor,d.approval_ref from cp_target g left join cp_target_decision d on d.tenant_id=g.tenant_id and d.target_id=g.target_id where g.tenant_id=? and g.campaign_id=? order by g.created_at,g.target_id",
            (rs, n) -> new TargetView(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6) == null ? "PROPOSED" : rs.getString(6), rs.getString(7), rs.getString(8)), t, id);
        var evidence = db.query("select e.evidence_id,e.assignment_id,e.day,e.administered,e.wasted,e.returned,e.evidence_ref,e.recorded_by,exists(select 1 from cp_evidence_void v where v.tenant_id=e.tenant_id and v.evidence_id=e.evidence_id) "
            + "from cp_evidence e join cp_assignment a on a.tenant_id=e.tenant_id and a.assignment_id=e.assignment_id where e.tenant_id=? and a.campaign_id=? order by e.day,e.created_at,e.evidence_id",
            (rs, n) -> new EvidenceView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getBoolean(9)), t, id);
        var assignments = db.query("select a.assignment_id,a.site_ref,a.team_ref,a.site_lead,a.lot_ref,a.doses_issued,x.written_off,x.reason_code,x.seq is not null from cp_assignment a left join cp_reconciliation x on x.tenant_id=a.tenant_id and x.assignment_id=a.assignment_id where a.tenant_id=? and a.campaign_id=? order by a.created_at,a.assignment_id",
            (rs, n) -> {
                UUID aid = rs.getObject(1, UUID.class);
                int adm = 0, was = 0, ret = 0;
                for (EvidenceView e : evidence) if (e.assignmentId().equals(aid) && !e.voided()) { adm += e.administered(); was += e.wasted(); ret += e.returned(); }
                int issued = rs.getInt(6), off = rs.getInt(7);
                return new AssignmentView(aid, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), issued, adm, was + off, ret, off, issued - (adm + was + ret + off), rs.getBoolean(9), rs.getString(8));
            }, t, id);
        List<TargetView> approved = targets.stream().filter(g -> g.state().equals("APPROVED")).toList();
        Long denominator = approved.isEmpty() ? null : approved.stream().mapToLong(TargetView::targetSize).sum();
        long issued = assignments.stream().mapToLong(AssignmentView::dosesIssued).sum(), adm = assignments.stream().mapToLong(AssignmentView::administered).sum(),
            was = assignments.stream().mapToLong(AssignmentView::wasted).sum(), ret = assignments.stream().mapToLong(AssignmentView::returned).sum();
        return new CampaignView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (LocalDate) o[5], (LocalDate) o[6], (String) o[7], o[8] == null ? "OPEN" : "CLOSED", targets, assignments, evidence,
            denominator, issued, adm, was, ret, percent(adm, denominator), issued == 0 ? null : percent(was, issued), (String) o[8]);
    }

    private static void notClosed(CampaignView v) { if (v.status().equals("CLOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_CLOSED"); }

    /** Plans a campaign round. The vaccine must be part of the approved MS-11 schedule in force; the schedule version is recorded. */
    @Transactional
    public CampaignView plan(Principal p, UUID campaignId, String campaignRef, String name, String vaccineCode, String roundLabel, LocalDate startsOn, LocalDate endsOn) {
        gate.require(p, "CAMPAIGN_PLAN", PLAN);
        Check.required(campaignId, "campaignId"); Check.match(campaignRef, Check.CODE, "campaignRef"); Check.text(name, 200, "name"); Check.match(vaccineCode, Check.CODE, "vaccineCode");
        Check.match(roundLabel, Check.CODE, "roundLabel"); Check.required(startsOn, "startsOn"); Check.required(endsOn, "endsOn");
        if (endsOn.isBefore(startsOn)) throw new IllegalArgumentException("Invalid endsOn");
        UUID t = p.scope().tenantId();
        String nm = name.trim();
        var prior = db.query("select campaign_ref,name,vaccine_code,round_label,starts_on,ends_on from cp_campaign where tenant_id=? and campaign_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class) }, t, campaignId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(campaignRef) && o[1].equals(nm) && o[2].equals(vaccineCode) && o[3].equals(roundLabel) && o[4].equals(startsOn) && o[5].equals(endsOn)) return view(p, campaignId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from cp_campaign where tenant_id=? and campaign_ref=?", Integer.class, t, campaignRef).isEmpty()) throw new FoundationExceptions.Conflict("CAMPAIGN_REF_EXISTS");
        var governed = immunisation.governedVaccines(p).orElseThrow(() -> gate.reject(p, "CAMPAIGN_PLAN", "cp_campaign", campaignId.toString(), "vaccination_campaigns", "NO_APPROVED_SCHEDULE"));
        if (!governed.vaccineCodes().contains(vaccineCode)) throw gate.reject(p, "CAMPAIGN_PLAN", "cp_campaign", campaignId.toString(), "vaccination_campaigns", "VACCINE_NOT_IN_SCHEDULE");
        db.update("insert into cp_campaign(tenant_id,campaign_id,campaign_ref,name,vaccine_code,schedule_version,round_label,starts_on,ends_on,planner) values (?,?,?,?,?,?,?,?,?,?)",
            t, campaignId, campaignRef, nm, vaccineCode, governed.versionLabel(), roundLabel, startsOn, endsOn, p.actor());
        audit.record(p, "CAMPAIGN_PLAN", "cp_campaign", campaignId.toString(), "vaccination_campaigns", "PLANNED");
        return view(p, campaignId);
    }

    /** Proposes a target population (the denominator for an area). It counts for coverage only once approved by someone else. */
    @Transactional
    public CampaignView proposeTarget(Principal p, UUID id, UUID targetId, String areaRef, int targetSize, String sourceRef) {
        gate.require(p, "CAMPAIGN_TARGET_PROPOSE", PLAN);
        Check.required(targetId, "targetId"); Check.match(areaRef, Check.OPAQUE, "areaRef"); Check.match(sourceRef, Check.REF, "sourceRef");
        if (targetSize < 1 || targetSize > 1_000_000_000) throw new IllegalArgumentException("Invalid targetSize");
        CampaignView v = view(p, id);
        var existing = v.targets().stream().filter(g -> g.targetId().equals(targetId)).findFirst();
        if (existing.isPresent()) { var g = existing.get(); if (g.areaRef().equals(areaRef) && g.targetSize() == targetSize && g.sourceRef().equals(sourceRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from cp_target where tenant_id=? and target_id=?", Integer.class, p.scope().tenantId(), targetId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        db.update("insert into cp_target(tenant_id,target_id,campaign_id,area_ref,target_size,source_ref,proposed_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), targetId, id, areaRef, targetSize, sourceRef, p.actor());
        audit.record(p, "CAMPAIGN_TARGET_PROPOSE", "cp_campaign", id.toString(), "vaccination_campaigns", "PROPOSED");
        return view(p, id);
    }

    /** Approves or rejects a target population. Epi officer with step-up, never the proposer. */
    @Transactional
    public CampaignView decideTarget(Principal p, UUID id, UUID targetId, String decision, String approvalRef) {
        gate.require(p, "CAMPAIGN_TARGET_DECIDE", APPROVE);
        Check.required(targetId, "targetId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        CampaignView v = view(p, id);
        TargetView g = v.targets().stream().filter(x -> x.targetId().equals(targetId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (g.state().equals(target)) return v;
        if (!g.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + g.state());
        notClosed(v);
        if (p.actor().equals(g.proposedBy())) throw gate.reject(p, "CAMPAIGN_TARGET_DECIDE", "cp_target", targetId.toString(), "vaccination_campaigns", "PROPOSER_CANNOT_APPROVE");
        db.update("insert into cp_target_decision(tenant_id,target_id,decision,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), targetId, target, approvalRef, p.actor());
        audit.record(p, "CAMPAIGN_TARGET_DECIDE", "cp_campaign", id.toString(), "vaccination_campaigns", target);
        return view(p, id);
    }

    /** Assigns a site, team, site lead and a lot with the doses issued to it. */
    @Transactional
    public CampaignView assign(Principal p, UUID id, UUID assignmentId, String siteRef, String teamRef, String siteLead, String lotRef, int dosesIssued) {
        gate.require(p, "CAMPAIGN_ASSIGN", PLAN);
        Check.required(assignmentId, "assignmentId"); Check.match(siteRef, Check.OPAQUE, "siteRef"); Check.match(teamRef, Check.OPAQUE, "teamRef"); Check.match(siteLead, Check.OPAQUE, "siteLead"); Check.match(lotRef, Check.OPAQUE, "lotRef");
        if (dosesIssued < 1 || dosesIssued > 100_000_000) throw new IllegalArgumentException("Invalid dosesIssued");
        CampaignView v = view(p, id);
        var existing = v.assignments().stream().filter(a -> a.assignmentId().equals(assignmentId)).findFirst();
        if (existing.isPresent()) {
            var a = existing.get();
            if (a.siteRef().equals(siteRef) && a.teamRef().equals(teamRef) && a.siteLead().equals(siteLead) && a.lotRef().equals(lotRef) && a.dosesIssued() == dosesIssued) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from cp_assignment where tenant_id=? and assignment_id=?", Integer.class, p.scope().tenantId(), assignmentId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        if (v.assignments().stream().anyMatch(a -> a.siteRef().equals(siteRef) && a.teamRef().equals(teamRef) && a.lotRef().equals(lotRef))) throw new FoundationExceptions.Conflict("ASSIGNMENT_EXISTS");
        db.update("insert into cp_assignment(tenant_id,assignment_id,campaign_id,site_ref,team_ref,site_lead,lot_ref,doses_issued,assigned_by) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), assignmentId, id, siteRef, teamRef, siteLead, lotRef, dosesIssued, p.actor());
        audit.record(p, "CAMPAIGN_ASSIGN", "cp_campaign", id.toString(), "vaccination_campaigns", "ASSIGNED");
        return view(p, id);
    }

    /** Aggregate evidence for one site, team and day. It is a count, never a person, and creates no individual vaccination record. */
    @Transactional
    public CampaignView recordEvidence(Principal p, UUID id, UUID assignmentId, UUID evidenceId, LocalDate day, int administered, int wasted, int returned, String evidenceRef) {
        gate.require(p, "CAMPAIGN_EVIDENCE_RECORD", EVIDENCE);
        Check.required(assignmentId, "assignmentId"); Check.required(evidenceId, "evidenceId"); Check.required(day, "day"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        if (administered < 0 || wasted < 0 || returned < 0 || administered > 100_000_000 || wasted > 100_000_000 || returned > 100_000_000 || administered + wasted + returned == 0) throw new IllegalArgumentException("Invalid counts");
        CampaignView v = view(p, id);
        AssignmentView a = v.assignments().stream().filter(x -> x.assignmentId().equals(assignmentId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var existing = v.evidence().stream().filter(e -> e.evidenceId().equals(evidenceId)).findFirst();
        if (existing.isPresent()) {
            var e = existing.get();
            if (e.assignmentId().equals(assignmentId) && e.day().equals(day) && e.administered() == administered && e.wasted() == wasted && e.returned() == returned && e.evidenceRef().equals(evidenceRef)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from cp_evidence where tenant_id=? and evidence_id=?", Integer.class, p.scope().tenantId(), evidenceId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        if (!p.actor().equals(a.siteLead())) throw gate.reject(p, "CAMPAIGN_EVIDENCE_RECORD", "cp_assignment", assignmentId.toString(), "vaccination_campaigns", "NOT_ASSIGNED_SITE_LEAD");
        if (a.reconciled()) throw new FoundationExceptions.Conflict("INVALID_STATE_RECONCILED");
        if (day.isBefore(v.startsOn()) || day.isAfter(v.endsOn())) throw gate.reject(p, "CAMPAIGN_EVIDENCE_RECORD", "cp_assignment", assignmentId.toString(), "vaccination_campaigns", "DAY_OUTSIDE_CAMPAIGN");
        if (day.isAfter(LocalDate.now(ZoneOffset.UTC).plusDays(1))) throw gate.reject(p, "CAMPAIGN_EVIDENCE_RECORD", "cp_assignment", assignmentId.toString(), "vaccination_campaigns", "FUTURE_DATE");
        if (v.evidence().stream().anyMatch(e -> e.assignmentId().equals(assignmentId) && e.day().equals(day) && !e.voided())) throw new FoundationExceptions.Conflict("DAY_ALREADY_RECORDED");
        if (a.administered() + a.wasted() + a.returned() + administered + wasted + returned > a.dosesIssued()) throw gate.reject(p, "CAMPAIGN_EVIDENCE_RECORD", "cp_assignment", assignmentId.toString(), "vaccination_campaigns", "EXCEEDS_ISSUED");
        db.update("insert into cp_evidence(tenant_id,evidence_id,assignment_id,day,administered,wasted,returned,evidence_ref,recorded_by) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), evidenceId, assignmentId, day, administered, wasted, returned, evidenceRef, p.actor());
        audit.record(p, "CAMPAIGN_EVIDENCE_RECORD", "cp_campaign", id.toString(), "vaccination_campaigns", "RECORDED");
        return view(p, id);
    }

    /** Withdraws a wrong evidence line (so it can be re-entered). Epi officer, never the person who recorded it. */
    @Transactional
    public CampaignView voidEvidence(Principal p, UUID id, UUID evidenceId, String reasonCode) {
        gate.require(p, "CAMPAIGN_EVIDENCE_VOID", RECONCILE);
        Check.required(evidenceId, "evidenceId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        CampaignView v = view(p, id);
        EvidenceView e = v.evidence().stream().filter(x -> x.evidenceId().equals(evidenceId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (e.voided()) return v;
        notClosed(v);
        if (v.assignments().stream().anyMatch(a -> a.assignmentId().equals(e.assignmentId()) && a.reconciled())) throw new FoundationExceptions.Conflict("INVALID_STATE_RECONCILED");
        if (p.actor().equals(e.recordedBy())) throw gate.reject(p, "CAMPAIGN_EVIDENCE_VOID", "cp_evidence", evidenceId.toString(), "vaccination_campaigns", "SELF_REVIEW_EVIDENCE");
        db.update("insert into cp_evidence_void(tenant_id,evidence_id,reason_code,actor) values (?,?,?,?)", p.scope().tenantId(), evidenceId, reasonCode, p.actor());
        audit.record(p, "CAMPAIGN_EVIDENCE_VOID", "cp_campaign", id.toString(), "vaccination_campaigns", "VOIDED");
        return view(p, id);
    }

    /** Reconciles one lot assignment. Doses still unaccounted for need a reason and are written off as wastage; without a reason the difference stays unexplained and blocks the close. */
    @Transactional
    public CampaignView reconcile(Principal p, UUID id, UUID assignmentId, String reasonCode) {
        gate.require(p, "CAMPAIGN_RECONCILE", RECONCILE);
        Check.required(assignmentId, "assignmentId");
        CampaignView v = view(p, id);
        AssignmentView a = v.assignments().stream().filter(x -> x.assignmentId().equals(assignmentId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (a.reconciled()) return v;
        notClosed(v);
        int gap = a.unaccounted();
        if (gap > 0) {
            if (reasonCode == null || reasonCode.isBlank()) throw gate.reject(p, "CAMPAIGN_RECONCILE", "cp_assignment", assignmentId.toString(), "vaccination_campaigns", "UNEXPLAINED_DIFFERENCE");
            Check.match(reasonCode, Check.CODE, "reasonCode");
        }
        db.update("insert into cp_reconciliation(tenant_id,assignment_id,written_off,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), assignmentId, gap, gap > 0 ? reasonCode : null, p.actor());
        audit.record(p, "CAMPAIGN_RECONCILE", "cp_campaign", id.toString(), "vaccination_campaigns", gap > 0 ? "WRITTEN_OFF" : "BALANCED");
        return view(p, id);
    }

    /** Approves the close. Epi officer with step-up who is not the planner; every lot must balance. */
    @Transactional
    public CampaignView close(Principal p, UUID id, String reviewRef) {
        gate.require(p, "CAMPAIGN_CLOSE", CLOSE);
        Check.match(reviewRef, Check.REF, "reviewRef");
        CampaignView v = view(p, id);
        if (v.status().equals("CLOSED")) return v;
        if (p.actor().equals(v.planner())) throw gate.reject(p, "CAMPAIGN_CLOSE", "cp_campaign", id.toString(), "vaccination_campaigns", "CLOSER_IS_PLANNER");
        if (v.assignments().isEmpty()) throw gate.reject(p, "CAMPAIGN_CLOSE", "cp_campaign", id.toString(), "vaccination_campaigns", "NO_ASSIGNMENTS");
        if (v.assignments().stream().anyMatch(a -> a.unaccounted() != 0)) throw gate.reject(p, "CAMPAIGN_CLOSE", "cp_campaign", id.toString(), "vaccination_campaigns", "UNEXPLAINED_DIFFERENCE");
        db.update("insert into cp_closure(tenant_id,campaign_id,review_ref,actor) values (?,?,?,?)", p.scope().tenantId(), id, reviewRef, p.actor());
        audit.record(p, "CAMPAIGN_CLOSE", "cp_campaign", id.toString(), "vaccination_campaigns", "CLOSED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public CampaignView detail(Principal p, UUID id) { gate.require(p, "CAMPAIGN_READ", READ); return view(p, id); }

    @Transactional(readOnly = true)
    public List<CampaignView> campaigns(Principal p) { return campaignsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<CampaignView> campaignsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CAMPAIGN_LIST", READ);
        return Keyset.ofIds(db, "cp_campaign", "campaign_id", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    /** Coverage and wastage by round. Coverage is null (not zero) unless every campaign of the round has an approved denominator. Exceptions list unbalanced lots, write-offs and over-target counts. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "CAMPAIGN_REPORT", REPORT);
        var all = db.queryForList("select campaign_id from cp_campaign where tenant_id=?", UUID.class, p.scope().tenantId()).stream().map(i -> view(p, i)).toList();
        Map<String, List<CampaignView>> byRound = new TreeMap<>();
        for (CampaignView c : all) byRound.computeIfAbsent(c.roundLabel(), k -> new ArrayList<>()).add(c);
        List<RoundRow> rounds = new ArrayList<>();
        for (var en : byRound.entrySet()) {
            var cs = en.getValue();
            long issued = cs.stream().mapToLong(CampaignView::issued).sum(), adm = cs.stream().mapToLong(CampaignView::administered).sum(), was = cs.stream().mapToLong(CampaignView::wasted).sum(), ret = cs.stream().mapToLong(CampaignView::returned).sum();
            long without = cs.stream().filter(c -> c.approvedDenominator() == null).count();
            Long den = without == 0 ? cs.stream().mapToLong(CampaignView::approvedDenominator).sum() : null;
            rounds.add(new RoundRow(en.getKey(), cs.size(), cs.stream().filter(c -> c.status().equals("CLOSED")).count(), issued, adm, was, ret, den, without, percent(adm, den), issued == 0 ? null : percent(was, (long) issued)));
        }
        List<ExceptionRow> ex = new ArrayList<>();
        for (CampaignView c : all) {
            for (AssignmentView a : c.assignments()) {
                if (a.unaccounted() != 0) ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), a.assignmentId(), a.siteRef(), a.lotRef(), a.dosesIssued(), a.unaccounted(), "UNEXPLAINED_DIFFERENCE", null));
                else if (a.writtenOff() > 0) ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), a.assignmentId(), a.siteRef(), a.lotRef(), a.dosesIssued(), a.writtenOff(), "WRITTEN_OFF", a.writeOffReason()));
            }
            if (c.approvedDenominator() != null && c.administered() > c.approvedDenominator()) ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), null, null, null, c.issued(), c.administered() - c.approvedDenominator(), "ADMINISTERED_EXCEEDS_TARGET", null));
        }
        return new Report(rounds, ex);
    }
}
