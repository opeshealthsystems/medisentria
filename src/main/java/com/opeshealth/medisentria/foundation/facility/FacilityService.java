package com.opeshealth.medisentria.foundation.facility;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-03 facility registration and verification. Search the authority registry, submit licence and representative,
 * resolve duplicates or corrections, approve the link, activate. No parallel official registry and no invented
 * identifiers. An unverified or expired facility is never eligible to send official reports.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class FacilityService {
    static final Pattern GEO_CODE = Pattern.compile("[A-Z0-9][A-Z0-9_.-]{1,39}");
    static final Pattern OFFICIAL_CODE = Pattern.compile("[A-Z0-9][A-Z0-9_.-]{2,49}");
    static final Pattern SUSPEND_REASON = Pattern.compile("[A-Z][A-Z0-9_]{2,59}");
    static final Set<String> STATES = Set.of("SUBMITTED", "DUPLICATE_FLAGGED", "REJECTED", "APPROVED", "ACTIVATED", "SUSPENDED");
    public static final Gate.Requirement REGISTRAR = Gate.Requirement.of(Set.of("facility_registrar"), Set.of("registry_management"), false);
    public static final Gate.Requirement STEWARD = Gate.Requirement.of(Set.of("registry_steward", "government_reviewer"), Set.of("registry_management"), true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("facility_registrar", "registry_steward", "government_reviewer"), Set.of("registry_management"), false);

    public record SubmitCommand(UUID facilityRef, int revision, String officialCode, String licenceRef, LocalDate licenceExpiry, String geographyCode, String representativeRef) {}
    public record FacilityView(UUID facilityRef, int revision, String officialCode, String state, String registryBasis, LocalDate licenceExpiry,
                               long daysToLicenceExpiry, String geographyCode, boolean eligibleForOfficialReports, String submittedBy,
                               String licenceRef, String representativeRef) {}
    public record QueuePage(List<FacilityView> items, String nextCursor) {}
    /** Pending review states: awaiting review, possible duplicate, approved but not yet activated. */
    public static final Set<String> QUEUE_STATES = Set.of("SUBMITTED", "DUPLICATE_FLAGGED", "APPROVED");
    public static final Gate.Requirement REVIEW_QUEUE = Gate.Requirement.of(Set.of("registry_steward", "government_reviewer"), Set.of("registry_management"), false);
    public record Report(List<FacilityView> verified, List<FacilityView> licenceExpiringWithin60Days) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final FacilityRegistryPort registry;
    private final GeographyService geography;
    public FacilityService(JdbcTemplate db, Gate gate, AuditService audit, FacilityRegistryPort registry, GeographyService geography) {
        this.db = db; this.gate = gate; this.audit = audit; this.registry = registry; this.geography = geography;
    }

    private static final String VIEW = "select s.facility_ref,s.revision,s.official_code,s.registry_basis,s.licence_expiry,s.geography_code,s.submitted_by,s.licence_ref,s.representative_ref,s.submitted_at,"
        + " (select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1) as state"
        + " from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)";
    private static final org.springframework.jdbc.core.RowMapper<FacilityView> MAP = (rs, i) -> {
        LocalDate expiry = rs.getDate("licence_expiry").toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), expiry);
        String state = rs.getString("state");
        return new FacilityView(rs.getObject("facility_ref", UUID.class), rs.getInt("revision"), rs.getString("official_code"), state,
            rs.getString("registry_basis"), expiry, days, rs.getString("geography_code"), "ACTIVATED".equals(state) && days >= 0, rs.getString("submitted_by"),
            rs.getString("licence_ref"), rs.getString("representative_ref"));
    };

    @Transactional
    public FacilityView submit(Principal p, SubmitCommand c) {
        gate.require(p, "FACILITY_SUBMIT", REGISTRAR);
        Check.required(c, "command"); Check.required(c.facilityRef(), "facilityRef"); Check.required(c.licenceExpiry(), "licenceExpiry");
        Check.match(c.officialCode(), OFFICIAL_CODE, "officialCode"); Check.match(c.licenceRef(), Check.REF, "licenceRef");
        Check.match(c.representativeRef(), Check.REF, "representativeRef"); Check.match(c.geographyCode(), GEO_CODE, "geographyCode");
        if (c.revision() < 1) throw new IllegalArgumentException("Invalid revision");
        String res = c.facilityRef().toString();
        var existing = db.query("select official_code,licence_ref,licence_expiry,geography_code,representative_ref from facility_submission where tenant_id=? and facility_ref=? and revision=?",
            (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate().toString(), rs.getString(4), rs.getString(5)}, p.scope().tenantId(), c.facilityRef(), c.revision());
        if (!existing.isEmpty()) {
            String[] old = existing.getFirst();
            if (old[0].equals(c.officialCode()) && old[1].equals(c.licenceRef()) && old[2].equals(c.licenceExpiry().toString()) && old[3].equals(c.geographyCode()) && old[4].equals(c.representativeRef())) return view(p, c.facilityRef());
            throw new FoundationExceptions.Conflict("REVISION_ALREADY_EXISTS");
        }
        var current = db.query("select max(revision) from facility_submission where tenant_id=? and facility_ref=?", (rs, i) -> rs.getInt(1), p.scope().tenantId(), c.facilityRef());
        int latest = current.isEmpty() ? 0 : current.getFirst();
        if (c.revision() != latest + 1) throw new FoundationExceptions.Conflict("REVISION_OUT_OF_SEQUENCE");
        if (latest > 0 && "ACTIVATED".equals(state(p, c.facilityRef()))) throw gate.reject(p, "FACILITY_SUBMIT", "facility", res, "registry_management", "SUSPEND_BEFORE_CORRECTION");
        var record = registry.lookup(c.officialCode());
        if (record.isEmpty()) throw gate.reject(p, "FACILITY_SUBMIT", "facility", res, "registry_management", "UNKNOWN_OFFICIAL_CODE");
        if (c.licenceExpiry().isBefore(LocalDate.now())) throw gate.reject(p, "FACILITY_SUBMIT", "facility", res, "registry_management", "LICENCE_EXPIRED");
        if (!geography.isCodeEffective(p.scope(), c.geographyCode(), LocalDate.now())) throw gate.reject(p, "FACILITY_SUBMIT", "facility", res, "registry_management", "GEOGRAPHY_NOT_EFFECTIVE");
        db.update("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.facilityRef(), c.revision(), c.officialCode(), record.get().authorityRef(), record.get().basis(), c.licenceRef(),
            java.sql.Date.valueOf(c.licenceExpiry()), c.geographyCode(), c.representativeRef(), p.actor());
        var duplicate = db.query("select s.facility_ref from facility_submission s where s.tenant_id=? and s.official_code=? and s.facility_ref<>?"
            + " and (select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1)<>'REJECTED' limit 1",
            (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), c.officialCode(), c.facilityRef());
        db.update("insert into facility_event(tenant_id,facility_ref,revision,state,related_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), c.facilityRef(), c.revision(),
            duplicate.isEmpty() ? "SUBMITTED" : "DUPLICATE_FLAGGED", duplicate.isEmpty() ? null : duplicate.getFirst(), p.actor());
        audit.record(p, "FACILITY_SUBMIT", "facility", res, "registry_management", duplicate.isEmpty() ? "SUBMITTED" : "DUPLICATE_FLAGGED", String.valueOf(c.revision()));
        return view(p, c.facilityRef());
    }

    /** A flagged duplicate can only be rejected (optionally pointing at the facility it duplicates); it can never be kept. */
    @Transactional
    public FacilityView resolveDuplicate(Principal p, UUID facilityRef) {
        gate.require(p, "FACILITY_RESOLVE_DUPLICATE", STEWARD);
        FacilityView f = view(p, facilityRef);
        if ("REJECTED".equals(f.state())) return f;
        if (!"DUPLICATE_FLAGGED".equals(f.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + f.state());
        UUID related = db.queryForObject("select related_ref from facility_event where tenant_id=? and facility_ref=? and state='DUPLICATE_FLAGGED' order by seq desc limit 1", UUID.class, p.scope().tenantId(), facilityRef);
        db.update("insert into facility_event(tenant_id,facility_ref,revision,state,related_ref,reason_code,actor) values (?,?,?,?,?,?,?)", p.scope().tenantId(), facilityRef, f.revision(), "REJECTED", related, "DUPLICATE_OFFICIAL_CODE", p.actor());
        audit.record(p, "FACILITY_RESOLVE_DUPLICATE", "facility", facilityRef.toString(), "registry_management", "REJECTED_DUPLICATE", String.valueOf(f.revision()));
        return view(p, facilityRef);
    }

    @Transactional
    public FacilityView approve(Principal p, UUID facilityRef) {
        gate.require(p, "FACILITY_APPROVE", STEWARD);
        FacilityView f = view(p, facilityRef);
        if ("APPROVED".equals(f.state()) || "ACTIVATED".equals(f.state())) return f;
        String res = facilityRef.toString();
        if (f.submittedBy().equals(p.actor())) throw gate.reject(p, "FACILITY_APPROVE", "facility", res, "registry_management", "SELF_APPROVAL");
        if ("DUPLICATE_FLAGGED".equals(f.state())) throw gate.reject(p, "FACILITY_APPROVE", "facility", res, "registry_management", "UNRESOLVED_DUPLICATE");
        if (!"SUBMITTED".equals(f.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + f.state());
        if (f.daysToLicenceExpiry() < 0) throw gate.reject(p, "FACILITY_APPROVE", "facility", res, "registry_management", "LICENCE_EXPIRED");
        if (!geography.isCodeEffective(p.scope(), f.geographyCode(), LocalDate.now())) throw gate.reject(p, "FACILITY_APPROVE", "facility", res, "registry_management", "GEOGRAPHY_NOT_EFFECTIVE");
        db.update("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,?,?,?)", p.scope().tenantId(), facilityRef, f.revision(), "APPROVED", p.actor());
        audit.record(p, "FACILITY_APPROVE", "facility", res, "registry_management", "APPROVED", String.valueOf(f.revision()));
        return view(p, facilityRef);
    }

    @Transactional
    public FacilityView activate(Principal p, UUID facilityRef) {
        gate.require(p, "FACILITY_ACTIVATE", STEWARD);
        FacilityView f = view(p, facilityRef);
        if ("ACTIVATED".equals(f.state())) return f;
        if (!"APPROVED".equals(f.state())) throw gate.reject(p, "FACILITY_ACTIVATE", "facility", facilityRef.toString(), "registry_management", "NOT_APPROVED");
        db.update("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,?,?,?)", p.scope().tenantId(), facilityRef, f.revision(), "ACTIVATED", p.actor());
        audit.record(p, "FACILITY_ACTIVATE", "facility", facilityRef.toString(), "registry_management", "ACTIVATED", String.valueOf(f.revision()));
        return view(p, facilityRef);
    }

    /**
     * Suspend an activated facility (licence or verification concern). Suspension removes eligibility for official reports
     * immediately and is the only way to open a correction revision of an activated facility; the correction must then be
     * re-approved by someone other than its submitter and re-activated.
     */
    @Transactional
    public FacilityView suspend(Principal p, UUID facilityRef, String reasonCode) {
        gate.require(p, "FACILITY_SUSPEND", STEWARD);
        Check.match(reasonCode, SUSPEND_REASON, "reasonCode");
        FacilityView f = view(p, facilityRef);
        if ("SUSPENDED".equals(f.state())) return f;
        if (!"ACTIVATED".equals(f.state())) throw gate.reject(p, "FACILITY_SUSPEND", "facility", facilityRef.toString(), "registry_management", "FACILITY_NOT_ACTIVATED");
        db.update("insert into facility_event(tenant_id,facility_ref,revision,state,reason_code,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), facilityRef, f.revision(), "SUSPENDED", reasonCode, p.actor());
        audit.record(p, "FACILITY_SUSPEND", "facility", facilityRef.toString(), "registry_management", "SUSPENDED", String.valueOf(f.revision()));
        return view(p, facilityRef);
    }

    /** {@code name}: the name the facility is published under for citizens, or its official code when none was published. */
    public record AreaFacility(UUID facilityRef, String officialCode, String geographyCode, String name) {}
    private static final String AREA_FACILITY = "select s.facility_ref,s.official_code,s.geography_code,coalesce((select c.name from mh_centre c where c.tenant_id=s.tenant_id and c.facility_id=s.facility_ref order by c.seq desc limit 1),s.official_code) from facility_submission s";

    /** Internal (not exposed over HTTP): activated facilities with the administrative area each is registered in, for roll-up hierarchies. Authorisation is the caller's. */
    @Transactional(readOnly = true)
    public List<AreaFacility> activeFacilityAreas(com.opeshealth.medisentria.Scope scope) {
        DatabaseScope.bind(db, scope);
        return db.query(AREA_FACILITY + " where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)"
            + " and (select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.revision desc, e.seq desc limit 1)='ACTIVATED' order by s.official_code",
            (rs, i) -> new AreaFacility(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), scope.tenantId());
    }

    /** Internal (not exposed over HTTP): the latest registered code and area of the named facilities in any state. Authorisation is the caller's. */
    @Transactional(readOnly = true)
    public List<AreaFacility> facilityAreas(com.opeshealth.medisentria.Scope scope, Collection<UUID> refs) {
        DatabaseScope.bind(db, scope);
        return db.query(AREA_FACILITY + " where s.tenant_id=? and s.facility_ref = any(?::uuid[]) and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) order by s.official_code",
            (rs, i) -> new AreaFacility(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), scope.tenantId(), refs.toArray(UUID[]::new));
    }

    public static final int MAX_PAGE_SIZE = 500;
    private static final int EXPORT_BATCH = 1000;
    private static final String FILTERED = "select * from (" + VIEW + ") v where (cast(? as varchar) is null or v.state=?) and (cast(? as varchar) is null or v.geography_code=?)";
    private static final String NARROWED = ListFilter.period("v.submitted_at") + "and (cast(? as varchar) is null or position(? in lower(v.official_code))>0 or position(? in lower(v.geography_code))>0)";

    /**
     * Register listing (latest revision of every facility in the tenant), filtered by state and geography code in SQL before
     * paging, so a match is never hidden behind an unrelated page cut. Pages are 0-based, ordered by official code.
     */
    @Transactional(readOnly = true)
    public List<FacilityView> register(Principal p, String state, String geographyCode, int page, int size) { return register(p, state, geographyCode, ListFilter.NONE, page, size); }
    /** As above, also narrowed by the day the latest revision was submitted and by official or area code. */
    @Transactional(readOnly = true)
    public List<FacilityView> register(Principal p, String state, String geographyCode, ListFilter filter, int page, int size) {
        gate.require(p, "FACILITY_READ", READ);
        String st = blank(state) == null ? filter.status() : state, geo = blank(geographyCode);
        if (st != null && !STATES.contains(st)) throw new IllegalArgumentException("Invalid state");
        if (geo != null) Check.match(geo, GEO_CODE, "geographyCode");
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) throw new IllegalArgumentException("Invalid page");
        DatabaseScope.bind(db, p.scope());
        List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), st, st, geo, geo));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        binds.addAll(Arrays.asList(filter.search(), filter.search(), filter.search(), size, (long) page * size));
        return db.query(FILTERED + NARROWED + " order by v.official_code, v.facility_ref limit ? offset ?", MAP, binds.toArray());
    }
    @Transactional(readOnly = true)
    public List<FacilityView> register(Principal p, String state, String geographyCode) { return register(p, state, geographyCode, 0, MAX_PAGE_SIZE); }
    /**
     * Reviewer queue: facilities whose latest revision is awaiting review, flagged as a possible duplicate or approved but not
     * activated, oldest submission first. The state filter is applied in SQL before the cap; the cursor is the last row's
     * (submitted_at, facility_ref) so pages never skip or repeat rows.
     */
    @Transactional(readOnly = true)
    public QueuePage reviewQueue(Principal p, String state, String cursor, int limit) {
        gate.require(p, "FACILITY_REVIEW_QUEUE", REVIEW_QUEUE);
        String st = blank(state);
        if (st != null && !QUEUE_STATES.contains(st)) throw new IllegalArgumentException("Invalid state");
        if (limit < 1 || limit > 200) throw new IllegalArgumentException("Invalid limit");
        java.sql.Timestamp afterAt = null; UUID afterRef = null;
        if (blank(cursor) != null) {
            String[] parts = cursor.split("~", 2);
            try { afterAt = java.sql.Timestamp.from(java.time.Instant.parse(parts[0])); afterRef = UUID.fromString(parts[1]); }
            catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid cursor"); }
        }
        DatabaseScope.bind(db, p.scope());
        var rows = db.query("select * from (" + VIEW + ") v where v.state in ('SUBMITTED','DUPLICATE_FLAGGED','APPROVED') and (cast(? as varchar) is null or v.state=?)"
                + " and (cast(? as timestamptz) is null or (v.submitted_at, v.facility_ref) > (cast(? as timestamptz), cast(? as uuid))) order by v.submitted_at, v.facility_ref limit ?",
            (rs, i) -> new Object[]{MAP.mapRow(rs, i), rs.getObject("submitted_at", java.time.OffsetDateTime.class).toInstant()},
            p.scope().tenantId(), st, st, afterAt, afterAt, afterRef, limit + 1);
        boolean more = rows.size() > limit;
        var page = more ? rows.subList(0, limit) : rows;
        List<FacilityView> items = page.stream().map(r -> (FacilityView) r[0]).toList();
        String next = more ? page.getLast()[1] + "~" + items.getLast().facilityRef() : null;
        return new QueuePage(items, next);
    }
    private static String blank(String v) { return v == null || v.isBlank() ? null : v; }

    /**
     * Governed CSV export of the whole facility register, read in batches so nothing is silently truncated. Contains
     * registry facts only (no representative or submitter identities); every export is audited with its row count.
     */
    @Transactional
    public String exportCsv(Principal p) {
        gate.require(p, "FACILITY_EXPORT", READ);
        DatabaseScope.bind(db, p.scope());
        StringBuilder out = new StringBuilder("facility_ref,revision,official_code,state,registry_basis,licence_expiry,geography_code,eligible_for_official_reports\n");
        long total = 0;
        for (long offset = 0; ; offset += EXPORT_BATCH) {
            var rows = db.query("select * from (" + VIEW + ") v order by v.official_code, v.facility_ref limit ? offset ?", MAP, p.scope().tenantId(), EXPORT_BATCH, offset);
            for (FacilityView f : rows) out.append(f.facilityRef()).append(',').append(f.revision()).append(',').append(csv(f.officialCode())).append(',').append(csv(f.state()))
                .append(',').append(csv(f.registryBasis())).append(',').append(f.licenceExpiry()).append(',').append(csv(f.geographyCode())).append(',').append(f.eligibleForOfficialReports()).append('\n');
            total += rows.size();
            if (rows.size() < EXPORT_BATCH) break;
        }
        audit.record(p, "FACILITY_EXPORT", "facility_register", p.scope().tenantId().toString(), "registry_management", "EXPORTED_" + total);
        return out.toString();
    }
    public static String csv(String v) {
        if (v == null) return "";
        String safe = (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) ? "'" + v : v;
        return safe.contains(",") || safe.contains("\"") || safe.contains("\n") ? "\"" + safe.replace("\"", "\"\"") + "\"" : safe;
    }

    @Transactional(readOnly = true)
    public FacilityView get(Principal p, UUID facilityRef) {
        gate.require(p, "FACILITY_READ", READ);
        return view(p, facilityRef);
    }

    /** Report: verified facilities and licence expiry. */
    @Transactional(readOnly = true)
    public Report report(Principal p) { return report(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    /** Verified facilities whose activation falls in the period; licences are always those expiring in the coming 60 days. */
    @Transactional(readOnly = true)
    public Report report(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        gate.require(p, "FACILITY_REPORT", READ);
        DatabaseScope.bind(db, p.scope());
        // Predicates run in SQL and nothing is cut off, so an eligible or expiring facility is never missing from the report.
        String active = "select * from (" + VIEW + ") v where v.state='ACTIVATED' and v.licence_expiry>=current_date";
        String activated = "(select max(a.occurred_at) from facility_event a where a.tenant_id=? and a.facility_ref=v.facility_ref and a.state='ACTIVATED')";
        Object[] w = period.periodBinds();
        java.util.UUID t = p.scope().tenantId();
        var verified = w[0] == null && w[2] == null ? db.query(active + " order by v.official_code, v.facility_ref", MAP, t)
            : db.query(active + com.opeshealth.medisentria.foundation.ListFilter.period(activated) + "order by v.official_code, v.facility_ref", MAP, t, w[0], t, w[1], w[2], t, w[3]);
        var expiring = db.query("select * from (" + VIEW + ") v where v.state='ACTIVATED' and v.licence_expiry<=current_date+60 order by v.licence_expiry, v.official_code", MAP, p.scope().tenantId());
        return new Report(verified, expiring);
    }

    private String state(Principal p, UUID ref) {
        var rows = db.queryForList("select state from facility_event where tenant_id=? and facility_ref=? order by seq desc limit 1", String.class, p.scope().tenantId(), ref);
        return rows.isEmpty() ? null : rows.getFirst();
    }
    private FacilityView view(Principal p, UUID ref) {
        DatabaseScope.bind(db, p.scope());
        var rows = db.query(VIEW + " and s.facility_ref=?", MAP, p.scope().tenantId(), ref);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
}
