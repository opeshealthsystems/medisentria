package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.access.ViewScopeService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What the figures or rows of an exported file rest on: the access they were read with, the approved rules in force, and the newest record behind them.
 * One line per report; a report without a line says so in its file instead of leaving the question open. The report's own service has already authorised the caller.
 */
@Component
public class ReportBasis {
    /** capability: whose requirement gives the scope. definition: one text, or null when the file holds register rows and no calculated figures. latest: one timestamp. Every ? is the organisation. */
    private record Source(String capability, String definition, String latest) {}

    private static final String APPROVED = "exists(select 1 from %1$s_event e where e.tenant_id=x.tenant_id and e.%2$s=x.%2$s and e.state='APPROVED') and not exists(select 1 from %1$s_event e where e.tenant_id=x.tenant_id and e.%2$s=x.%2$s and e.state='REJECTED')";
    private static final String POLICY_VERSION = "coalesce(x.definition_version,(select count(*) from case_policy y where y.tenant_id=x.tenant_id and y.code_system=x.code_system and y.code_version=x.code_version and y.disease_code=x.disease_code and y.proposed_at<=x.proposed_at))";
    private static final String POLICIES = "select string_agg(d,'; ' order by d) from (select x.disease_code||' ('||x.code_system||' '||x.code_version||') v'||max(" + POLICY_VERSION + ") as d from case_policy x where x.tenant_id=? and "
        + APPROVED.formatted("case_policy", "policy_id") + " group by x.disease_code,x.code_system,x.code_version) z";
    private static final String AREAS = "select x.authority_ref||' from '||x.effective_from from geography_version x where x.tenant_id=? and x.effective_from<=current_date and exists(select 1 from geography_event e where e.tenant_id=x.tenant_id and e.version_id=x.version_id and e.state='PUBLISHED') order by x.effective_from desc limit 1";

    private static final Map<String, Source> SOURCES = Map.ofEntries(
        Map.entry("surveillance-report", new Source("surveillance.cases.report.read", POLICIES,
            "select greatest((select max(occurred_at) from case_signal_event where tenant_id=?),(select max(occurred_at) from notification_event where tenant_id=?))")),
        Map.entry("surveillance-episode-report", new Source("surveillance.overview.report.read", POLICIES,
            "select greatest((select max(occurred_at) from episode_signal_link where tenant_id=?),(select max(occurred_at) from case_signal_event where tenant_id=?))")),
        Map.entry("malaria-report", new Source("programmes.malaria.report.read",
            "select string_agg(distinct p.disease_code||' ('||p.code_system||' '||p.code_version||') v'||coalesce(p.definition_version::text,'-'),'; ') from malaria_definition x join case_policy p on p.tenant_id=x.tenant_id and p.policy_id=x.policy_id where x.tenant_id=? and " + APPROVED.formatted("malaria_definition", "definition_id"),
            "select greatest((select max(created_at) from malaria_record where tenant_id=?),(select max(recorded_at) from malaria_evidence where tenant_id=?))")),
        Map.entry("immunisation-report", new Source("programmes.immunisation.report.read",
            "select x.name||' '||x.version_label from imm_schedule x where x.tenant_id=? and " + APPROVED.formatted("imm_schedule", "schedule_id") + " order by (select max(e.occurred_at) from imm_schedule_event e where e.tenant_id=x.tenant_id and e.schedule_id=x.schedule_id) desc limit 1",
            "select greatest((select max(created_at) from imm_dose where tenant_id=?),(select max(created_at) from imm_person where tenant_id=?))")),
        Map.entry("facility-reporting-report", new Source("reports.facility.report.read",
            "select string_agg(x.version_label||' ('||x.recipient_ref||')','; ' order by x.version_label) from gr_mapping x where x.tenant_id=? and " + APPROVED.formatted("gr_mapping", "mapping_id"),
            "select max(occurred_at) from gr_report_event where tenant_id=?")),
        Map.entry("facility-performance-report", new Source("reports.facility-performance.report.read",
            "select string_agg(x.basis_ref||' from '||x.first_period||' ('||x.expected_count||' a month, due after '||x.due_days||' days)','; ' order by x.first_period) from perf_calendar_rule x where x.tenant_id=? and " + APPROVED.formatted("perf_calendar", "rule_id"),
            "select greatest((select max(greatest(r.received_at,(select max(v.received_at) from perf_receipt_revision v where v.tenant_id=r.tenant_id and v.receipt_id=r.receipt_id))) from perf_receipt r where r.tenant_id=?),(select max(created_at) from perf_obligation where tenant_id=?))")),
        Map.entry("facilities-report", new Source("facilities.report.read", AREAS, "select max(occurred_at) from facility_event where tenant_id=?")),
        Map.entry("facility-register", new Source("facilities.read", AREAS, "select max(occurred_at) from facility_event where tenant_id=?")),
        Map.entry("administrative-areas", new Source("administrative-areas.read", AREAS, "select max(occurred_at) from geography_event where tenant_id=?")),
        Map.entry("code-set-changes", new Source("code-sets.read",
            "select string_agg(z.system_uri||' '||r.version,'; ' order by z.system_uri) from (select distinct on (system_uri) system_uri,release_id,tenant_id from terminology_active where tenant_id=? order by system_uri,seq desc) z join terminology_release r on r.tenant_id=z.tenant_id and r.release_id=z.release_id",
            "select max(imported_at) from terminology_release where tenant_id=?")),
        Map.entry("account-security-events", new Source("account-security.report.read", null, "select max(occurred_at) from identity_event where tenant_id=?")),
        Map.entry("team-access-register", new Source("team-access.report.read", null, "select greatest((select max(requested_at) from access_grant where tenant_id=?),(select max(occurred_at) from access_grant_event where tenant_id=?))")));

    private final JdbcTemplate db;
    private final ViewScopeService scopes;
    public ReportBasis(JdbcTemplate db, ViewScopeService scopes) { this.db = db; this.scopes = scopes; }

    Map<String, String> of(Principal p, String name) {
        Map<String, String> out = new LinkedHashMap<>();
        Source s = SOURCES.get(name);
        if (s == null) {
            out.put("scope", "The records the requester's access allows");
            out.put("definitionVersion", "Not stated for this report");
            return out;
        }
        var scope = scopes.of(p, s.capability());
        out.put("scope", scope.text());
        DatabaseScope.bind(db, p.scope());
        String definition = s.definition() == null ? null : one(s.definition(), p, String.class);
        out.put("definitionVersion", s.definition() == null ? "Not applicable: register rows, no calculated figures" : definition == null ? "No approved rule in force" : definition);
        // The newest record of the whole organisation would tell a person with a partial view about records they may not see.
        java.sql.Timestamp latest = scope.wholeOrganisation() ? one(s.latest(), p, java.sql.Timestamp.class) : null;
        out.put("newestRecordAt", !scope.wholeOrganisation() ? "Not stated for a partial view" : latest == null ? "No records" : ReportExporter.local(latest.toInstant()));
        return out;
    }
    private <T> T one(String sql, Principal p, Class<T> type) {
        Object[] binds = new Object[(int) sql.chars().filter(c -> c == '?').count()];
        java.util.Arrays.fill(binds, p.scope().tenantId());
        var rows = db.query(sql, (rs, i) -> rs.getObject(1, type), binds);
        return rows.isEmpty() ? null : rows.getFirst();
    }
}
