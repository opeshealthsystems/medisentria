package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The only place figures are read for government reports, performance and the dashboard. Every figure comes from the module that owns it
 * (never recomputed elsewhere). A figure is null, not zero, when its source has nothing configured: no approved rule, definition or schedule.
 */
@Component
public class Indicators {
    public static final List<String> KEYS = List.of(
        "SURVEILLANCE_SIGNALS_CLASSIFIED", "SURVEILLANCE_NOTIFICATIONS_ON_TIME", "SURVEILLANCE_NOTIFICATIONS_OVERDUE",
        "MALARIA_CONFIRMED_CASES", "MALARIA_TESTED", "MALARIA_TESTED_POSITIVE", "MALARIA_DEATHS",
        "IMMUNISATION_PEOPLE", "IMMUNISATION_ACTIVE_DOSES");

    private final JdbcTemplate db;
    private final SurveillanceService surveillance;
    private final MalariaService malaria;
    private final ImmunisationService immunisation;
    public Indicators(JdbcTemplate db, SurveillanceService surveillance, MalariaService malaria, ImmunisationService immunisation) {
        this.db = db; this.surveillance = surveillance; this.malaria = malaria; this.immunisation = immunisation;
    }

    private boolean any(Principal p, String sql) { return db.queryForObject(sql, Long.class, p.scope().tenantId()) > 0; }

    /** Sources with an approved rule, definition or schedule. Figures of any other source are unknown, not zero. */
    public Set<String> configured(Principal p) {
        Set<String> on = new HashSet<>();
        if (any(p, "select count(*) from case_policy c where c.tenant_id=? and exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED')")) on.add("SURVEILLANCE");
        if (any(p, "select count(*) from malaria_definition d where d.tenant_id=? and exists(select 1 from malaria_definition_event e where e.tenant_id=d.tenant_id and e.definition_id=d.definition_id and e.state='APPROVED')")) on.add("MALARIA");
        if (any(p, "select count(*) from imm_schedule s where s.tenant_id=? and exists(select 1 from imm_schedule_event e where e.tenant_id=s.tenant_id and e.schedule_id=s.schedule_id and e.state='APPROVED')")) on.add("IMMUNISATION");
        return on;
    }

    /** Current figures for this tenant. The caller must already be authorised for its own purpose. */
    public Map<String, Long> current(Principal p) {
        Map<String, Long> out = new LinkedHashMap<>();
        Set<String> on = configured(p);
        boolean surv = on.contains("SURVEILLANCE"), mal = on.contains("MALARIA"), imm = on.contains("IMMUNISATION");
        var s = surveillance.reportFor(p); var m = malaria.reportFor(p); var i = immunisation.reportFor(p);
        out.put("SURVEILLANCE_SIGNALS_CLASSIFIED", surv ? s.classified() : null);
        out.put("SURVEILLANCE_NOTIFICATIONS_ON_TIME", surv ? s.notificationsAcknowledgedOnTime() : null);
        out.put("SURVEILLANCE_NOTIFICATIONS_OVERDUE", surv ? s.notificationsOverdue() : null);
        out.put("MALARIA_CONFIRMED_CASES", mal ? m.confirmedCases() : null);
        out.put("MALARIA_TESTED", mal ? m.tested() : null);
        out.put("MALARIA_TESTED_POSITIVE", mal ? m.testedPositive() : null);
        out.put("MALARIA_DEATHS", mal ? m.deaths() : null);
        out.put("IMMUNISATION_PEOPLE", imm ? i.people() : null);
        out.put("IMMUNISATION_ACTIVE_DOSES", imm ? i.activeDoses() : null);
        return out;
    }

    /** When each source last received data, so a stale or silent feed is visible and never mistaken for "no cases". */
    public Map<String, Instant> watermarks(Principal p) {
        Map<String, Instant> out = new LinkedHashMap<>();
        out.put("SURVEILLANCE", latest(p, "select max(occurred_at) from case_signal_event where tenant_id=?"));
        out.put("MALARIA", latest(p, "select max(recorded_at) from malaria_evidence where tenant_id=?"));
        out.put("IMMUNISATION", latest(p, "select max(created_at) from imm_dose where tenant_id=?"));
        return out;
    }
    private Instant latest(Principal p, String sql) { var t = db.queryForObject(sql, java.sql.Timestamp.class, p.scope().tenantId()); return t == null ? null : t.toInstant(); }
}
