package com.opeshealth.medisentria.operations;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-21 system monitoring and administration (ServiceIncident). Workflow: detect SLO breach, triage blast radius, apply authorised mitigation, verify recovery and publish
 * the internal incident review. State (DETECTED, TRIAGED, MITIGATED, RECOVERED, REVIEWED) is derived from append-only events.
 * Invariants: no broad patient data in telemetry (every reference is technical; values that look like personal, clinical or financial data are refused before storage);
 * technical administrators hold no clinical or financial purpose, so this module never reads clinical or financial tables and their own services deny them.
 * Separation of duties: the person who applied the mitigation cannot verify the recovery; the review is published by a security administrator.
 * Gaps: incidents are recorded by an SRE (no automatic OpenTelemetry/alerting ingestion yet); resource usage is the current application instance only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MonitoringService {
    static final String PURPOSE_NAME = "system_monitoring";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("sre", "security_admin"), PURPOSE, false);
    public static final Gate.Requirement OPERATE = Gate.Requirement.of(Set.of("sre"), PURPOSE, false);
    public static final Gate.Requirement MITIGATE = Gate.Requirement.of(Set.of("sre"), PURPOSE, true);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("security_admin"), PURPOSE, false);
    static final Set<String> STATUSES = Set.of("DETECTED", "TRIAGED", "MITIGATED", "RECOVERED", "REVIEWED");

    public record EventView(String kind, String ref, String actor, Instant at) {}
    public record IncidentView(UUID incidentId, String serviceRef, String tenantScope, String severity, String metricRef, double sloTarget, double observedValue, double burnRate,
        String status, String blastRadius, Integer affectedServices, String incidentOwner, String mitigation, String changeRef, String mitigatedBy,
        String recoveryRef, Double recoveredValue, String recoveredBy, String reviewRef, String detectedBy, Instant detectedAt, Long minutesToRecover, List<EventView> timeline) {}
    public record ServiceLine(String serviceRef, long incidents, long open, double worstBurnRate, double lowestObservedValue, Double meanMinutesToRecover) {}
    public record Resources(long heapUsedBytes, long heapMaxBytes, int availableProcessors, Double systemLoadAverage, long uptimeSeconds, Instant measuredAt) {}
    public record Report(LocalDate periodStart, LocalDate periodEnd, long incidents, long open, Map<String, Long> bySeverity, List<ServiceLine> services, Resources resources, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public MonitoringService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private record Head(String service, String scope, String severity, String metric, double target, double observed, String by, Instant at) {}
    private record Row(String kind, String blast, Integer affected, String owner, String mitigation, String changeRef, String recoveryRef, Double recovered, String reviewRef, String actor, Instant at) {}

    private static Double dbl(BigDecimal b) { return b == null ? null : b.doubleValue(); }

    private IncidentView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var h = db.query("select service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by,created_at from mon_incident where tenant_id=? and incident_id=?",
            (rs, n) -> new Head(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5).doubleValue(), rs.getBigDecimal(6).doubleValue(), rs.getString(7), rs.getTimestamp(8).toInstant()), t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Head o = h.getFirst();
        var rows = db.query("select kind,blast_radius,affected_services,incident_owner,mitigation,change_ref,recovery_ref,recovered_value,review_ref,actor,occurred_at from mon_event where tenant_id=? and incident_id=? order by seq",
            (rs, n) -> new Row(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), dbl(rs.getBigDecimal(8)), rs.getString(9), rs.getString(10), rs.getTimestamp(11).toInstant()), t, id);
        Row tri = null, mit = null, rec = null, rev = null;
        List<EventView> timeline = new ArrayList<>();
        timeline.add(new EventView("DETECTED", o.metric(), o.by(), o.at()));
        for (Row r : rows) {
            switch (r.kind()) {
                case "TRIAGED" -> { tri = r; timeline.add(new EventView(r.kind(), r.blast(), r.actor(), r.at())); }
                case "MITIGATED" -> { mit = r; timeline.add(new EventView(r.kind(), r.mitigation(), r.actor(), r.at())); }
                case "RECOVERED" -> { rec = r; timeline.add(new EventView(r.kind(), r.recoveryRef(), r.actor(), r.at())); }
                default -> { rev = r; timeline.add(new EventView(r.kind(), r.reviewRef(), r.actor(), r.at())); }
            }
        }
        String status = rev != null ? "REVIEWED" : rec != null ? "RECOVERED" : mit != null ? "MITIGATED" : tri != null ? "TRIAGED" : "DETECTED";
        Long mttr = rec == null ? null : Duration.between(o.at(), rec.at()).toMinutes();
        return new IncidentView(id, o.service(), o.scope(), o.severity(), o.metric(), o.target(), o.observed(), MonitoringRules.burnRate(o.target(), o.observed()), status,
            tri == null ? null : tri.blast(), tri == null ? null : tri.affected(), tri == null ? null : tri.owner(),
            mit == null ? null : mit.mitigation(), mit == null ? null : mit.changeRef(), mit == null ? null : mit.actor(),
            rec == null ? null : rec.recoveryRef(), rec == null ? null : rec.recovered(), rec == null ? null : rec.actor(), rev == null ? null : rev.reviewRef(),
            o.by(), o.at(), mttr, List.copyOf(timeline));
    }

    private RuntimeException reject(Principal p, String action, UUID id, String reason) { return gate.reject(p, action, "mon_incident", id.toString(), PURPOSE_NAME, reason); }

    /** Telemetry references must be technical: anything that looks like personal, clinical or financial data is refused and the refusal audited. */
    private void technical(Principal p, String action, UUID id, String... values) {
        for (String v : values) if (MonitoringRules.looksPersonal(v)) throw reject(p, action, id, "PERSONAL_DATA_IN_TELEMETRY");
    }

    /** Records a detected SLO breach. The observed value must be below the target (no breach, no incident). Replay with the same id and content returns the stored incident. */
    @Transactional
    public IncidentView detect(Principal p, UUID incidentId, String serviceRef, String tenantScope, String severity, String metricRef, Double sloTarget, Double observedValue) {
        gate.require(p, "MONITORING_DETECT", OPERATE);
        Check.required(incidentId, "incidentId"); Check.match(serviceRef, Check.REF, "serviceRef"); Check.match(tenantScope, Check.REF, "tenantScope");
        Check.in(severity, MonitoringRules.SEVERITIES, "severity"); Check.match(metricRef, Check.REF, "metricRef");
        Check.required(sloTarget, "sloTarget"); Check.required(observedValue, "observedValue");
        if (!(sloTarget > 0 && sloTarget < 1)) throw new IllegalArgumentException("Invalid sloTarget");
        if (observedValue < 0 || observedValue > 1) throw new IllegalArgumentException("Invalid observedValue");
        UUID t = p.scope().tenantId();
        var prior = db.query("select service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value from mon_incident where tenant_id=? and incident_id=?",
            (rs, n) -> List.<Object>of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5).doubleValue(), rs.getBigDecimal(6).doubleValue()), t, incidentId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(List.<Object>of(serviceRef, tenantScope, severity, metricRef, sloTarget, observedValue))) return view(p, incidentId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        technical(p, "MONITORING_DETECT", incidentId, serviceRef, tenantScope, metricRef);
        if (!MonitoringRules.breached(sloTarget, observedValue)) throw reject(p, "MONITORING_DETECT", incidentId, "NO_SLO_BREACH");
        db.update("insert into mon_incident(tenant_id,incident_id,service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by) values (?,?,?,?,?,?,?,?,?)",
            t, incidentId, serviceRef, tenantScope, severity, metricRef, BigDecimal.valueOf(sloTarget), BigDecimal.valueOf(observedValue), p.actor());
        audit.record(p, "MONITORING_DETECT", "mon_incident", incidentId.toString(), PURPOSE_NAME, "DETECTED");
        return view(p, incidentId);
    }

    /** Triage: blast radius, number of affected services and the incident owner. */
    @Transactional
    public IncidentView triage(Principal p, UUID id, String blastRadius, Integer affectedServices, String incidentOwner) {
        gate.require(p, "MONITORING_TRIAGE", OPERATE);
        Check.in(blastRadius, MonitoringRules.BLAST_RADII, "blastRadius"); Check.required(affectedServices, "affectedServices"); Check.match(incidentOwner, Check.OPAQUE, "incidentOwner");
        if (affectedServices < 1 || affectedServices > 10000) throw new IllegalArgumentException("Invalid affectedServices");
        IncidentView v = view(p, id);
        if (v.blastRadius() != null) {
            if (v.blastRadius().equals(blastRadius) && affectedServices.equals(v.affectedServices()) && incidentOwner.equals(v.incidentOwner())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_TRIAGED");
        }
        insert(p, id, "TRIAGED", blastRadius, affectedServices, incidentOwner, null, null, null, null, null);
        audit.record(p, "MONITORING_TRIAGE", "mon_incident", id.toString(), PURPOSE_NAME, "TRIAGED");
        return view(p, id);
    }

    /** Applies a mitigation from the authorised list, with a change reference. Step-up required. Only after triage. */
    @Transactional
    public IncidentView mitigate(Principal p, UUID id, String mitigation, String changeRef) {
        gate.require(p, "MONITORING_MITIGATE", MITIGATE);
        Check.match(mitigation, Check.CODE, "mitigation"); Check.match(changeRef, Check.REF, "changeRef");
        IncidentView v = view(p, id);
        if (v.mitigation() != null) {
            if (v.mitigation().equals(mitigation) && v.changeRef().equals(changeRef)) return v;
            throw new FoundationExceptions.Conflict("ALREADY_MITIGATED");
        }
        if (v.status().equals("DETECTED")) throw reject(p, "MONITORING_MITIGATE", id, "NOT_TRIAGED");
        if (!MonitoringRules.MITIGATIONS.contains(mitigation)) throw reject(p, "MONITORING_MITIGATE", id, "MITIGATION_NOT_AUTHORISED");
        technical(p, "MONITORING_MITIGATE", id, changeRef);
        insert(p, id, "MITIGATED", null, null, null, mitigation, changeRef, null, null, null);
        audit.record(p, "MONITORING_MITIGATE", "mon_incident", id.toString(), PURPOSE_NAME, "MITIGATED");
        return view(p, id);
    }

    /** Verifies recovery: the measured value must meet the SLO target again, and the verifier is not the person who applied the mitigation. */
    @Transactional
    public IncidentView verifyRecovery(Principal p, UUID id, String recoveryRef, Double measuredValue) {
        gate.require(p, "MONITORING_VERIFY", OPERATE);
        Check.match(recoveryRef, Check.REF, "recoveryRef"); Check.required(measuredValue, "measuredValue");
        if (measuredValue < 0 || measuredValue > 1) throw new IllegalArgumentException("Invalid measuredValue");
        IncidentView v = view(p, id);
        if (v.recoveryRef() != null) {
            if (v.recoveryRef().equals(recoveryRef) && measuredValue.equals(v.recoveredValue())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_RECOVERED");
        }
        if (v.mitigation() == null) throw reject(p, "MONITORING_VERIFY", id, "NOT_MITIGATED");
        if (p.actor().equals(v.mitigatedBy())) throw reject(p, "MONITORING_VERIFY", id, "VERIFIER_IS_MITIGATOR");
        technical(p, "MONITORING_VERIFY", id, recoveryRef);
        if (!MonitoringRules.recovered(v.sloTarget(), measuredValue)) throw reject(p, "MONITORING_VERIFY", id, "RECOVERY_NOT_DEMONSTRATED");
        insert(p, id, "RECOVERED", null, null, null, null, null, recoveryRef, measuredValue, null);
        audit.record(p, "MONITORING_VERIFY", "mon_incident", id.toString(), PURPOSE_NAME, "RECOVERED");
        return view(p, id);
    }

    /** Publishes the internal incident review (security administrator). Only after verified recovery. */
    @Transactional
    public IncidentView publishReview(Principal p, UUID id, String reviewRef) {
        gate.require(p, "MONITORING_REVIEW", REVIEW);
        Check.match(reviewRef, Check.REF, "reviewRef");
        IncidentView v = view(p, id);
        if (v.reviewRef() != null) { if (v.reviewRef().equals(reviewRef)) return v; throw new FoundationExceptions.Conflict("ALREADY_REVIEWED"); }
        if (v.recoveryRef() == null) throw reject(p, "MONITORING_REVIEW", id, "RECOVERY_NOT_VERIFIED");
        technical(p, "MONITORING_REVIEW", id, reviewRef);
        insert(p, id, "REVIEWED", null, null, null, null, null, null, null, reviewRef);
        audit.record(p, "MONITORING_REVIEW", "mon_incident", id.toString(), PURPOSE_NAME, "REVIEWED");
        return view(p, id);
    }

    private void insert(Principal p, UUID id, String kind, String blast, Integer affected, String owner, String mitigation, String changeRef, String recoveryRef, Double recovered, String reviewRef) {
        db.update("insert into mon_event(tenant_id,incident_id,kind,blast_radius,affected_services,incident_owner,mitigation,change_ref,recovery_ref,recovered_value,review_ref,actor) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, kind, blast, affected, owner, mitigation, changeRef, recoveryRef, recovered == null ? null : BigDecimal.valueOf(recovered), reviewRef, p.actor());
    }

    @Transactional(readOnly = true)
    public IncidentView detail(Principal p, UUID id) { gate.require(p, "MONITORING_READ", READ); return view(p, id); }

    @Transactional(readOnly = true)
    public List<IncidentView> incidents(Principal p, String status, String search, LocalDate periodStart, LocalDate periodEnd) { return Keyset.all((c, n) -> incidentsPage(p, status, search, periodStart, periodEnd, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<IncidentView> incidentsPage(Principal p, String status, String search, LocalDate periodStart, LocalDate periodEnd, String cursor, Integer limit) {
        gate.require(p, "MONITORING_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        return idsPage(p, periodStart, periodEnd, status == null || status.isBlank() ? null : status, q, cursor, limit);
    }

    /** One keyset page of incident views in the period (period, derived status and search run in SQL). */
    private Keyset.Page<IncidentView> idsPage(Principal p, LocalDate from, LocalDate to, String status, String q, String cursor, Integer limit) {
        if (from != null && to != null && to.isBefore(from)) throw new IllegalArgumentException("Invalid periodEnd");
        Timestamp a = from == null ? Timestamp.from(Instant.EPOCH) : Timestamp.from(from.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        Timestamp b = to == null ? Timestamp.from(Instant.parse("9999-01-01T00:00:00Z")) : Timestamp.from(to.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        return Keyset.ofIds(db, "mon_incident", "incident_id", "created_at", " and created_at>=? and created_at<? and (?::text is null or case when exists(select 1 from mon_event e where e.tenant_id=mon_incident.tenant_id and e.incident_id=mon_incident.incident_id and e.kind='REVIEWED') then 'REVIEWED' when exists(select 1 from mon_event e where e.tenant_id=mon_incident.tenant_id and e.incident_id=mon_incident.incident_id and e.kind='RECOVERED') then 'RECOVERED' when exists(select 1 from mon_event e where e.tenant_id=mon_incident.tenant_id and e.incident_id=mon_incident.incident_id and e.kind='MITIGATED') then 'MITIGATED' when exists(select 1 from mon_event e where e.tenant_id=mon_incident.tenant_id and e.incident_id=mon_incident.incident_id and e.kind='TRIAGED') then 'TRIAGED' else 'DETECTED' end=?) and (?='' or strpos(lower(service_ref),?)>0 or strpos(lower(metric_ref),?)>0 or strpos(lower(tenant_scope),?)>0)", p.scope().tenantId(), new Object[] { a, b, status, status, q, q, q, q }, cursor, limit, i -> view(p, i));
    }

    /** SLO burn rate, availability and resource usage. Mean time to recover is null where nothing recovered (missing is never zero); the watermark is null when nothing was recorded. */
    @Transactional(readOnly = true)
    public Report report(Principal p, LocalDate periodStart, LocalDate periodEnd) {
        gate.require(p, "MONITORING_REPORT", READ);
        UUID t = p.scope().tenantId();
        if (periodStart != null && periodEnd != null && periodEnd.isBefore(periodStart)) throw new IllegalArgumentException("Invalid periodEnd");
        Timestamp a = periodStart == null ? Timestamp.from(Instant.EPOCH) : Timestamp.from(periodStart.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        Timestamp b = periodEnd == null ? Timestamp.from(Instant.parse("9999-01-01T00:00:00Z")) : Timestamp.from(periodEnd.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
        // Incidents of one service with the same severity and the same measured breach count together; the burn rate is worked out by the same rule as for a single incident.
        class Line { long n, open, recovered, minutes; double burn = Double.NEGATIVE_INFINITY, low = Double.POSITIVE_INFINITY; }
        Map<String, Line> lines = new TreeMap<>(); Map<String, Long> bySeverity = new TreeMap<>();
        for (String s : MonitoringRules.SEVERITIES) bySeverity.put(s, 0L);
        db.query("select i.service_ref,i.severity,i.slo_target,i.observed_value,count(*),count(*) filter (where r.at is null and v.incident_id is null),count(r.at),coalesce(sum(trunc(extract(epoch from (r.at-i.created_at))/60)),0) from mon_incident i"
            + " left join (select incident_id,max(occurred_at) as at from mon_event where tenant_id=? and kind='RECOVERED' group by incident_id) r on r.incident_id=i.incident_id"
            + " left join (select distinct incident_id from mon_event where tenant_id=? and kind='REVIEWED') v on v.incident_id=i.incident_id where i.tenant_id=? and i.created_at>=? and i.created_at<? group by 1,2,3,4",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                Line l = lines.computeIfAbsent(rs.getString(1), k -> new Line());
                double target = rs.getBigDecimal(3).doubleValue(), observed = rs.getBigDecimal(4).doubleValue();
                l.n += rs.getLong(5); l.open += rs.getLong(6); l.recovered += rs.getLong(7); l.minutes += rs.getLong(8);
                l.burn = Math.max(l.burn, MonitoringRules.burnRate(target, observed)); l.low = Math.min(l.low, observed);
                bySeverity.merge(rs.getString(2), rs.getLong(5), Long::sum);
            }, t, t, t, a, b);
        long all = lines.values().stream().mapToLong(l -> l.n).sum(), open = lines.values().stream().mapToLong(l -> l.open).sum();
        var services = lines.entrySet().stream().map(e -> { Line l = e.getValue(); return new ServiceLine(e.getKey(), l.n, l.open, l.burn, l.low, l.recovered == 0 ? null : (double) l.minutes / l.recovered); }).toList();
        var rt = Runtime.getRuntime();
        double load = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
        Resources res = new Resources(rt.totalMemory() - rt.freeMemory(), rt.maxMemory(), rt.availableProcessors(), load < 0 ? null : load,
            ManagementFactory.getRuntimeMXBean().getUptime() / 1000, Instant.now());
        var wm = db.query("select greatest((select max(occurred_at) from mon_event where tenant_id=?),(select max(created_at) from mon_incident where tenant_id=?))", (rs, n) -> rs.getTimestamp(1), t, t);
        Instant watermark = wm.isEmpty() || wm.getFirst() == null ? null : wm.getFirst().toInstant();
        return new Report(periodStart, periodEnd, all, open, bySeverity, services, res, watermark);
    }
}
