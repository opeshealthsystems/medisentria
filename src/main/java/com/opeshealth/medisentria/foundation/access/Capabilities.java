package com.opeshealth.medisentria.foundation.access;

import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.audit.AuditReviewService;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.identity.IdentityService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.notifications.NotificationService;
import com.opeshealth.medisentria.documents.DocumentService;
import com.opeshealth.medisentria.exchange.ExchangeService;
import com.opeshealth.medisentria.forms.FormService;
import com.opeshealth.medisentria.offline.OfflineService;
import com.opeshealth.medisentria.portal.PortalService;
import com.opeshealth.medisentria.workflow.WorkflowService;
import com.opeshealth.medisentria.reporting.GovernmentReportingService;
import com.opeshealth.medisentria.reporting.DashboardService;
import com.opeshealth.medisentria.reporting.ExportService;
import com.opeshealth.medisentria.reporting.DataQualityService;
import com.opeshealth.medisentria.reporting.PerformanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Operation keys shown to the interface, each bound to the very same requirement the server enforces on the matching endpoint.
 * The keys use the permission names of the UI contract (docs/ui-ux/permissions.md). They only drive what is displayed;
 * every request is still authorised on its own.
 */
public final class Capabilities {
    private Capabilities() {}

    public static final Map<String, Gate.Requirement> ALL = new LinkedHashMap<>();
    static {
        ALL.put("administrative-areas.read", GeographyService.READ);
        ALL.put("administrative-areas.report.read", GeographyService.READ);
        ALL.put("administrative-areas.import", GeographyService.STEWARD);
        ALL.put("administrative-areas.publish", GeographyService.REVIEWER);
        ALL.put("facilities.read", FacilityService.READ);
        ALL.put("facilities.report.read", FacilityService.READ);
        ALL.put("facilities.submit", FacilityService.REGISTRAR);
        ALL.put("facilities.review", FacilityService.STEWARD);
        ALL.put("team-access.read", AccessService.REVIEW);
        ALL.put("team-access.report.read", AccessService.REVIEW);
        ALL.put("team-access.request", AccessService.ADMIN);
        ALL.put("team-access.decide", AccessService.DECIDE);
        ALL.put("account-security.read", IdentityService.REVIEW);
        ALL.put("account-security.report.read", IdentityService.REVIEW);
        ALL.put("account-security.invite", IdentityService.ADMIN);
        ALL.put("account-security.contain", IdentityService.CONTAIN);
        ALL.put("code-sets.read", TerminologyService.READ);
        ALL.put("code-sets.report.read", TerminologyService.READ);
        ALL.put("code-sets.import", TerminologyService.STEWARD);
        ALL.put("code-sets.publish", TerminologyService.PUBLISHER);
        ALL.put("audit-trail.read", AuditReviewService.REVIEW);
        ALL.put("audit-trail.report.read", AuditReviewService.REVIEW);
        ALL.put("surveillance.cases.read", SurveillanceService.READ);
        ALL.put("surveillance.cases.report.read", SurveillanceService.READ);
        ALL.put("surveillance.cases.ingest", SurveillanceService.INGEST);
        ALL.put("surveillance.cases.review", SurveillanceService.REVIEW);
        ALL.put("surveillance.cases.policies.propose", SurveillanceService.POLICY_PROPOSE);
        ALL.put("surveillance.cases.policies.decide", SurveillanceService.POLICY_DECIDE);
        ALL.put("surveillance.notifications.read", SurveillanceService.READ);
        ALL.put("surveillance.notifications.report.read", SurveillanceService.READ);
        ALL.put("surveillance.notifications.send", SurveillanceService.INGEST);
        ALL.put("surveillance.notifications.receipt", SurveillanceService.RECEIPT);
        ALL.put("programmes.malaria.read", MalariaService.READ);
        ALL.put("programmes.malaria.report.read", MalariaService.READ);
        ALL.put("programmes.malaria.link", MalariaService.LINK);
        ALL.put("programmes.malaria.reconcile", MalariaService.RECONCILE);
        ALL.put("programmes.malaria.definitions.propose", MalariaService.DEFINE);
        ALL.put("programmes.malaria.definitions.decide", MalariaService.DECIDE);
        ALL.put("programmes.immunisation.read", ImmunisationService.READ);
        ALL.put("programmes.immunisation.report.read", ImmunisationService.READ);
        ALL.put("programmes.immunisation.register", ImmunisationService.REGISTER);
        ALL.put("programmes.immunisation.record", ImmunisationService.RECORD);
        ALL.put("programmes.immunisation.review", ImmunisationService.REVIEW);
        ALL.put("programmes.immunisation.schedules.propose", ImmunisationService.SCHEDULE_PROPOSE);
        ALL.put("programmes.immunisation.schedules.decide", ImmunisationService.SCHEDULE_DECIDE);
        ALL.put("reports.facility.read", GovernmentReportingService.READ);
        ALL.put("reports.facility.report.read", GovernmentReportingService.READ);
        ALL.put("reports.facility.prepare", GovernmentReportingService.PREPARE);
        ALL.put("reports.facility.review", GovernmentReportingService.REVIEW);
        ALL.put("reports.facility.send", GovernmentReportingService.SEND);
        ALL.put("reports.facility.mappings.propose", GovernmentReportingService.MAP_PROPOSE);
        ALL.put("reports.facility.mappings.decide", GovernmentReportingService.MAP_DECIDE);
        ALL.put("reports.facility-performance.read", PerformanceService.READ);
        ALL.put("reports.facility-performance.report.read", PerformanceService.READ);
        ALL.put("reports.facility-performance.register", PerformanceService.REGISTER);
        ALL.put("reports.facility-performance.receive", PerformanceService.RECEIVE);
        ALL.put("reports.facility-performance.assign", PerformanceService.TASK);
        ALL.put("reports.facility-performance.complete", PerformanceService.COMPLETE);
        ALL.put("reports.facility-performance.verify", PerformanceService.VERIFY);
        ALL.put("dashboard.read", DashboardService.READ);
        ALL.put("dashboard.report.read", DashboardService.READ);
        ALL.put("dashboard.snapshot.generate", DashboardService.GENERATE);
        ALL.put("dashboard.snapshot.review", DashboardService.REVIEW);
        ALL.put("dashboard.snapshot.export", DashboardService.EXPORT);
        ALL.put("synchronisation.read", OfflineService.READ);
        ALL.put("synchronisation.report.read", OfflineService.READ);
        ALL.put("synchronisation.enroll", OfflineService.ENROLL);
        ALL.put("synchronisation.revoke", OfflineService.REVOKE);
        ALL.put("synchronisation.resolve", OfflineService.RESOLVE);
        ALL.put("reports.data-quality.read", DataQualityService.READ);
        ALL.put("reports.data-quality.report.read", DataQualityService.READ);
        ALL.put("reports.data-quality.detect", DataQualityService.STEWARD);
        ALL.put("reports.data-quality.correct", DataQualityService.CORRECT);
        ALL.put("administration.notifications.read", NotificationService.READ);
        ALL.put("administration.notifications.report.read", NotificationService.READ);
        ALL.put("administration.notifications.propose", NotificationService.PROPOSE);
        ALL.put("administration.notifications.decide", NotificationService.DECIDE);
        ALL.put("administration.notifications.operate", NotificationService.OPERATE);
        ALL.put("administration.notifications.acknowledge", NotificationService.ACK);
        ALL.put("administration.workflows.read", WorkflowService.PARTICIPATE);
        ALL.put("administration.workflows.definitions.read", WorkflowService.READ);
        ALL.put("administration.workflows.report.read", WorkflowService.READ);
        ALL.put("administration.workflows.design", WorkflowService.DESIGN);
        ALL.put("administration.workflows.decide", WorkflowService.DECIDE);
        ALL.put("administration.workflows.start", WorkflowService.START);
        ALL.put("administration.forms.read", FormService.READ);
        ALL.put("administration.forms.report.read", FormService.READ);
        ALL.put("administration.forms.design", FormService.DESIGN);
        ALL.put("administration.forms.decide", FormService.DECIDE);
        ALL.put("administration.forms.submit", FormService.SUBMIT);
        ALL.put("integrations.exchanges.read", ExchangeService.READ);
        ALL.put("integrations.exchanges.report.read", ExchangeService.READ);
        ALL.put("integrations.exchanges.operate", ExchangeService.OPERATE);
        ALL.put("documents.read", DocumentService.READ);
        ALL.put("documents.report.read", DocumentService.READ);
        ALL.put("documents.upload", DocumentService.UPLOAD);
        ALL.put("documents.privacy", DocumentService.PRIVACY);
        ALL.put("documents.dispose", DocumentService.DISPOSE);
        ALL.put("integrations.developer-portal.read", PortalService.READ);
        ALL.put("integrations.developer-portal.report.read", PortalService.READ);
        ALL.put("integrations.developer-portal.register", PortalService.REGISTER);
        ALL.put("integrations.developer-portal.decide", PortalService.DECIDE);
        ALL.put("reports.exports.read", ExportService.READ);
        ALL.put("reports.exports.report.read", ExportService.READ);
        ALL.put("reports.exports.create", ExportService.CREATE);
        ALL.put("reports.exports.decide", ExportService.DECIDE);
        ALL.put("reports.exports.send", ExportService.SEND);
    }

    public static List<String> effective(Gate gate, Principal p) {
        List<String> keys = new ArrayList<>();
        ALL.forEach((key, requirement) -> { if (gate.can(p, requirement)) keys.add(key); });
        return keys;
    }
}
