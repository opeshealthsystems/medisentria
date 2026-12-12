package com.opeshealth.medisentria.foundation.facility;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** The same rule FacilityService uses for eligibleForOfficialReports: latest lifecycle state ACTIVATED and the latest submission's licence unexpired. */
public final class FacilityEligibility {
    private FacilityEligibility() {}

    public static boolean eligible(JdbcTemplate db, UUID tenant, UUID facilityRef) {
        return Boolean.TRUE.equals(db.queryForObject(
            "select coalesce((select e.state='ACTIVATED' from facility_event e where e.tenant_id=? and e.facility_ref=? order by e.revision desc, e.seq desc limit 1),false)"
            + " and coalesce((select s.licence_expiry>=current_date from facility_submission s where s.tenant_id=? and s.facility_ref=? order by s.revision desc limit 1),false)",
            Boolean.class, tenant, facilityRef, tenant, facilityRef));
    }
}
