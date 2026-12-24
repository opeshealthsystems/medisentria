package com.opeshealth.medisentria.logistics;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.logistics.ColdChainRules.Limits;
import com.opeshealth.medisentria.logistics.ColdChainRules.SensorState;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-14 cold chain monitoring. Workflow: ingest a calibrated sensor reading, detect an approved product-specific excursion, ask the lot's source owner to quarantine, review the disposition and
 * reconcile. Invariants: no universal temperature rule (limits are per product, proposed by one person and approved by a different one with step-up; an unapproved product is stored but never
 * concluded); an unknown or uncalibrated sensor raises an alert and concludes nothing; a quarantine is a request to the source owner, never an automatic release or discard; a disposition
 * (RELEASE, DISCARD, RETEST) is decided by someone other than the person who requested the quarantine, with step-up; the source owner reconciles. Gap: readings arrive through this API (no
 * device gateway); stock itself is held by the source owner's own system and only referenced here.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ColdChainService {
    static final Set<String> PURPOSE = Set.of("cold_chain_monitoring");
    public static final Gate.Requirement OFFICER = Gate.Requirement.of(Set.of("cold_chain_officer"), PURPOSE, false);
    public static final Gate.Requirement DISPOSE = Gate.Requirement.of(Set.of("cold_chain_officer"), PURPOSE, true);
    public static final Gate.Requirement OWNER = Gate.Requirement.of(Set.of("stock_owner"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("government_reviewer", "report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("cold_chain_officer", "stock_owner", "government_reviewer", "report_reviewer"), PURPOSE, false);

    public record SensorView(String sensorRef, String locationRef, String calibrationRef, LocalDate calibratedUntil, String calibrationState, Instant lastReadingAt, String freshness) {}
    public record LotView(UUID lotId, String lotRef, String productRef, String locationRef, String sourceOwner) {}
    public record PolicyView(UUID policyId, String productRef, String versionLabel, BigDecimal minC, BigDecimal maxC, int maxMinutesOutside, String proposedBy, String state, String approvedBy, String approvalRef) {}
    public record ReadingView(UUID readingId, String sensorRef, String lotRef, BigDecimal reading, String unit, Instant observedAt, Instant receivedAt, String sensorState, String calibrationRef,
        String policyVersion, String assessment, UUID excursionId) {}
    public record AlertView(String sensorRef, String assessment, Instant lastObservedAt, long readings) {}
    public record QuarantineView(UUID requestId, String reasonCode, String requestedBy, String addressedTo, Instant requestedAt, String state, String ref, String reasonOfDecline, String respondedBy) {}
    public record DispositionView(String decision, String basisRef, String actor, Instant at) {}
    public record ExcursionView(UUID excursionId, String lotRef, String productRef, String sensorRef, String locationRef, String sourceOwner, String policyVersion, BigDecimal minC, BigDecimal maxC,
        int maxMinutesOutside, Instant detectedAt, String state, List<QuarantineView> quarantines, List<DispositionView> dispositions, String executionRef, Long minutesToDisposition, List<ReadingView> readings) {}
    public record Report(long readings, long notAssessed, long excursions, long openExcursions, long awaitingQuarantineRequest, long openQuarantines, long released, long discarded, long retestPending, long reconciled,
        long unknownSensorAlerts, long uncalibratedSensorAlerts, long sensorsWithOpenAlert, long sensorsSilent, long sensorsNeverReported, long dispositioned, Long averageMinutesToDisposition) {}

    public record LinkView(UUID linkId, String locationRef, UUID facilityRef, String proposedBy, String state, String decidedBy, String approvalRef) {}
    /** Cold-chain figures for a set of facilities. A null watermark means the facilities have no governed location link with any reading: unknown, never zero. */
    public record FacilityFigures(Instant watermark, long openExcursions, long openQuarantines) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public ColdChainService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static Instant micros(Instant i) { return i.truncatedTo(ChronoUnit.MICROS); }

    // ---- registry ----------------------------------------------------------------------------------------------------------------------------------------------------------------

    /** Rows read per step when walking back through an outside-range run (a batch size, not a cap on the run). */
    private static final int RUN_BATCH = 1000;

    @Transactional
    public SensorView registerSensor(Principal p, String sensorRef, String locationRef) {
        gate.require(p, "COLDCHAIN_SENSOR_REGISTER", OFFICER);
        Check.match(sensorRef, Check.OPAQUE, "sensorRef"); Check.match(locationRef, Check.OPAQUE, "locationRef");
        UUID t = p.scope().tenantId();
        var prior = db.queryForList("select location_ref from cc_sensor where tenant_id=? and sensor_ref=?", String.class, t, sensorRef);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(locationRef)) return sensor(p, sensorRef); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        db.update("insert into cc_sensor(tenant_id,sensor_ref,location_ref,registered_by) values (?,?,?,?)", t, sensorRef, locationRef, p.actor());
        audit.record(p, "COLDCHAIN_SENSOR_REGISTER", "cc_sensor", sensorRef, "cold_chain_monitoring", "REGISTERED");
        return sensor(p, sensorRef);
    }

    @Transactional
    public SensorView recordCalibration(Principal p, UUID calibrationId, String sensorRef, String calibrationRef, LocalDate validFrom, LocalDate validUntil) {
        gate.require(p, "COLDCHAIN_CALIBRATION_RECORD", OFFICER);
        Check.required(calibrationId, "calibrationId"); Check.match(sensorRef, Check.OPAQUE, "sensorRef"); Check.match(calibrationRef, Check.REF, "calibrationRef");
        Check.required(validFrom, "validFrom"); Check.required(validUntil, "validUntil");
        if (validUntil.isBefore(validFrom)) throw new IllegalArgumentException("Invalid validUntil");
        UUID t = p.scope().tenantId();
        if (db.queryForList("select 1 from cc_sensor where tenant_id=? and sensor_ref=?", Integer.class, t, sensorRef).isEmpty()) throw new FoundationExceptions.Missing();
        var prior = db.query("select sensor_ref,calibration_ref,valid_from,valid_until from cc_calibration where tenant_id=? and calibration_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate() }, t, calibrationId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(sensorRef) && o[1].equals(calibrationRef) && o[2].equals(validFrom) && o[3].equals(validUntil)) return sensor(p, sensorRef); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        db.update("insert into cc_calibration(tenant_id,calibration_id,sensor_ref,calibration_ref,valid_from,valid_until,recorded_by) values (?,?,?,?,?,?,?)", t, calibrationId, sensorRef, calibrationRef, validFrom, validUntil, p.actor());
        audit.record(p, "COLDCHAIN_CALIBRATION_RECORD", "cc_sensor", sensorRef, "cold_chain_monitoring", "RECORDED");
        return sensor(p, sensorRef);
    }

    private SensorView sensor(Principal p, String sensorRef) {
        UUID t = p.scope().tenantId();
        var r = db.query("select s.location_ref,(select max(received_at) from cc_reading x where x.tenant_id=s.tenant_id and x.sensor_ref=s.sensor_ref) from cc_sensor s where s.tenant_id=? and s.sensor_ref=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant() }, t, sensorRef);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        LocalDate today = LocalDate.now();
        var cal = db.query("select calibration_ref,valid_from,valid_until from cc_calibration where tenant_id=? and sensor_ref=? and valid_from<=? and valid_until>=? order by seq desc limit 1",
            (rs, n) -> new Object[] { rs.getString(1), rs.getDate(3).toLocalDate(), rs.getDate(2).toLocalDate() }, t, sensorRef, today, today);
        Instant last = (Instant) r.getFirst()[1];
        return new SensorView(sensorRef, (String) r.getFirst()[0], cal.isEmpty() ? null : (String) cal.getFirst()[0], cal.isEmpty() ? null : (LocalDate) cal.getFirst()[1], cal.isEmpty() ? SensorState.UNCALIBRATED.name() : SensorState.CALIBRATED.name(),
            last, ColdChainRules.freshness(last, Instant.now()));
    }

    /** The source owner of a lot is the person who registers it. */
    @Transactional
    public LotView registerLot(Principal p, UUID lotId, String lotRef, String productRef, String locationRef) {
        gate.require(p, "COLDCHAIN_LOT_REGISTER", OWNER);
        Check.required(lotId, "lotId"); Check.match(lotRef, Check.OPAQUE, "lotRef"); Check.match(productRef, Check.OPAQUE, "productRef"); Check.match(locationRef, Check.OPAQUE, "locationRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select lot_ref,product_ref,location_ref from cc_lot where tenant_id=? and lot_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, lotId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(lotRef) && o[1].equals(productRef) && o[2].equals(locationRef)) return lot(p, lotId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from cc_lot where tenant_id=? and lot_ref=?", Integer.class, t, lotRef).isEmpty()) throw new FoundationExceptions.Conflict("LOT_REF_EXISTS");
        db.update("insert into cc_lot(tenant_id,lot_id,lot_ref,product_ref,location_ref,source_owner) values (?,?,?,?,?,?)", t, lotId, lotRef, productRef, locationRef, p.actor());
        audit.record(p, "COLDCHAIN_LOT_REGISTER", "cc_lot", lotId.toString(), "cold_chain_monitoring", "REGISTERED");
        return lot(p, lotId);
    }

    private LotView lot(Principal p, UUID lotId) {
        var r = db.query("select lot_ref,product_ref,location_ref,source_owner from cc_lot where tenant_id=? and lot_id=?", (rs, n) -> new LotView(lotId, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), p.scope().tenantId(), lotId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    // ---- governed facility links -------------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * Links a cold-chain location (the free text on sensors and lots) to a registered, activated facility, or (facility null) withdraws its link. Nothing changes until a different person
     * approves, because a link decides whose dashboard shows the location's excursions. A location can carry one current link: the latest approved decision.
     */
    @Transactional
    public LinkView proposeLink(Principal p, UUID linkId, String locationRef, UUID facilityRef) {
        gate.require(p, "COLDCHAIN_LINK_PROPOSE", OFFICER);
        Check.required(linkId, "linkId"); Check.match(locationRef, Check.OPAQUE, "locationRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select location_ref,facility_ref from cc_location_link where tenant_id=? and link_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class) }, t, linkId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(locationRef) && Objects.equals(o[1], facilityRef)) return link(p, linkId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (db.queryForList("select 1 from (select location_ref from cc_sensor where tenant_id=? union select location_ref from cc_lot where tenant_id=?) x where location_ref=?", Integer.class, t, t, locationRef).isEmpty())
            throw gate.reject(p, "COLDCHAIN_LINK_PROPOSE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "LOCATION_UNKNOWN");
        if (facilityRef != null && !facilityActive(t, facilityRef)) throw gate.reject(p, "COLDCHAIN_LINK_PROPOSE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "FACILITY_NOT_ACTIVE");
        if (facilityRef == null && currentLinkOf(t, locationRef) == null) throw gate.reject(p, "COLDCHAIN_LINK_PROPOSE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "NO_CURRENT_LINK");
        db.update("insert into cc_location_link(tenant_id,link_id,location_ref,facility_ref,proposed_by) values (?,?,?,?,?)", t, linkId, locationRef, facilityRef, p.actor());
        audit.record(p, "COLDCHAIN_LINK_PROPOSE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "PROPOSED");
        return link(p, linkId);
    }

    /** Approval by a reviewer with step-up who did not propose the link. A later approved link for the same location replaces the earlier one. */
    @Transactional
    public LinkView decideLink(Principal p, UUID linkId, String decision, String approvalRef) {
        gate.require(p, "COLDCHAIN_LINK_DECIDE", APPROVE);
        Check.required(linkId, "linkId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        LinkView v = link(p, linkId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.proposedBy())) throw gate.reject(p, "COLDCHAIN_LINK_DECIDE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "PROPOSER_CANNOT_APPROVE");
        if (target.equals("APPROVED") && v.facilityRef() != null && !facilityActive(p.scope().tenantId(), v.facilityRef()))
            throw gate.reject(p, "COLDCHAIN_LINK_DECIDE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", "FACILITY_NOT_ACTIVE");
        db.update("insert into cc_location_link_decision(tenant_id,link_id,decision,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), linkId, target, approvalRef, p.actor());
        audit.record(p, "COLDCHAIN_LINK_DECIDE", "cc_location_link", linkId.toString(), "cold_chain_monitoring", target);
        return link(p, linkId);
    }

    private boolean facilityActive(UUID t, UUID facilityRef) {
        return !db.queryForList("select 1 from (select distinct on (facility_ref) facility_ref,state from facility_event where tenant_id=? and facility_ref=? order by facility_ref,revision desc,seq desc) x where state='ACTIVATED'",
            Integer.class, t, facilityRef).isEmpty();
    }

    /** The facility a location is currently linked to (latest approved decision), or null when it has none or the latest approved decision withdrew the link. */
    private UUID currentLinkOf(UUID t, String locationRef) {
        var r = db.queryForList("select l.facility_ref from cc_location_link l join cc_location_link_decision d on d.tenant_id=l.tenant_id and d.link_id=l.link_id and d.decision='APPROVED'"
            + " where l.tenant_id=? and l.location_ref=? order by d.seq desc limit 1", UUID.class, t, locationRef);
        return r.isEmpty() ? null : r.getFirst();
    }

    private LinkView link(Principal p, UUID id) {
        var r = db.query("select l.location_ref,l.facility_ref,l.proposed_by,d.decision,d.actor,d.approval_ref from cc_location_link l left join cc_location_link_decision d on d.tenant_id=l.tenant_id and d.link_id=l.link_id where l.tenant_id=? and l.link_id=?",
            (rs, n) -> new LinkView(id, rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4) == null ? "PROPOSED" : rs.getString(4), rs.getString(5), rs.getString(6)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional(readOnly = true)
    public Keyset.Page<LinkView> linksPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_LINK_LIST", READ);
        return Keyset.ofIds(db, "cc_location_link", "link_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> link(p, i));
    }

    /** Current approved link per location, restricted to these facilities (an empty set reads nothing). */
    private static final String LINKED = "with cur as (select distinct on (l.location_ref) l.location_ref,l.facility_ref from cc_location_link l join cc_location_link_decision d on d.tenant_id=l.tenant_id and d.link_id=l.link_id and d.decision='APPROVED'"
        + " where l.tenant_id=? order by l.location_ref,d.seq desc), mine as (select location_ref from cur where facility_ref = any(?::uuid[])) ";

    /**
     * Open excursions and open quarantines at the locations governed-linked to exactly these facilities, for roll-up dashboards that enforce their own authorisation. An excursion belongs to the
     * location of its lot as linked today. A reading belongs to the location of its lot (the same attribution as its excursions), whatever location its sensor is registered at. Facilities without any approved link, or whose linked locations never reported, give a null watermark (no data, never zero).
     */
    @Transactional(readOnly = true)
    public FacilityFigures figuresForFacilities(Principal p, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        UUID[] fac = (facilities == null ? Set.<UUID>of() : facilities).toArray(UUID[]::new);
        if (fac.length == 0) return new FacilityFigures(null, 0, 0);
        java.sql.Timestamp mark = db.queryForObject(LINKED + "select max(r.received_at) from cc_reading r join cc_lot l on l.tenant_id=r.tenant_id and l.lot_ref=r.lot_ref where r.tenant_id=? and l.location_ref in (select location_ref from mine)",
            java.sql.Timestamp.class, t, fac, t);
        if (mark == null) return new FacilityFigures(null, 0, 0);
        long open = 0, quarantine = 0;
        for (var g : states(t, LINKED + ", ex as (select e.excursion_id,e.detected_at from cc_excursion e join cc_lot l on l.tenant_id=e.tenant_id and l.lot_id=e.lot_id where e.tenant_id=? and l.location_ref in (select location_ref from mine)),", t, fac, t)) {
            if (!ColdChainRules.RECONCILED.equals(g.state())) open += g.excursions();
            if (ColdChainRules.openQuarantine(g.state())) quarantine += g.excursions();
        }
        return new FacilityFigures(mark.toInstant(), open, quarantine);
    }

    /** Excursions of one state: how many, how many have a final disposition, and the whole minutes from detection to it, added up. */
    private record StateGroup(String state, long excursions, long dispositioned, long minutes) {}
    /** The state of every excursion of the CTE "ex" (excursion_id, detected_at), worked out in one pass by the same rule as a single record ({@link ColdChainRules#state}). with: the CTEs up to and including ex; args: their values. */
    private List<StateGroup> states(UUID t, String with, Object... args) {
        List<Object> binds = new ArrayList<>(Arrays.asList(args)); binds.addAll(List.of(t, t, t));
        return db.query(with + " q as (select distinct on (q.excursion_id) q.excursion_id,coalesce(s.state,'REQUESTED') as st from cc_quarantine_request q join ex on ex.excursion_id=q.excursion_id"
            + " left join cc_quarantine_response s on s.tenant_id=q.tenant_id and s.request_id=q.request_id where q.tenant_id=? order by q.excursion_id,q.seq desc),"
            + " d as (select d.excursion_id,(array_agg(d.decision order by d.seq desc))[1] as last,(array_agg(d.occurred_at order by d.seq) filter (where d.decision in ('RELEASE','DISCARD')))[1] as done from cc_disposition d join ex on ex.excursion_id=d.excursion_id"
            + " where d.tenant_id=? group by d.excursion_id),"
            + " r as (select distinct r.excursion_id from cc_reconciliation r join ex on ex.excursion_id=r.excursion_id where r.tenant_id=?)"
            + " select q.st,d.last,r.excursion_id is not null,count(*),count(d.done),coalesce(sum(greatest(0,trunc(extract(epoch from (d.done-ex.detected_at))/60))),0)"
            + " from ex left join q on q.excursion_id=ex.excursion_id left join d on d.excursion_id=ex.excursion_id left join r on r.excursion_id=ex.excursion_id group by 1,2,3",
            (rs, n) -> new StateGroup(ColdChainRules.state(rs.getString(1), rs.getString(2), rs.getBoolean(3)), rs.getLong(4), rs.getLong(5), rs.getLong(6)), binds.toArray());
    }

    // ---- product policies --------------------------------------------------------------------------------------------------------------------------------------------------------

    @Transactional
    public PolicyView proposePolicy(Principal p, UUID policyId, String productRef, String versionLabel, BigDecimal minC, BigDecimal maxC, int maxMinutesOutside) {
        gate.require(p, "COLDCHAIN_POLICY_PROPOSE", OFFICER);
        Check.required(policyId, "policyId"); Check.match(productRef, Check.OPAQUE, "productRef"); Check.match(versionLabel, Check.CODE, "versionLabel");
        if (!ColdChainRules.validLimits(minC, maxC, maxMinutesOutside)) throw new IllegalArgumentException("Invalid limits");
        UUID t = p.scope().tenantId();
        var prior = db.query("select product_ref,version_label,min_c,max_c,max_minutes_outside from cc_policy where tenant_id=? and policy_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5) }, t, policyId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(productRef) && o[1].equals(versionLabel) && same((BigDecimal) o[2], minC) && same((BigDecimal) o[3], maxC) && (int) o[4] == maxMinutesOutside) return policy(p, policyId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from cc_policy where tenant_id=? and product_ref=? and version_label=?", Integer.class, t, productRef, versionLabel).isEmpty()) throw new FoundationExceptions.Conflict("POLICY_VERSION_EXISTS");
        db.update("insert into cc_policy(tenant_id,policy_id,product_ref,version_label,min_c,max_c,max_minutes_outside,proposed_by) values (?,?,?,?,?,?,?,?)", t, policyId, productRef, versionLabel, minC, maxC, maxMinutesOutside, p.actor());
        audit.record(p, "COLDCHAIN_POLICY_PROPOSE", "cc_policy", policyId.toString(), "cold_chain_monitoring", "PROPOSED");
        return policy(p, policyId);
    }
    private static boolean same(BigDecimal a, BigDecimal b) { return a == null ? b == null : b != null && a.compareTo(b) == 0; }

    /** Approval is by a reviewer with step-up who did not propose the limits. Approving a newer version supersedes the earlier one for that product. */
    @Transactional
    public PolicyView decidePolicy(Principal p, UUID policyId, String decision, String approvalRef) {
        gate.require(p, "COLDCHAIN_POLICY_DECIDE", APPROVE);
        Check.required(policyId, "policyId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        PolicyView v = policy(p, policyId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.proposedBy())) throw gate.reject(p, "COLDCHAIN_POLICY_DECIDE", "cc_policy", policyId.toString(), "cold_chain_monitoring", "PROPOSER_CANNOT_APPROVE");
        db.update("insert into cc_policy_decision(tenant_id,policy_id,decision,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), policyId, target, approvalRef, p.actor());
        audit.record(p, "COLDCHAIN_POLICY_DECIDE", "cc_policy", policyId.toString(), "cold_chain_monitoring", target);
        return policy(p, policyId);
    }

    private PolicyView policy(Principal p, UUID id) {
        var r = db.query("select q.product_ref,q.version_label,q.min_c,q.max_c,q.max_minutes_outside,q.proposed_by,d.decision,d.actor,d.approval_ref from cc_policy q left join cc_policy_decision d on d.tenant_id=q.tenant_id and d.policy_id=q.policy_id where q.tenant_id=? and q.policy_id=?",
            (rs, n) -> new PolicyView(id, rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5), rs.getString(6), rs.getString(7) == null ? "PROPOSED" : rs.getString(7), rs.getString(8), rs.getString(9)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    // ---- readings ----------------------------------------------------------------------------------------------------------------------------------------------------------------

    private ReadingView readingView(Principal p, UUID id) {
        var r = db.query("select sensor_ref,lot_ref,reading,unit,observed_at,received_at,sensor_state,calibration_ref,policy_version,assessment,excursion_id from cc_reading where tenant_id=? and reading_id=?", (rs, n) -> readingRow(rs, id), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }
    private static ReadingView readingRow(java.sql.ResultSet rs, UUID id) throws java.sql.SQLException {
        return new ReadingView(id, rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getObject(11, UUID.class));
    }

    /** Stores a reading and assesses it. Alerts and "not assessed" are results, never silence; an excursion is concluded only from a calibrated sensor against an approved product policy. */
    @Transactional
    public ReadingView ingest(Principal p, UUID readingId, String sensorRef, String lotRef, BigDecimal reading, String unit, Instant observedAt) {
        gate.require(p, "COLDCHAIN_READING_INGEST", OFFICER);
        Check.required(readingId, "readingId"); Check.match(sensorRef, Check.OPAQUE, "sensorRef"); Check.match(lotRef, Check.OPAQUE, "lotRef"); Check.required(reading, "reading"); Check.in(unit, Set.of("CEL"), "unit"); Check.required(observedAt, "observedAt");
        if (reading.compareTo(BigDecimal.valueOf(-100)) < 0 || reading.compareTo(BigDecimal.valueOf(100)) > 0) throw new IllegalArgumentException("Invalid reading");
        if (observedAt.isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) throw new IllegalArgumentException("Invalid observedAt");
        UUID t = p.scope().tenantId();
        var prior = db.query("select sensor_ref,lot_ref,reading,unit,observed_at from cc_reading where tenant_id=? and reading_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, t, readingId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(sensorRef) && o[1].equals(lotRef) && same((BigDecimal) o[2], reading) && o[3].equals(unit) && o[4].equals(micros(observedAt))) return readingView(p, readingId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        boolean registered = !db.queryForList("select 1 from cc_sensor where tenant_id=? and sensor_ref=?", Integer.class, t, sensorRef).isEmpty();
        LocalDate day = observedAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        var cal = registered ? db.query("select calibration_ref,valid_from,valid_until from cc_calibration where tenant_id=? and sensor_ref=? and valid_from<=? and valid_until>=? order by seq desc limit 1",
            (rs, n) -> new Object[] { rs.getString(1), rs.getDate(2).toLocalDate(), rs.getDate(3).toLocalDate() }, t, sensorRef, day, day) : List.<Object[]>of();
        SensorState state = ColdChainRules.sensorState(registered, day, cal.isEmpty() ? null : (LocalDate) cal.getFirst()[1], cal.isEmpty() ? null : (LocalDate) cal.getFirst()[2]);
        var lot = db.query("select lot_id,product_ref from cc_lot where tenant_id=? and lot_ref=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, lotRef);
        UUID policyId = null; String policyVersion = null; Limits limits = null;
        if (!lot.isEmpty()) {
            var pol = db.query("select q.policy_id,q.version_label,q.min_c,q.max_c,q.max_minutes_outside from cc_policy q join cc_policy_decision d on d.tenant_id=q.tenant_id and d.policy_id=q.policy_id and d.decision='APPROVED' where q.tenant_id=? and q.product_ref=? order by d.seq desc limit 1",
                (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), new Limits(rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5)) }, t, lot.getFirst()[1]);
            if (!pol.isEmpty()) { policyId = (UUID) pol.getFirst()[0]; policyVersion = (String) pol.getFirst()[1]; limits = (Limits) pol.getFirst()[2]; }
        }
        Instant outsideSince = null;
        if (state == SensorState.CALIBRATED && limits != null) {
            // The outside-range run is read back page by page until it ends, so a long run is never cut short (a cap would shorten the time outside and could hide an excursion).
            Timestamp before = Timestamp.from(micros(observedAt));
            boolean ended = false;
            while (!ended) {
                var earlier = db.query("select observed_at,assessment from cc_reading where tenant_id=? and sensor_ref=? and lot_ref=? and observed_at<? order by observed_at desc limit ?",
                    (rs, n) -> new Object[] { rs.getTimestamp(1), rs.getString(2) }, t, sensorRef, lotRef, before, RUN_BATCH);
                for (Object[] e : earlier) { if (!ColdChainRules.continuesOutsideRun((String) e[1])) { ended = true; break; } outsideSince = ((Timestamp) e[0]).toInstant(); before = (Timestamp) e[0]; }
                if (earlier.size() < RUN_BATCH) ended = true;
            }
        }
        String assessment = ColdChainRules.assess(state, limits, reading, observedAt, outsideSince);
        UUID excursionId = null;
        boolean newExcursion = false;
        if (ColdChainRules.EXCURSION.equals(assessment)) {
            var open = db.queryForList("select e.excursion_id from cc_excursion e where e.tenant_id=? and e.lot_id=? and e.sensor_ref=? and not exists (select 1 from cc_reconciliation r where r.tenant_id=e.tenant_id and r.excursion_id=e.excursion_id) order by e.detected_at desc limit 1",
                UUID.class, t, lot.getFirst()[0], sensorRef);
            if (open.isEmpty()) { excursionId = UUID.randomUUID(); newExcursion = true; } else excursionId = open.getFirst();
        }
        db.update("insert into cc_reading(tenant_id,reading_id,sensor_ref,lot_ref,reading,unit,observed_at,sensor_state,calibration_ref,policy_id,policy_version,assessment,excursion_id,recorded_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, readingId, sensorRef, lotRef, reading, unit, Timestamp.from(micros(observedAt)), state.name(), cal.isEmpty() ? null : cal.getFirst()[0], policyId, policyVersion, assessment, excursionId, p.actor());
        if (newExcursion) db.update("insert into cc_excursion(tenant_id,excursion_id,lot_id,sensor_ref,policy_id,first_reading_id,detected_by) values (?,?,?,?,?,?,?)", t, excursionId, lot.getFirst()[0], sensorRef, policyId, readingId, p.actor());
        audit.record(p, "COLDCHAIN_READING_INGEST", "cc_reading", readingId.toString(), "cold_chain_monitoring", assessment);
        return readingView(p, readingId);
    }

    @Transactional(readOnly = true)
    public List<ReadingView> readings(Principal p, String sensorRef) { return readingsPage(p, sensorRef, null, 100).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReadingView> readingsPage(Principal p, String sensorRef, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_READ", READ);
        if (sensorRef != null) Check.match(sensorRef, Check.OPAQUE, "sensorRef");
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        return Keyset.page(db.query("select sensor_ref,lot_ref,reading,unit,observed_at,received_at,sensor_state,calibration_ref,policy_version,assessment,excursion_id,reading_id from cc_reading where tenant_id=? and (?::text is null or sensor_ref=?) and "
            + Keyset.seek("observed_at", "reading_id") + Keyset.order("observed_at", "reading_id") + "limit ?",
            Keyset.keyed((rs, n) -> readingRow(rs, rs.getObject(12, UUID.class)), "observed_at", "reading_id"), Keyset.binds(after, size, p.scope().tenantId(), sensorRef, sensorRef)), size);
    }

    /** Sensors whose latest reading is an alert (unknown or uncalibrated). An alert stays open until a later reading from that sensor is trusted. */
    private List<AlertView> alertList(UUID t) {
        // Only sensors that ever raised an alert can have an open one: their latest reading is read by index, however many readings the others sent.
        return db.query("select a.sensor_ref,l.assessment,l.observed_at,a.cnt from (select sensor_ref,count(*) as cnt from cc_reading where tenant_id=? and assessment like 'ALERT_%' group by sensor_ref) a"
            + " cross join lateral (select r.assessment,r.observed_at from cc_reading r where r.tenant_id=? and r.sensor_ref=a.sensor_ref order by r.observed_at desc,r.received_at desc limit 1) l where l.assessment like 'ALERT_%' order by l.observed_at desc",
            (rs, n) -> new AlertView(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getLong(4)), t, t);
    }
    @Transactional(readOnly = true)
    public List<AlertView> alerts(Principal p) { gate.require(p, "COLDCHAIN_READ", READ); return alertList(p.scope().tenantId()); }

    /** Every sensor, read page by page; the web reads sensorsPage. */
    @Transactional(readOnly = true)
    public List<SensorView> sensors(Principal p) { return Keyset.all((c, n) -> sensorsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<SensorView> sensorsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_READ", READ);
        var after = Keyset.afterRef(cursor);
        int size = Keyset.size(limit);
        // Newest first like every other list, so a sensor registered a moment ago is on the first page; the reference breaks ties.
        var rows = db.query("select sensor_ref, created_at from cc_sensor where tenant_id=? and " + Keyset.seekRef("created_at", "sensor_ref") + " order by created_at desc, sensor_ref desc limit ?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getObject(2, java.time.OffsetDateTime.class).toInstant() }, Keyset.binds(after, size, p.scope().tenantId()));
        var pg = Keyset.refPage(rows, size, r -> (Instant) r[1], r -> (String) r[0]);
        return new Keyset.Page<>(pg.items().stream().map(r -> sensor(p, (String) r[0])).toList(), pg.nextCursor());
    }
    @Transactional(readOnly = true)
    public List<LotView> lots(Principal p) { return lotsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<LotView> lotsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_READ", READ);
        return Keyset.ofIds(db, "cc_lot", "lot_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> lot(p, i));
    }
    @Transactional(readOnly = true)
    public List<PolicyView> policies(Principal p) { return policiesPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<PolicyView> policiesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_READ", READ);
        return Keyset.ofIds(db, "cc_policy", "policy_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> policy(p, i));
    }

    // ---- excursions --------------------------------------------------------------------------------------------------------------------------------------------------------------

    private ExcursionView excursion(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select l.lot_ref,l.product_ref,e.sensor_ref,l.location_ref,l.source_owner,q.version_label,q.min_c,q.max_c,q.max_minutes_outside,e.detected_at from cc_excursion e join cc_lot l on l.tenant_id=e.tenant_id and l.lot_id=e.lot_id join cc_policy q on q.tenant_id=e.tenant_id and q.policy_id=e.policy_id where e.tenant_id=? and e.excursion_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getInt(9), rs.getTimestamp(10).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var qs = db.query("select q.request_id,q.reason_code,q.requested_by,q.addressed_to,q.created_at,s.state,s.ref,s.reason_code,s.actor from cc_quarantine_request q left join cc_quarantine_response s on s.tenant_id=q.tenant_id and s.request_id=q.request_id where q.tenant_id=? and q.excursion_id=? order by q.seq",
            (rs, n) -> new QuarantineView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6) == null ? "REQUESTED" : rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)), t, id);
        var ds = db.query("select decision,basis_ref,actor,occurred_at from cc_disposition where tenant_id=? and excursion_id=? order by seq", (rs, n) -> new DispositionView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), t, id);
        var exec = db.queryForList("select execution_ref from cc_reconciliation where tenant_id=? and excursion_id=?", String.class, t, id);
        var finalAt = db.query("select occurred_at from cc_disposition where tenant_id=? and excursion_id=? and decision in ('RELEASE','DISCARD') order by seq limit 1", (rs, n) -> rs.getTimestamp(1).toInstant(), t, id);
        var rd = db.query("select sensor_ref,lot_ref,reading,unit,observed_at,received_at,sensor_state,calibration_ref,policy_version,assessment,excursion_id,reading_id from cc_reading where tenant_id=? and excursion_id=? order by observed_at limit 100", (rs, n) -> readingRow(rs, rs.getObject(12, UUID.class)), t, id);
        String state = ColdChainRules.state(qs.isEmpty() ? null : qs.getLast().state(), ds.isEmpty() ? null : ds.getLast().decision(), !exec.isEmpty());
        Instant detected = (Instant) o[9];
        return new ExcursionView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], (BigDecimal) o[6], (BigDecimal) o[7], (int) o[8], detected, state, qs, ds, exec.isEmpty() ? null : exec.getFirst(),
            ColdChainRules.minutesToDisposition(detected, finalAt.isEmpty() ? null : finalAt.getFirst()), rd);
    }

    @Transactional(readOnly = true)
    public ExcursionView detail(Principal p, UUID id) { gate.require(p, "COLDCHAIN_READ", READ); return excursion(p, id); }

    @Transactional(readOnly = true)
    public List<ExcursionView> excursions(Principal p) { return excursionsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ExcursionView> excursionsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COLDCHAIN_LIST", READ);
        return Keyset.ofIds(db, "cc_excursion", "excursion_id", "detected_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> excursion(p, i));
    }

    /** A request to the lot's source owner to quarantine. It changes nothing in stock: the owner confirms or declines. */
    @Transactional
    public ExcursionView requestQuarantine(Principal p, UUID id, UUID requestId, String reasonCode) {
        gate.require(p, "COLDCHAIN_QUARANTINE_REQUEST", OFFICER);
        Check.required(requestId, "requestId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        ExcursionView v = excursion(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select excursion_id,reason_code from cc_quarantine_request where tenant_id=? and request_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, requestId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(reasonCode)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!(v.state().equals(ColdChainRules.DETECTED) || v.state().equals(ColdChainRules.QUARANTINE_DECLINED))) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        db.update("insert into cc_quarantine_request(tenant_id,request_id,excursion_id,reason_code,requested_by,addressed_to) values (?,?,?,?,?,?)", t, requestId, id, reasonCode, p.actor(), v.sourceOwner());
        audit.record(p, "COLDCHAIN_QUARANTINE_REQUEST", "cc_excursion", id.toString(), "cold_chain_monitoring", "REQUESTED");
        return excursion(p, id);
    }

    /** Only the lot's source owner answers the request: confirm with a reference to where the lot is held, or decline with a reason. */
    @Transactional
    public ExcursionView respondQuarantine(Principal p, UUID id, String decision, String ref, String reasonCode) {
        gate.require(p, "COLDCHAIN_QUARANTINE_RESPOND", OWNER);
        Check.in(decision, Set.of("CONFIRM", "DECLINE"), "decision");
        if (decision.equals("CONFIRM")) Check.match(ref, Check.REF, "ref"); else Check.match(reasonCode, Check.CODE, "reasonCode");
        ExcursionView v = excursion(p, id);
        if (!p.actor().equals(v.sourceOwner())) throw gate.reject(p, "COLDCHAIN_QUARANTINE_RESPOND", "cc_excursion", id.toString(), "cold_chain_monitoring", "NOT_SOURCE_OWNER");
        String target = decision.equals("CONFIRM") ? "CONFIRMED" : "DECLINED";
        if (v.quarantines().isEmpty()) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        QuarantineView q = v.quarantines().getLast();
        if (q.state().equals(target) && v.dispositions().isEmpty()) return v;
        if (!q.state().equals("REQUESTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        db.update("insert into cc_quarantine_response(tenant_id,request_id,state,ref,reason_code,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), q.requestId(), target, target.equals("CONFIRMED") ? ref : null, target.equals("DECLINED") ? reasonCode : null, p.actor());
        audit.record(p, "COLDCHAIN_QUARANTINE_RESPOND", "cc_excursion", id.toString(), "cold_chain_monitoring", target);
        return excursion(p, id);
    }

    /** RELEASE, DISCARD or RETEST: a human decision with step-up, by someone other than the person who requested the quarantine, and only for a lot the owner has put in quarantine. */
    @Transactional
    public ExcursionView dispose(Principal p, UUID id, String decision, String basisRef) {
        gate.require(p, "COLDCHAIN_DISPOSE", DISPOSE);
        Check.in(decision, Set.of("RELEASE", "DISCARD", "RETEST"), "decision"); Check.match(basisRef, Check.REF, "basisRef");
        ExcursionView v = excursion(p, id);
        if (!v.dispositions().isEmpty()) { DispositionView d = v.dispositions().getLast(); if (d.decision().equals(decision) && d.basisRef().equals(basisRef)) return v; }
        if (!ColdChainRules.awaitingDisposition(v.state())) throw gate.reject(p, "COLDCHAIN_DISPOSE", "cc_excursion", id.toString(), "cold_chain_monitoring", "QUARANTINE_NOT_CONFIRMED");
        QuarantineView q = v.quarantines().getLast();
        if (p.actor().equals(q.requestedBy())) throw gate.reject(p, "COLDCHAIN_DISPOSE", "cc_excursion", id.toString(), "cold_chain_monitoring", "REQUESTER_CANNOT_DISPOSE");
        db.update("insert into cc_disposition(tenant_id,excursion_id,decision,basis_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, decision, basisRef, p.actor());
        audit.record(p, "COLDCHAIN_DISPOSE", "cc_excursion", id.toString(), "cold_chain_monitoring", decision);
        return excursion(p, id);
    }

    /** The source owner records that the final disposition was carried out in their own stock records. */
    @Transactional
    public ExcursionView reconcile(Principal p, UUID id, String executionRef) {
        gate.require(p, "COLDCHAIN_RECONCILE", OWNER);
        Check.match(executionRef, Check.REF, "executionRef");
        ExcursionView v = excursion(p, id);
        if (!p.actor().equals(v.sourceOwner())) throw gate.reject(p, "COLDCHAIN_RECONCILE", "cc_excursion", id.toString(), "cold_chain_monitoring", "NOT_SOURCE_OWNER");
        if (v.state().equals(ColdChainRules.RECONCILED)) return v;
        if (!ColdChainRules.finalDisposition(v.state())) throw gate.reject(p, "COLDCHAIN_RECONCILE", "cc_excursion", id.toString(), "cold_chain_monitoring", "DISPOSITION_NOT_FINAL");
        db.update("insert into cc_reconciliation(tenant_id,excursion_id,execution_ref,actor) values (?,?,?,?)", p.scope().tenantId(), id, executionRef, p.actor());
        audit.record(p, "COLDCHAIN_RECONCILE", "cc_excursion", id.toString(), "cold_chain_monitoring", "RECONCILED");
        return excursion(p, id);
    }

    /** Excursions, open quarantines, unknown-sensor alerts and time to disposition. Missing is never zero: the average is null until a disposition exists, and a sensor that never reported is counted separately. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "COLDCHAIN_REPORT", READ);
        UUID t = p.scope().tenantId();
        var groups = states(t, "with ex as (select excursion_id,detected_at from cc_excursion where tenant_id=?),", t);
        Map<String, Long> by = new HashMap<>();
        long all = 0, dispositioned = 0, minutes = 0;
        for (var g : groups) { by.merge(g.state(), g.excursions(), Long::sum); all += g.excursions(); dispositioned += g.dispositioned(); minutes += g.minutes(); }
        java.util.function.ToLongFunction<String> of = x -> by.getOrDefault(x, 0L);
        long openQ = by.entrySet().stream().filter(e -> ColdChainRules.openQuarantine(e.getKey())).mapToLong(Map.Entry::getValue).sum();
        Long avg = dispositioned == 0 ? null : Math.round((double) minutes / dispositioned);
        Map<String, Long> read = new HashMap<>();
        db.query("select assessment,count(*) from cc_reading where tenant_id=? group by assessment", (org.springframework.jdbc.core.RowCallbackHandler) rs -> read.put(rs.getString(1), rs.getLong(2)), t);
        long[] sensors = db.queryForObject("select count(*) filter (where x.last < ?),count(*) filter (where x.last is null) from (select (select max(r.received_at) from cc_reading r where r.tenant_id=s.tenant_id and r.sensor_ref=s.sensor_ref) as last from cc_sensor s where s.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, Timestamp.from(Instant.now().minus(ColdChainRules.SILENT_AFTER)), t);
        return new Report(read.values().stream().mapToLong(Long::longValue).sum(), read.getOrDefault("NO_APPROVED_POLICY", 0L), all, all - of.applyAsLong(ColdChainRules.RECONCILED), of.applyAsLong(ColdChainRules.DETECTED) + of.applyAsLong(ColdChainRules.QUARANTINE_DECLINED),
            openQ, of.applyAsLong(ColdChainRules.RELEASED), of.applyAsLong(ColdChainRules.DISCARDED), of.applyAsLong(ColdChainRules.RETEST_PENDING), of.applyAsLong(ColdChainRules.RECONCILED),
            read.getOrDefault("ALERT_UNKNOWN_SENSOR", 0L), read.getOrDefault("ALERT_UNCALIBRATED_SENSOR", 0L), alertList(t).size(), sensors[0], sensors[1], dispositioned, avg);
    }
}
