package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Facility placement and facility-scope checks for programme records (MS-15, MS-17, MS-18). Placement is append-only; the latest row wins.
 * A facility must be in the facility registry (CORE-03) to be used. Callers with only facility-scoped grants may act only at those facilities.
 */
@Component
public class ProgrammeFacility {
    static final Pattern REF = Pattern.compile("facility:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");
    private final JdbcTemplate db;
    ProgrammeFacility(JdbcTemplate db) { this.db = db; }

    /** Validates a facility reference against the scopes and the registry; returns the error code, or null when acceptable. A null reference is only allowed tenant-wide. */
    String problem(Principal p, Set<String> scopes, String facilityRef) {
        if (facilityRef == null) return scopes.contains(Gate.TENANT) ? null : "FACILITY_REQUIRED";
        var m = REF.matcher(facilityRef);
        if (!m.matches()) return "FACILITY_INVALID";
        if (!Gate.covers(scopes, facilityRef)) return "FACILITY_OUT_OF_SCOPE";
        boolean known = !db.queryForList("select 1 from facility_submission where tenant_id=? and facility_ref=? limit 1", Integer.class, p.scope().tenantId(), UUID.fromString(m.group(1))).isEmpty();
        return known ? null : "FACILITY_UNKNOWN";
    }

    void place(Principal p, String programme, UUID recordId, String facilityRef) {
        Check.required(recordId, "recordId");
        db.update("insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), programme, recordId, facilityRef, p.actor());
    }

    String current(Principal p, String programme, UUID recordId) {
        var l = db.queryForList("select facility_ref from programme_record_facility where tenant_id=? and programme=? and record_id=? order by seq desc limit 1", String.class,
            p.scope().tenantId(), programme, recordId);
        return l.isEmpty() ? null : l.getFirst();
    }

    /** name: the name the facility is known by to the public, otherwise its official code. */
    public record Option(String facilityRef, String officialCode, String name) {}

    /** Registered facilities the caller may place records at: every registered facility for tenant-wide staff (paged in SQL), otherwise their own. */
    List<Option> options(Principal p, Set<String> scopes, int page) {
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        return db.query("select 'facility:'||s.facility_ref, s.official_code, coalesce((select c.name from mh_centre c where c.tenant_id=s.tenant_id and c.facility_id=s.facility_ref order by c.seq desc limit 1), s.official_code) from facility_submission s where s.tenant_id=?"
            + " and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)"
            + " and (? or 'facility:'||s.facility_ref = any(?)) order by s.official_code, s.facility_ref limit ? offset ?",
            (rs, i) -> new Option(rs.getString(1), rs.getString(2), rs.getString(3)), p.scope().tenantId(), sa[0], sa[1], ProgrammePaging.PAGE, ProgrammePaging.offset(page));
    }
}
