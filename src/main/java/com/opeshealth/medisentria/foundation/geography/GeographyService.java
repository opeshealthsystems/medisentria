package com.opeshealth.medisentria.foundation.geography;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-01 national administrative geography (Cameroon only). Versions and units are immutable; publication is an event.
 * Previous boundaries are retained for historical reporting; a new version can only take effect after the latest one.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class GeographyService {
    static final Pattern GEO_CODE = Pattern.compile("[A-Z0-9][A-Z0-9_.-]{1,39}");
    static final Map<String, String> PARENT_LEVEL = Map.of("REGION", "", "DISTRICT", "REGION", "HEALTH_AREA", "DISTRICT");
    public static final Gate.Requirement STEWARD = Gate.Requirement.of(Set.of("registry_steward"), Set.of("registry_management"), false);
    public static final Gate.Requirement REVIEWER = Gate.Requirement.of(Set.of("government_reviewer"), Set.of("registry_management"), true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("registry_steward", "government_reviewer", "facility_registrar", "tenant_admin"), Set.of("registry_management", "foundation_administration"), false);

    public record UnitInput(String level, String code, String name, String parentCode, LocalDate validFrom, LocalDate validTo) {}
    public record ImportCommand(UUID versionId, String countryCode, String authorityRef, LocalDate effectiveFrom, List<UnitInput> units) {}
    public record VersionView(UUID versionId, String countryCode, String authorityRef, LocalDate effectiveFrom, String status, int unitCount, String importedBy) {}
    public record UnitView(String level, String code, String name, String parentCode, LocalDate validFrom, LocalDate validTo) {}
    public record Comparison(UUID versionId, UUID againstVersionId, List<String> added, List<String> removed, List<String> changed) {}
    public record Report(List<VersionView> versions, long unmappedFacilities, List<UUID> unmappedFacilityRefs) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public GeographyService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    @Transactional
    public VersionView importVersion(Principal p, ImportCommand c) {
        gate.require(p, "GEOGRAPHY_IMPORT", STEWARD);
        Check.required(c, "command"); Check.required(c.versionId(), "versionId"); Check.required(c.effectiveFrom(), "effectiveFrom");
        Check.match(c.authorityRef(), Check.REF, "authorityRef");
        if (c.units() == null || c.units().isEmpty() || c.units().size() > 5000) throw new IllegalArgumentException("Invalid units");
        String res = c.versionId().toString();
        String country = com.opeshealth.medisentria.foundation.settings.CountryProfile.current().countryCode();
        if (!country.equals(c.countryCode())) throw gate.reject(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "COUNTRY_NOT_PERMITTED");
        Map<String, UnitInput> byCode = new HashMap<>();
        for (UnitInput u : c.units()) {
            Check.required(u, "unit"); Check.match(u.code(), GEO_CODE, "code"); Check.text(u.name(), 200, "name");
            Check.in(u.level(), PARENT_LEVEL.keySet(), "level"); Check.required(u.validFrom(), "validFrom");
            if (u.validTo() != null && !u.validTo().isAfter(u.validFrom())) throw gate.reject(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "INVALID_UNIT_PERIOD");
            if (byCode.put(u.code(), u) != null) throw gate.reject(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "DUPLICATE_CODE_IN_VERSION");
        }
        for (UnitInput u : c.units()) {
            String required = PARENT_LEVEL.get(u.level());
            if (required.isEmpty()) {
                if (u.parentCode() != null) throw gate.reject(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "ORPHANED_PARENT");
            } else {
                UnitInput parent = u.parentCode() == null ? null : byCode.get(u.parentCode());
                if (parent == null || !parent.level().equals(required)) throw gate.reject(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "ORPHANED_PARENT");
            }
        }
        String hash = sourceHash(c);
        var existing = db.query("select authority_ref,effective_from,source_hash from geography_version where tenant_id=? and version_id=?",
            (rs, i) -> new String[]{rs.getString(1), rs.getDate(2).toLocalDate().toString(), rs.getString(3)}, p.scope().tenantId(), c.versionId());
        if (!existing.isEmpty()) {
            String[] old = existing.getFirst();
            if (old[2].equals(hash) && old[0].equals(c.authorityRef()) && old[1].equals(c.effectiveFrom().toString())) return version(p.scope(), c.versionId());
            throw new FoundationExceptions.Conflict("VERSION_ID_REUSED");
        }
        db.update("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.versionId(), country, c.authorityRef(), java.sql.Date.valueOf(c.effectiveFrom()), hash, p.actor());
        db.batchUpdate("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from,valid_to) values (?,?,?,?,?,?,?,?)",
            c.units().stream().map(u -> new Object[]{p.scope().tenantId(), c.versionId(), u.code(), u.level(), u.name().trim(), u.parentCode(),
                java.sql.Date.valueOf(u.validFrom()), u.validTo() == null ? null : java.sql.Date.valueOf(u.validTo())}).toList());
        audit.record(p, "GEOGRAPHY_IMPORT", "geography_version", res, "registry_management", "IMPORTED");
        return version(p.scope(), c.versionId());
    }

    @Transactional
    public VersionView publish(Principal p, UUID versionId, String approvalRef) {
        gate.require(p, "GEOGRAPHY_PUBLISH", REVIEWER);
        Check.match(approvalRef, Check.REF, "approvalRef");
        VersionView v = version(p.scope(), versionId);
        if ("PUBLISHED".equals(v.status())) return v; // idempotent
        if (v.importedBy().equals(p.actor())) throw gate.reject(p, "GEOGRAPHY_PUBLISH", "geography_version", versionId.toString(), "registry_management", "SELF_APPROVAL");
        LocalDate latest = db.queryForObject("select max(v.effective_from) from geography_version v where v.tenant_id=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED')",
            (rs, i) -> rs.getDate(1) == null ? null : rs.getDate(1).toLocalDate(), p.scope().tenantId());
        if (latest != null && !v.effectiveFrom().isAfter(latest)) {
            throw gate.reject(p, "GEOGRAPHY_PUBLISH", "geography_version", versionId.toString(), "registry_management", "OVERLAPPING_EFFECTIVE_VERSION");
        }
        db.update("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), versionId, "PUBLISHED", p.actor(), approvalRef);
        audit.record(p, "GEOGRAPHY_PUBLISH", "geography_version", versionId.toString(), "registry_management", "PUBLISHED");
        return version(p.scope(), versionId);
    }

    /** Compare a version with the latest published version that takes effect before it. */
    @Transactional(readOnly = true)
    public Comparison compare(Principal p, UUID versionId) {
        gate.require(p, "GEOGRAPHY_COMPARE", READ);
        VersionView v = version(p.scope(), versionId);
        var base = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.version_id<>? and v.effective_from<=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc limit 1",
            (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), versionId, java.sql.Date.valueOf(v.effectiveFrom()));
        Map<String, UnitView> now = units(p.scope(), versionId);
        Map<String, UnitView> before = base.isEmpty() ? Map.of() : units(p.scope(), base.getFirst());
        List<String> added = new ArrayList<>(), removed = new ArrayList<>(), changed = new ArrayList<>();
        now.forEach((code, u) -> { if (!before.containsKey(code)) added.add(code); else if (!before.get(code).equals(u)) changed.add(code); });
        before.keySet().forEach(code -> { if (!now.containsKey(code)) removed.add(code); });
        Collections.sort(added); Collections.sort(removed); Collections.sort(changed);
        return new Comparison(versionId, base.isEmpty() ? null : base.getFirst(), added, removed, changed);
    }

    /** CSV export of the published administrative units effective on a date (boundary history is preserved by date). Audited. */
    @org.springframework.transaction.annotation.Transactional
    public String exportCsv(Principal p, LocalDate date) {
        gate.require(p, "GEOGRAPHY_EXPORT", READ);
        if (date == null) throw new IllegalArgumentException("asOf is required");
        var units = unitsAsOf(p.scope(), date);
        StringBuilder out = new StringBuilder("level,code,name,parent_code,valid_from,valid_to\n");
        for (UnitView u : units) out.append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(u.level())).append(',')
            .append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(u.code())).append(',')
            .append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(u.name())).append(',')
            .append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(u.parentCode())).append(',')
            .append(u.validFrom()).append(',').append(u.validTo() == null ? "" : u.validTo().toString()).append('\n');
        audit.record(p, "GEOGRAPHY_EXPORT", "geography", date.toString(), "registry_management", "EXPORTED_" + units.size());
        return out.toString();
    }

    /** Boundaries in force on a date: the latest published version effective on or before that date. */
    @Transactional(readOnly = true)
    public List<UnitView> asOf(Principal p, LocalDate date) {
        gate.require(p, "GEOGRAPHY_READ", READ);
        return unitsAsOf(p.scope(), date);
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) { return report(p, ListFilter.NONE); }
    /** Versions that take effect in the period; facilities without a current area are always counted as of today. */
    @Transactional(readOnly = true)
    public Report report(Principal p, ListFilter period) {
        gate.require(p, "GEOGRAPHY_REPORT", READ);
        var versions = db.query("select version_id from geography_version where tenant_id=?" + ListFilter.period("effective_from::timestamp") + "order by effective_from desc,imported_at desc",
            (rs, i) -> rs.getObject(1, UUID.class), period.binds(p.scope().tenantId())).stream().map(id -> version(p.scope(), id)).toList();
        Set<String> inForce = new HashSet<>();
        unitsAsOf(p.scope(), LocalDate.now()).forEach(u -> inForce.add(u.code()));
        var unmapped = db.query("select s.facility_ref,s.geography_code from facility_submission s where s.tenant_id=? and s.revision=(select max(revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)",
            (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2)}, p.scope().tenantId()).stream()
            .filter(r -> !inForce.contains((String) r[1])).map(r -> (UUID) r[0]).toList();
        return new Report(versions, unmapped.size(), unmapped);
    }

    /** Every version, newest import first, narrowed by the day it takes effect, its status and its authority or country. Paged, so a long history is never cut off. */
    @Transactional(readOnly = true)
    public Keyset.Page<VersionView> versionsPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "GEOGRAPHY_READ", READ);
        if (filter.status() != null) Check.in(filter.status(), Set.of("DRAFT", "PUBLISHED"), "status");
        return Keyset.filteredIds(db, "geography_version", "version_id", "imported_at", "effective_from::timestamp", p.scope().tenantId(), filter, cursor, limit,
            id -> version(p.scope(), id), v -> filter.keep(v.status(), v.authorityRef(), v.countryCode()));
    }

    /** One version by id, for the version page (no client-side search of the full list). */
    @Transactional(readOnly = true)
    public VersionView versionById(Principal p, UUID versionId) {
        gate.require(p, "GEOGRAPHY_READ", READ);
        return version(p.scope(), versionId);
    }

    public static final int UNITS_PAGE = 100;
    /** The areas held in one version (published or not), so a reviewer sees what they publish. Ordered by code; search matches code or name; pages are 0-based. */
    @Transactional(readOnly = true)
    public List<UnitView> versionUnits(Principal p, UUID versionId, String search, int page) {
        gate.require(p, "GEOGRAPHY_READ", READ);
        version(p.scope(), versionId); // a version of another organisation does not exist here
        String q = search == null || search.isBlank() ? "" : Check.text(search, 100, "search").toLowerCase(Locale.ROOT);
        return db.query("select level,code,name,parent_code,valid_from,valid_to from geography_unit where tenant_id=? and version_id=? and (position(? in lower(code))>0 or position(? in lower(name))>0) order by code limit ? offset ?",
            (rs, i) -> new UnitView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class)),
            p.scope().tenantId(), versionId, q, q, UNITS_PAGE, Check.page(page) * (long) UNITS_PAGE);
    }

    /** Internal (not exposed over HTTP): is the code effective on this date in the published geography? */
    @Transactional(readOnly = true)
    public boolean isCodeEffective(Scope scope, String code, LocalDate date) {
        return unitsAsOf(scope, date).stream().anyMatch(u -> u.code().equals(code));
    }

    /** Internal (not exposed over HTTP): every area code in force on this date in the published geography. */
    @Transactional(readOnly = true)
    public Set<String> effectiveCodes(Scope scope, LocalDate date) {
        Set<String> out = new TreeSet<>();
        unitsAsOf(scope, date).forEach(u -> out.add(u.code()));
        return out;
    }

    /** Internal (not exposed over HTTP): every published unit in force on this date (code, level, name, parent), for roll-up hierarchies. */
    @Transactional(readOnly = true)
    public List<UnitView> unitsEffective(Scope scope, LocalDate date) { return unitsAsOf(scope, date); }

    /** Internal (not exposed over HTTP): the levels at which this code exists in the geography in force on this date (empty when it is not in force). */
    @Transactional(readOnly = true)
    public Set<String> unitLevelsAsOf(Scope scope, LocalDate date, String code) {
        Set<String> out = new TreeSet<>();
        unitsAsOf(scope, date).stream().filter(u -> u.code().equals(code)).forEach(u -> out.add(u.level()));
        return out;
    }

    /** Internal (not exposed over HTTP): the published geography version in force on this date, or null. */
    @Transactional(readOnly = true)
    public UUID publishedVersionAsOf(Scope scope, LocalDate date) {
        DatabaseScope.bind(db, scope);
        var v = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.effective_from<=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc limit 1",
            (rs, i) -> rs.getObject(1, UUID.class), scope.tenantId(), java.sql.Date.valueOf(date));
        return v.isEmpty() ? null : v.getFirst();
    }

    private List<UnitView> unitsAsOf(Scope scope, LocalDate date) {
        DatabaseScope.bind(db, scope);
        var version = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.effective_from<=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc limit 1",
            (rs, i) -> rs.getObject(1, UUID.class), scope.tenantId(), java.sql.Date.valueOf(date));
        if (version.isEmpty()) return List.of();
        return unitsOf(scope, version.getFirst(), date);
    }
    private List<UnitView> unitsOf(Scope scope, UUID versionId, LocalDate date) {
        return db.query("select level,code,name,parent_code,valid_from,valid_to from geography_unit where tenant_id=? and version_id=? and valid_from<=? and (valid_to is null or valid_to>?) order by code",
            UNIT, scope.tenantId(), versionId, java.sql.Date.valueOf(date), java.sql.Date.valueOf(date));
    }

    /** Internal: area codes in force on this date in one named geography version, so a caller can validate and record against the same version. */
    @Transactional(readOnly = true)
    public Set<String> effectiveCodes(Scope scope, UUID versionId, LocalDate date) {
        DatabaseScope.bind(db, scope);
        Set<String> out = new TreeSet<>();
        if (versionId != null) unitsOf(scope, versionId, date).forEach(u -> out.add(u.code()));
        return out;
    }
    private static final org.springframework.jdbc.core.RowMapper<UnitView> UNIT = (rs, i) -> new UnitView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
        rs.getDate(5).toLocalDate(), rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate());
    private Map<String, UnitView> units(Scope scope, UUID versionId) {
        Map<String, UnitView> out = new TreeMap<>();
        db.query("select level,code,name,parent_code,valid_from,valid_to from geography_unit where tenant_id=? and version_id=?", UNIT, scope.tenantId(), versionId).forEach(u -> out.put(u.code(), u));
        return out;
    }
    private VersionView version(Scope scope, UUID id) {
        DatabaseScope.bind(db, scope);
        var rows = db.query("select v.version_id,v.country_code,v.authority_ref,v.effective_from,v.imported_by,(select count(*) from geography_unit u where u.tenant_id=v.tenant_id and u.version_id=v.version_id),"
            + " exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') from geography_version v where v.tenant_id=? and v.version_id=?",
            (rs, i) -> new VersionView(rs.getObject(1, UUID.class), rs.getString(2).trim(), rs.getString(3), rs.getDate(4).toLocalDate(),
                rs.getBoolean(7) ? "PUBLISHED" : "DRAFT", rs.getInt(6), rs.getString(5)), scope.tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    static String sourceHash(ImportCommand c) {
        List<String> lines = new ArrayList<>();
        for (UnitInput u : c.units()) lines.add(String.join("|", u.code(), u.level(), u.name().trim(), String.valueOf(u.parentCode()), u.validFrom().toString(), String.valueOf(u.validTo())));
        Collections.sort(lines);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
