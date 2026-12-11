package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure;
import com.opeshealth.medisentria.reporting.PopulationRules;
import com.opeshealth.medisentria.reporting.PopulationService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-28 disease prevention campaigns (InterventionDelivery). Workflow: approve the target population and intervention, allocate resources, record delivery evidence, reconcile coverage
 * and unused stock. Follows the MS-12 campaign pattern (aggregate evidence, lot balance, separation of duties) but for any preventive intervention, and takes its denominator from the
 * MS-02 population registry instead of a typed-in target: approval (a second campaign manager with step-up) snapshots the APPROVED population estimate for the campaign's cohort, and
 * without one the campaign cannot be approved. Invariants: no duplicate delivery (a delivery reference is used once per campaign and an INDIVIDUAL cohort member is reached once per
 * campaign); AGGREGATE and INDIVIDUAL evidence are kept and reported apart; no fabricated coverage (coverage is null, never zero, without an approved denominator, and a campaign
 * whose reach exceeds its denominator is flagged). Delivery is recorded only by the CHW supervisor the allocation names. All tables are append-only.
 * Gaps: site and lot references are opaque (not yet linked to the facility registry or a stock ledger); a wrong delivery line cannot yet be voided.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PreventionCampaignService {
    static final String PURPOSE_NAME = "prevention_campaigns";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement PLAN = Gate.Requirement.of(Set.of("campaign_manager"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("campaign_manager"), PURPOSE, true);
    public static final Gate.Requirement DELIVER = Gate.Requirement.of(Set.of("chw_supervisor"), PURPOSE, false);
    public static final Gate.Requirement RECONCILE = Gate.Requirement.of(Set.of("campaign_manager"), PURPOSE, false);
    public static final Gate.Requirement CLOSE = Gate.Requirement.of(Set.of("campaign_manager"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("campaign_manager", "chw_supervisor"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("campaign_manager", "chw_supervisor"), PURPOSE, false);
    public static final String DEFINITION_VERSION = "prevention-coverage-1";

    public record DeliveryView(UUID deliveryId, UUID allocationId, String deliveryRef, String evidenceKind, String cohortRef, int personsReached, int quantity, LocalDate day, String recordedBy) {}
    public record AllocationView(UUID allocationId, String siteRef, String lotRef, String supervisor, int quantity, int delivered, int unusedReturned, int writtenOff, int unaccounted,
        boolean reconciled, String writeOffReason) {}
    public record CampaignView(UUID campaignId, String campaignRef, String name, String interventionCode, String roundRef, String areaCode, String ageBand, String sex, int populationYear,
        LocalDate startsOn, LocalDate endsOn, String plannedBy, String status, String approvedBy, String approvalRef, UUID denominatorVersionId, Long denominator,
        List<AllocationView> allocations, List<DeliveryView> deliveries, long allocated, long delivered, long personsAggregate, long personsIndividual, String coveragePercent,
        boolean reachExceedsDenominator, String reviewRef) {}
    public record Summary(UUID campaignId, String campaignRef, String name, String interventionCode, String roundRef, String status, String coveragePercent) {}
    public record RoundRow(String roundRef, long campaigns, long closed, long allocated, long delivered, long unusedReturned, long writtenOff, long unaccounted, long personsAggregate,
        long personsIndividual, Long denominator, long campaignsWithoutDenominator, String coveragePercent, String deliveryVariancePercent) {}
    public record ExceptionRow(UUID campaignId, String campaignRef, UUID allocationId, String siteRef, String lotRef, long quantity, long difference, String code, String reasonCode) {}
    public record Report(String definitionVersion, Instant sourceWatermark, String freshness, List<RoundRow> rounds, List<ExceptionRow> exceptions) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PopulationService population;
    public PreventionCampaignService(JdbcTemplate db, Gate gate, AuditService audit, PopulationService population) { this.db = db; this.gate = gate; this.audit = audit; this.population = population; }

    static String percent(long n, Long d) { return d == null || d <= 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * n / d); }

    private CampaignView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select c.campaign_ref,c.name,c.intervention_code,c.round_ref,c.area_code,c.age_band,c.sex,c.population_year,c.starts_on,c.ends_on,c.planned_by,"
            + "a.decision,a.actor,a.approval_ref,a.denominator_version_id,a.denominator,(select z.review_ref from pc_closure z where z.tenant_id=c.tenant_id and z.campaign_id=c.campaign_id) "
            + "from pc_campaign c left join pc_approval a on a.tenant_id=c.tenant_id and a.campaign_id=c.campaign_id where c.tenant_id=? and c.campaign_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getInt(8),
                rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class), rs.getString(11), rs.getString(12), rs.getString(13), rs.getString(14), rs.getObject(15, UUID.class),
                rs.getObject(16) == null ? null : rs.getLong(16), rs.getString(17) }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var deliveries = db.query("select delivery_id,allocation_id,delivery_ref,evidence_kind,cohort_ref,persons_reached,quantity,day,recorded_by from pc_delivery where tenant_id=? and campaign_id=? order by day,created_at,delivery_id",
            (rs, n) -> new DeliveryView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getInt(7), rs.getObject(8, LocalDate.class), rs.getString(9)), t, id);
        var allocations = db.query("select a.allocation_id,a.site_ref,a.lot_ref,a.supervisor,a.quantity,x.unused_returned,x.written_off,x.reason_code,x.seq is not null from pc_allocation a "
            + "left join pc_reconciliation x on x.tenant_id=a.tenant_id and x.allocation_id=a.allocation_id where a.tenant_id=? and a.campaign_id=? order by a.created_at,a.allocation_id",
            (rs, n) -> {
                UUID aid = rs.getObject(1, UUID.class);
                int delivered = deliveries.stream().filter(d -> d.allocationId().equals(aid)).mapToInt(DeliveryView::quantity).sum();
                int qty = rs.getInt(5), unused = rs.getInt(6), off = rs.getInt(7);
                return new AllocationView(aid, rs.getString(2), rs.getString(3), rs.getString(4), qty, delivered, unused, off, qty - delivered - unused - off, rs.getBoolean(9), rs.getString(8));
            }, t, id);
        String decision = (String) o[11];
        String status = o[16] != null ? "CLOSED" : decision == null ? "PLANNED" : decision;
        Long den = "APPROVED".equals(decision) ? (Long) o[15] : null;
        long allocated = allocations.stream().mapToLong(AllocationView::quantity).sum(), delivered = deliveries.stream().mapToLong(DeliveryView::quantity).sum();
        long agg = deliveries.stream().filter(d -> d.evidenceKind().equals("AGGREGATE")).mapToLong(DeliveryView::personsReached).sum();
        long ind = deliveries.stream().filter(d -> d.evidenceKind().equals("INDIVIDUAL")).count();
        return new CampaignView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], (String) o[6], (Integer) o[7], (LocalDate) o[8], (LocalDate) o[9],
            (String) o[10], status, (String) o[12], (String) o[13], den == null ? null : (UUID) o[14], den, allocations, deliveries, allocated, delivered, agg, ind,
            percent(agg + ind, den), den != null && agg + ind > den, (String) o[16]);
    }

    /** Serialises every state change of one campaign (approval, allocation balance, delivery, reconciliation, closure) so balance checks cannot race. */
    private void lock(Principal p, UUID id) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "pc_campaign:" + p.scope().tenantId() + ":" + id); }

    private static void live(CampaignView v) { if (v.status().equals("CLOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_CLOSED"); }

    /** Plans a campaign: intervention, round and the target cohort whose approved population will be the denominator. */
    @Transactional
    public CampaignView plan(Principal p, UUID campaignId, String campaignRef, String name, String interventionCode, String roundRef, String areaCode, String ageBand, String sex,
                             int populationYear, LocalDate startsOn, LocalDate endsOn) {
        gate.require(p, "PREVENTION_PLAN", PLAN);
        Check.required(campaignId, "campaignId"); Check.match(campaignRef, Check.CODE, "campaignRef"); Check.text(name, 200, "name"); Check.match(interventionCode, Check.CODE, "interventionCode");
        Check.match(roundRef, Check.CODE, "roundRef"); Check.match(areaCode, Check.CODE, "areaCode"); Check.in(sex, PopulationRules.SEXES, "sex");
        if (ageBand == null || !PopulationRules.validBand(ageBand)) throw new IllegalArgumentException("Invalid ageBand");
        if (populationYear < 1900 || populationYear > 2200) throw new IllegalArgumentException("Invalid populationYear");
        Check.required(startsOn, "startsOn"); Check.required(endsOn, "endsOn");
        if (endsOn.isBefore(startsOn)) throw new IllegalArgumentException("Invalid endsOn");
        UUID t = p.scope().tenantId();
        String nm = name.trim();
        var prior = db.query("select campaign_ref,name,intervention_code,round_ref,area_code,age_band,sex,population_year,starts_on,ends_on from pc_campaign where tenant_id=? and campaign_id=?",
            (rs, n) -> List.<Object>of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getInt(8), rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class)), t, campaignId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(List.<Object>of(campaignRef, nm, interventionCode, roundRef, areaCode, ageBand, sex, populationYear, startsOn, endsOn))) return view(p, campaignId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pc_campaign where tenant_id=? and campaign_ref=?", Integer.class, t, campaignRef).isEmpty()) throw new FoundationExceptions.Conflict("PC_CAMPAIGN_REF_EXISTS");
        db.update("insert into pc_campaign(tenant_id,campaign_id,campaign_ref,name,intervention_code,round_ref,area_code,age_band,sex,population_year,starts_on,ends_on,planned_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, campaignId, campaignRef, nm, interventionCode, roundRef, areaCode, ageBand, sex, populationYear, startsOn, endsOn, p.actor());
        audit.record(p, "PREVENTION_PLAN", "pc_campaign", campaignId.toString(), PURPOSE_NAME, "PLANNED");
        return view(p, campaignId);
    }

    /** Approves (or rejects) the target population and intervention. A second campaign manager with step-up; approval snapshots the approved MS-02 denominator, or is refused without one. */
    @Transactional
    public CampaignView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "PREVENTION_APPROVE", APPROVE); lock(p, id);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        CampaignView v = view(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.status().equals(target) && approvalRef.equals(v.approvalRef())) return v;
        if (!v.status().equals("PLANNED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (p.actor().equals(v.plannedBy())) throw gate.reject(p, "PREVENTION_APPROVE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_PLANNER_CANNOT_APPROVE");
        UUID version = null; Long den = null;
        if (target.equals("APPROVED")) {
            PopulationService.Denominator d = population.approvedDenominator(p.scope(), v.areaCode(), v.ageBand(), v.sex(), v.populationYear());
            if (d == null) throw gate.reject(p, "PREVENTION_APPROVE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_NO_APPROVED_DENOMINATOR");
            version = d.versionId(); den = d.population();
        }
        db.update("insert into pc_approval(tenant_id,campaign_id,decision,denominator_version_id,denominator,approval_ref,actor) values (?,?,?,?,?,?,?)", p.scope().tenantId(), id, target, version, den, approvalRef, p.actor());
        audit.record(p, "PREVENTION_APPROVE", "pc_campaign", id.toString(), PURPOSE_NAME, target);
        return view(p, id);
    }

    /** Allocates a lot quantity to a site and names the CHW supervisor who will record its deliveries. Only on an approved campaign. */
    @Transactional
    public CampaignView allocate(Principal p, UUID id, UUID allocationId, String siteRef, String lotRef, String supervisor, int quantity) {
        gate.require(p, "PREVENTION_ALLOCATE", PLAN); lock(p, id);
        Check.required(allocationId, "allocationId"); Check.match(siteRef, Check.OPAQUE, "siteRef"); Check.match(lotRef, Check.OPAQUE, "lotRef"); Check.match(supervisor, Check.OPAQUE, "supervisor");
        if (quantity < 1 || quantity > 100_000_000) throw new IllegalArgumentException("Invalid quantity");
        CampaignView v = view(p, id);
        var existing = v.allocations().stream().filter(a -> a.allocationId().equals(allocationId)).findFirst();
        if (existing.isPresent()) {
            var a = existing.get();
            if (a.siteRef().equals(siteRef) && a.lotRef().equals(lotRef) && a.supervisor().equals(supervisor) && a.quantity() == quantity) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pc_allocation where tenant_id=? and allocation_id=?", Integer.class, p.scope().tenantId(), allocationId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        live(v);
        if (!v.status().equals("APPROVED")) throw gate.reject(p, "PREVENTION_ALLOCATE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_NOT_APPROVED");
        if (v.allocations().stream().anyMatch(a -> a.siteRef().equals(siteRef) && a.lotRef().equals(lotRef))) throw new FoundationExceptions.Conflict("PC_ALLOCATION_EXISTS");
        db.update("insert into pc_allocation(tenant_id,allocation_id,campaign_id,site_ref,lot_ref,supervisor,quantity,allocated_by) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), allocationId, id, siteRef, lotRef, supervisor, quantity, p.actor());
        audit.record(p, "PREVENTION_ALLOCATE", "pc_campaign", id.toString(), PURPOSE_NAME, "ALLOCATED");
        return view(p, id);
    }

    /**
     * Delivery evidence: an AGGREGATE tally (persons reached, units used, no person) or one INDIVIDUAL delivery to an opaque cohort member reference. A delivery reference is used once
     * per campaign and a cohort member is reached once per campaign; a second attempt is refused as a duplicate delivery.
     */
    @Transactional
    public CampaignView deliver(Principal p, UUID id, UUID allocationId, UUID deliveryId, String deliveryRef, String evidenceKind, String cohortRef, int personsReached, int quantity, LocalDate day) {
        gate.require(p, "PREVENTION_DELIVER", DELIVER); lock(p, id);
        Check.required(allocationId, "allocationId"); Check.required(deliveryId, "deliveryId"); Check.match(deliveryRef, Check.REF, "deliveryRef"); Check.in(evidenceKind, Set.of("AGGREGATE", "INDIVIDUAL"), "evidenceKind");
        Check.required(day, "day");
        if (evidenceKind.equals("INDIVIDUAL")) { Check.match(cohortRef, Check.OPAQUE, "cohortRef"); if (personsReached != 1) throw new IllegalArgumentException("Invalid personsReached"); }
        else if (cohortRef != null && !cohortRef.isBlank()) throw new IllegalArgumentException("Invalid cohortRef");
        else cohortRef = null;
        if (personsReached < 1 || personsReached > 100_000_000 || quantity < 1 || quantity > 100_000_000) throw new IllegalArgumentException("Invalid counts");
        CampaignView v = view(p, id);
        AllocationView a = v.allocations().stream().filter(x -> x.allocationId().equals(allocationId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var existing = v.deliveries().stream().filter(d -> d.deliveryId().equals(deliveryId)).findFirst();
        if (existing.isPresent()) {
            var d = existing.get();
            if (d.allocationId().equals(allocationId) && d.deliveryRef().equals(deliveryRef) && d.evidenceKind().equals(evidenceKind) && Objects.equals(d.cohortRef(), cohortRef)
                && d.personsReached() == personsReached && d.quantity() == quantity && d.day().equals(day)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pc_delivery where tenant_id=? and delivery_id=?", Integer.class, p.scope().tenantId(), deliveryId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        live(v);
        if (!p.actor().equals(a.supervisor())) throw gate.reject(p, "PREVENTION_DELIVER", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_NOT_ASSIGNED_SUPERVISOR");
        if (a.reconciled()) throw new FoundationExceptions.Conflict("INVALID_STATE_RECONCILED");
        if (day.isBefore(v.startsOn()) || day.isAfter(v.endsOn())) throw gate.reject(p, "PREVENTION_DELIVER", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_DAY_OUTSIDE_CAMPAIGN");
        if (day.isAfter(LocalDate.now(ZoneOffset.UTC).plusDays(1))) throw gate.reject(p, "PREVENTION_DELIVER", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_FUTURE_DATE");
        String cr = cohortRef;
        if (v.deliveries().stream().anyMatch(d -> d.deliveryRef().equals(deliveryRef) || (cr != null && cr.equals(d.cohortRef()))))
            throw gate.reject(p, "PREVENTION_DELIVER", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_DUPLICATE_DELIVERY");
        if (a.delivered() + quantity > a.quantity()) throw gate.reject(p, "PREVENTION_DELIVER", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_EXCEEDS_ALLOCATED");
        db.update("insert into pc_delivery(tenant_id,delivery_id,campaign_id,allocation_id,delivery_ref,evidence_kind,cohort_ref,persons_reached,quantity,day,recorded_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), deliveryId, id, allocationId, deliveryRef, evidenceKind, cohortRef, personsReached, quantity, day, p.actor());
        audit.record(p, "PREVENTION_DELIVER", "pc_campaign", id.toString(), PURPOSE_NAME, evidenceKind);
        return view(p, id);
    }

    /** Reconciles one allocation: unused stock returned is declared; anything still unaccounted for is written off and needs a reason. Delivery is refused afterwards. */
    @Transactional
    public CampaignView reconcile(Principal p, UUID id, UUID allocationId, int unusedReturned, String reasonCode) {
        gate.require(p, "PREVENTION_RECONCILE", RECONCILE); lock(p, id);
        Check.required(allocationId, "allocationId");
        if (unusedReturned < 0) throw new IllegalArgumentException("Invalid unusedReturned");
        CampaignView v = view(p, id);
        AllocationView a = v.allocations().stream().filter(x -> x.allocationId().equals(allocationId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (a.reconciled()) {
            if (a.unusedReturned() == unusedReturned) return v;
            throw new FoundationExceptions.Conflict("INVALID_STATE_RECONCILED");
        }
        live(v);
        int gap = a.quantity() - a.delivered() - unusedReturned;
        if (gap < 0) throw gate.reject(p, "PREVENTION_RECONCILE", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_RETURN_EXCEEDS_BALANCE");
        if (gap > 0) {
            if (reasonCode == null || reasonCode.isBlank()) throw gate.reject(p, "PREVENTION_RECONCILE", "pc_allocation", allocationId.toString(), PURPOSE_NAME, "PC_UNEXPLAINED_VARIANCE");
            Check.match(reasonCode, Check.CODE, "reasonCode");
        }
        db.update("insert into pc_reconciliation(tenant_id,allocation_id,unused_returned,written_off,reason_code,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), allocationId, unusedReturned, gap, gap > 0 ? reasonCode : null, p.actor());
        audit.record(p, "PREVENTION_RECONCILE", "pc_campaign", id.toString(), PURPOSE_NAME, gap > 0 ? "WRITTEN_OFF" : "BALANCED");
        return view(p, id);
    }

    /** Closes the campaign. Campaign manager with step-up who did not plan it; every allocation must be reconciled. */
    @Transactional
    public CampaignView close(Principal p, UUID id, String reviewRef) {
        gate.require(p, "PREVENTION_CLOSE", CLOSE); lock(p, id);
        Check.match(reviewRef, Check.REF, "reviewRef");
        CampaignView v = view(p, id);
        if (v.status().equals("CLOSED")) return v;
        if (p.actor().equals(v.plannedBy())) throw gate.reject(p, "PREVENTION_CLOSE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_CLOSER_IS_PLANNER");
        if (v.allocations().isEmpty()) throw gate.reject(p, "PREVENTION_CLOSE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_NO_ALLOCATIONS");
        if (v.allocations().stream().anyMatch(a -> !a.reconciled())) throw gate.reject(p, "PREVENTION_CLOSE", "pc_campaign", id.toString(), PURPOSE_NAME, "PC_UNRECONCILED_ALLOCATION");
        db.update("insert into pc_closure(tenant_id,campaign_id,review_ref,actor) values (?,?,?,?)", p.scope().tenantId(), id, reviewRef, p.actor());
        audit.record(p, "PREVENTION_CLOSE", "pc_campaign", id.toString(), PURPOSE_NAME, "CLOSED");
        return view(p, id);
    }

    // Reads: each open and each list is audited (and denials are audited), so these are not read-only transactions.
    @Transactional
    public CampaignView detail(Principal p, UUID id) {
        gate.require(p, "PREVENTION_READ", READ);
        CampaignView v = view(p, id);
        audit.record(p, "PREVENTION_READ", "pc_campaign", id.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    @Transactional
    public List<Summary> campaigns(Principal p, String status) {
        gate.require(p, "PREVENTION_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, Set.of("PLANNED", "APPROVED", "REJECTED", "CLOSED"), "status");
        List<Summary> out = new ArrayList<>();
        String st = status == null || status.isBlank() ? null : status;
        // The status is derived (closure > decision > planned); filter in SQL before the limit so older matches are not hidden behind newer non-matching campaigns.
        String sql = "select c.campaign_id from pc_campaign c left join pc_approval a on a.tenant_id=c.tenant_id and a.campaign_id=c.campaign_id where c.tenant_id=? and (cast(? as text) is null or "
            + "(case when exists (select 1 from pc_closure z where z.tenant_id=c.tenant_id and z.campaign_id=c.campaign_id) then 'CLOSED' else coalesce(a.decision,'PLANNED') end) = cast(? as text)) "
            + "order by c.created_at desc limit 200";
        for (UUID i : db.queryForList(sql, UUID.class, p.scope().tenantId(), st, st)) {
            CampaignView v = view(p, i);
            if (status == null || status.isBlank() || status.equals(v.status())) out.add(new Summary(v.campaignId(), v.campaignRef(), v.name(), v.interventionCode(), v.roundRef(), v.status(), v.coveragePercent()));
        }
        audit.record(p, "PREVENTION_LIST", "pc_campaign", "list", PURPOSE_NAME, "VIEWED");
        return out;
    }

    /** Intervention coverage and delivery variance by round. Coverage is null (not zero) unless every campaign of the round has an approved denominator. */
    @Transactional
    public Report report(Principal p) {
        gate.require(p, "PREVENTION_REPORT", REPORT);
        UUID t = p.scope().tenantId();
        var all = db.queryForList("select campaign_id from pc_campaign where tenant_id=?", UUID.class, t).stream().map(i -> view(p, i)).filter(c -> !c.status().equals("REJECTED")).toList();
        Map<String, List<CampaignView>> byRound = new TreeMap<>();
        for (CampaignView c : all) byRound.computeIfAbsent(c.roundRef(), k -> new ArrayList<>()).add(c);
        List<RoundRow> rounds = new ArrayList<>();
        for (var en : byRound.entrySet()) {
            var cs = en.getValue();
            var allocs = cs.stream().flatMap(c -> c.allocations().stream()).toList();
            long allocated = allocs.stream().mapToLong(AllocationView::quantity).sum(), delivered = allocs.stream().mapToLong(AllocationView::delivered).sum();
            long unused = allocs.stream().mapToLong(AllocationView::unusedReturned).sum(), off = allocs.stream().mapToLong(AllocationView::writtenOff).sum(), gap = allocs.stream().mapToLong(AllocationView::unaccounted).sum();
            long agg = cs.stream().mapToLong(CampaignView::personsAggregate).sum(), ind = cs.stream().mapToLong(CampaignView::personsIndividual).sum();
            long without = cs.stream().filter(c -> c.denominator() == null).count();
            Long den = without == 0 ? cs.stream().mapToLong(CampaignView::denominator).sum() : null;
            rounds.add(new RoundRow(en.getKey(), cs.size(), cs.stream().filter(c -> c.status().equals("CLOSED")).count(), allocated, delivered, unused, off, gap, agg, ind, den, without,
                percent(agg + ind, den), allocated == 0 ? null : percent(off + gap, allocated)));
        }
        List<ExceptionRow> ex = new ArrayList<>();
        for (CampaignView c : all) {
            for (AllocationView a : c.allocations()) {
                if (!a.reconciled()) continue;
                if (a.writtenOff() > 0) ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), a.allocationId(), a.siteRef(), a.lotRef(), a.quantity(), a.writtenOff(), "WRITTEN_OFF", a.writeOffReason()));
            }
            if (c.status().equals("CLOSED") || c.status().equals("APPROVED")) {
                long open = c.allocations().stream().filter(a -> !a.reconciled()).count();
                if (c.status().equals("APPROVED") && c.endsOn().isBefore(LocalDate.now(ZoneOffset.UTC)) && open > 0)
                    ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), null, null, null, c.allocated(), open, "PC_UNRECONCILED_ALLOCATION", null));
            }
            if (c.reachExceedsDenominator()) ex.add(new ExceptionRow(c.campaignId(), c.campaignRef(), null, null, null, c.denominator(), c.personsAggregate() + c.personsIndividual() - c.denominator(), "PC_REACH_EXCEEDS_DENOMINATOR", null));
        }
        Instant watermark = db.queryForObject("select max(created_at) from pc_delivery where tenant_id=?", (rs, n) -> rs.getObject(1, java.time.OffsetDateTime.class) == null ? null : rs.getObject(1, java.time.OffsetDateTime.class).toInstant(), t);
        audit.record(p, "PREVENTION_REPORT", "pc_campaign", "report", PURPOSE_NAME, "VIEWED");
        return new Report(DEFINITION_VERSION, watermark, Disclosure.freshness(watermark, Instant.now()), rounds, ex);
    }
}
