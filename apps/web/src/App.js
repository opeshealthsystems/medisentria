import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useState } from 'react';
import { Link, Navigate, Route, Routes, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { PageHeader, Notice } from './components/ui';
import { allowed, AREAS, area, LAST_ROUTE_KEY, matchPath, paths, PUBLIC_PATHS, RECORD_ID, safeReturnTo, SIGN_IN_PATH } from './routes';
import { useSession } from './session';
import { SignIn } from './pages/SignIn';
import { Landing as PublicLanding } from './pages/Landing';
import { About } from './pages/About';
import { WhatWeMonitor } from './pages/WhatWeMonitor';
import { WhoItIsFor } from './pages/WhoItIsFor';
import { RequestAccess } from './pages/RequestAccess';
import { RETURN_KEY } from './oidc';
import { canonicalRedirect } from './redirects';
import { Overview } from './pages/Overview';
import { MyWork } from './pages/myWork';
import { MyAdmin } from './pages/myAdmin';
import { MyAudit } from './pages/myAudit';
import { MyClinic } from './pages/myClinic';
import { MyRecords } from './pages/myRecords';
import { NationalOverview } from './pages/nationalOverview';
import { MyApprovals } from './pages/myApprovals';
import { PatternShell } from './components/pattern/PatternShell';
import { Account } from './pages/Account';
import { RegionsWorkspace, RegionsRecord, RegionsReports } from './pages/regions';
import { FacilitiesWorkspace, FacilitiesRecord, FacilitiesReports } from './pages/facilities';
import { CodeSetsWorkspace, CodeSetsRecord, CodeSetsReports } from './pages/codeSets';
import { TeamAccessWorkspace, TeamAccessRecord, TeamAccessReports } from './pages/teamAccess';
import { AccountSecurityWorkspace, AccountSecurityRecord, AccountSecurityReports } from './pages/accountSecurity';
import { LaboratoryWorkspace, LaboratoryRecordPage, LaboratoryReports } from './pages/laboratory';
import { AlertsWorkspace, AlertsRecordPage, AlertsReports } from './pages/alerts';
import { PacksWorkspace, PacksRecordPage, PacksReports } from './pages/packs';
import { CommoditiesWorkspace, CommoditiesRecordPage, CommoditiesReports } from './pages/commodities';
import { MortalityWorkspace, MortalityRecordPage, MortalityReports } from './pages/mortality';
import { CivilWorkspace, CivilRecordPage, CivilReports } from './pages/civilRegistration';
import { OneHealthWorkspace, OneHealthRecordPage, OneHealthReports } from './pages/oneHealth';
import { VaccineSafetyWorkspace, VaccineSafetyRecordPage, VaccineSafetyReports } from './pages/vaccineSafety';
import { PatientIdentityWorkspace, PatientIdentityRecordPage, PatientIdentityReports } from './pages/patientIdentity';
import { AntimicrobialResistanceWorkspace, AntimicrobialResistanceRecordPage, AntimicrobialResistanceReports } from './pages/antimicrobialResistance';
import { PharmacovigilanceWorkspace, PharmacovigilanceRecordPage, PharmacovigilanceReports } from './pages/pharmacovigilance';
import { ConsentWorkspace, ConsentRecordPage, ConsentReports } from './pages/consent';
import { OutbreaksWorkspace, OutbreaksRecordPage, OutbreaksReports } from './pages/outbreaks';
import { SupportIncidentsWorkspace, SupportIncidentsRecordPage, SupportIncidentsReports } from './pages/supportIncidents';
import { BackupsWorkspace, BackupsRecordPage, BackupsReports } from './pages/backups';
import { OrganisationsWorkspace, OrganisationsRecordPage, OrganisationsReports } from './pages/organisations';
import { ContactsWorkspace, ContactsRecordPage, ContactsReports } from './pages/contacts';
import { CampaignsWorkspace, CampaignsRecordPage, CampaignsReports } from './pages/campaigns';
import { PreventionWorkspace, PreventionRecordPage, PreventionReports } from './pages/prevention';
import { EmergenciesWorkspace, EmergenciesRecordPage, EmergenciesReports } from './pages/emergencies';
import { ColdChainWorkspace, ColdChainRecordPage, ColdChainReports } from './pages/coldChain';
import { ExportsWorkspace, ExportsRecordPage, ExportsReports } from './pages/exports';
import { PopulationWorkspace, PopulationRecordPage, PopulationReports } from './pages/population';
import { ResearchWorkspace, ResearchRecordPage, ResearchReports } from './pages/research';
import { MapsWorkspace, MapsRecordPage, MapsReports } from './pages/maps';
import { MonitoringWorkspace, MonitoringRecordPage, MonitoringReports } from './pages/monitoring';
import { CommunityHealthWorkspace, CommunityHealthRecordPage, CommunityHealthReports } from './pages/communityHealth';
import { HealthWorkersWorkspace, HealthWorkersRecordPage, HealthWorkersReports } from './pages/healthWorkers';
import { ForecastingWorkspace, ForecastingRecordPage, ForecastingReports } from './pages/forecasting';
import { SubscriptionsWorkspace, SubscriptionsRecordPage, SubscriptionsReports } from './pages/subscriptions';
import { IndicatorsWorkspace, IndicatorsRecordPage, IndicatorsReports } from './pages/indicators';
import { PortalWorkspace, PortalRecordPage, PortalReports } from './pages/portal';
import { DocumentsWorkspace, DocumentsRecordPage, DocumentsReports } from './pages/documents';
import { ExchangesWorkspace, ExchangesRecordPage, ExchangesReports } from './pages/exchanges';
import { FormsWorkspace, FormsRecordPage, FormsReports } from './pages/forms';
import { FlowsWorkspace, FlowsRecordPage, FlowsReports } from './pages/workflows';
import { CommsWorkspace, CommsRecordPage, CommsReports } from './pages/notifications';
import { QualityWorkspace, QualityRecordPage, QualityReports } from './pages/dataQuality';
import { SyncWorkspace, SyncRecordPage, SyncReports } from './pages/synchronisation';
import { DashboardWorkspace, DashboardRecordPage, DashboardReports } from './pages/dashboard';
import { DashboardFacilityWorkspace, DashboardDistrictWorkspace, DashboardRegionWorkspace } from './pages/dashboards';
import { PerformanceWorkspace, PerformanceRecordPage, PerformanceReports } from './pages/performance';
import { ReportsWorkspace, ReportsRecordPage, ReportsReports } from './pages/reporting';
import { ImmunisationWorkspace, ImmunisationRecordPage, ImmunisationReports } from './pages/immunisation';
import { ChildHealthWorkspace, ChildHealthRecordPage, ChildHealthReports } from './pages/childHealth';
import { MalariaWorkspace, MalariaRecordPage, MalariaReports } from './pages/malaria';
import { NcdWorkspace, NcdRecordPage, NcdReports } from './pages/ncd';
import { MaternalWorkspace, MaternalRecordPage, MaternalReports } from './pages/maternal';
import { NtdWorkspace, NtdRecordPage, NtdReports } from './pages/ntd';
import { TbWorkspace, TbRecordPage, TbReports } from './pages/tuberculosis';
import { HivWorkspace, HivRecordPage, HivReports } from './pages/hiv';
import { OverviewWorkspace, OverviewRecord, OverviewReports, CasesWorkspace, CasesRecord, CasesReports, NotificationsWorkspace, NotificationsRecord, NotificationsReports } from './pages/surveillance';
import { LanguagesWorkspace, LanguagesRecordPage, LanguagesReports } from './pages/languages';
import { ImportsWorkspace, ImportsRecordPage } from './pages/imports';
import { SettingsWorkspace } from './pages/settings';
import { AuditWorkspace, AuditRecord, AuditReports } from './pages/audit';
const PAGES = {
    overview: { workspace: Overview },
    myWork: { workspace: MyWork },
    myAdmin: { workspace: MyAdmin },
    myAudit: { workspace: MyAudit },
    myClinic: { workspace: MyClinic },
    myRecords: { workspace: MyRecords },
    nationalOverview: { workspace: NationalOverview },
    myApprovals: { workspace: MyApprovals },
    administrationSettings: { workspace: SettingsWorkspace },
    administrationImports: { workspace: ImportsWorkspace, record: ImportsRecordPage },
    administrationLanguages: { workspace: LanguagesWorkspace, record: LanguagesRecordPage, reports: LanguagesReports },
    surveillanceLaboratory: { workspace: LaboratoryWorkspace, record: LaboratoryRecordPage, reports: LaboratoryReports },
    surveillanceAlerts: { workspace: AlertsWorkspace, record: AlertsRecordPage, reports: AlertsReports },
    reportsProgrammeDefinitions: { workspace: PacksWorkspace, record: PacksRecordPage, reports: PacksReports },
    surveillanceOutbreaks: { workspace: OutbreaksWorkspace, record: OutbreaksRecordPage, reports: OutbreaksReports },
    operationsBackups: { workspace: BackupsWorkspace, record: BackupsRecordPage, reports: BackupsReports },
    organisations: { workspace: OrganisationsWorkspace, record: OrganisationsRecordPage, reports: OrganisationsReports },
    supportIncidents: { workspace: SupportIncidentsWorkspace, record: SupportIncidentsRecordPage, reports: SupportIncidentsReports },
    surveillanceMortality: { workspace: MortalityWorkspace, record: MortalityRecordPage, reports: MortalityReports },
    integrationsCivilRegistration: { workspace: CivilWorkspace, record: CivilRecordPage, reports: CivilReports },
    surveillanceOneHealth: { workspace: OneHealthWorkspace, record: OneHealthRecordPage, reports: OneHealthReports },
    surveillanceVaccineSafety: { workspace: VaccineSafetyWorkspace, record: VaccineSafetyRecordPage, reports: VaccineSafetyReports },
    identityPatients: { workspace: PatientIdentityWorkspace, record: PatientIdentityRecordPage, reports: PatientIdentityReports },
    surveillanceAntimicrobialResistance: { workspace: AntimicrobialResistanceWorkspace, record: AntimicrobialResistanceRecordPage, reports: AntimicrobialResistanceReports },
    surveillancePharmacovigilance: { workspace: PharmacovigilanceWorkspace, record: PharmacovigilanceRecordPage, reports: PharmacovigilanceReports },
    surveillanceContacts: { workspace: ContactsWorkspace, record: ContactsRecordPage, reports: ContactsReports },
    emergenciesCoordination: { workspace: EmergenciesWorkspace, record: EmergenciesRecordPage, reports: EmergenciesReports },
    logisticsCommodities: { workspace: CommoditiesWorkspace, record: CommoditiesRecordPage, reports: CommoditiesReports },
    logisticsColdChain: { workspace: ColdChainWorkspace, record: ColdChainRecordPage, reports: ColdChainReports },
    reportsExports: { workspace: ExportsWorkspace, record: ExportsRecordPage, reports: ExportsReports },
    analyticsPopulation: { workspace: PopulationWorkspace, record: PopulationRecordPage, reports: PopulationReports },
    analyticsResearch: { workspace: ResearchWorkspace, record: ResearchRecordPage, reports: ResearchReports },
    analyticsMaps: { workspace: MapsWorkspace, record: MapsRecordPage, reports: MapsReports },
    operationsMonitoring: { workspace: MonitoringWorkspace, record: MonitoringRecordPage, reports: MonitoringReports },
    communityHealthWorkers: { workspace: CommunityHealthWorkspace, record: CommunityHealthRecordPage, reports: CommunityHealthReports },
    healthWorkers: { workspace: HealthWorkersWorkspace, record: HealthWorkersRecordPage, reports: HealthWorkersReports },
    analyticsForecasting: { workspace: ForecastingWorkspace, record: ForecastingRecordPage, reports: ForecastingReports },
    subscriptions: { workspace: SubscriptionsWorkspace, record: SubscriptionsRecordPage, reports: SubscriptionsReports },
    analyticsIndicators: { workspace: IndicatorsWorkspace, record: IndicatorsRecordPage, reports: IndicatorsReports },
    integrationsPortal: { workspace: PortalWorkspace, record: PortalRecordPage, reports: PortalReports },
    documents: { workspace: DocumentsWorkspace, record: DocumentsRecordPage, reports: DocumentsReports },
    integrationsExchanges: { workspace: ExchangesWorkspace, record: ExchangesRecordPage, reports: ExchangesReports },
    forms: { workspace: FormsWorkspace, record: FormsRecordPage, reports: FormsReports },
    workflows: { workspace: FlowsWorkspace, record: FlowsRecordPage, reports: FlowsReports },
    notificationsAdmin: { workspace: CommsWorkspace, record: CommsRecordPage, reports: CommsReports },
    reportsDataQuality: { workspace: QualityWorkspace, record: QualityRecordPage, reports: QualityReports },
    synchronisation: { workspace: SyncWorkspace, record: SyncRecordPage, reports: SyncReports },
    dashboard: { workspace: DashboardWorkspace, record: DashboardRecordPage, reports: DashboardReports },
    dashboardFacility: { workspace: DashboardFacilityWorkspace },
    dashboardDistrict: { workspace: DashboardDistrictWorkspace },
    dashboardRegion: { workspace: DashboardRegionWorkspace },
    account: { workspace: Account },
    regions: { workspace: RegionsWorkspace, record: RegionsRecord, reports: RegionsReports },
    facilities: { workspace: FacilitiesWorkspace, record: FacilitiesRecord, reports: FacilitiesReports },
    codeSets: { workspace: CodeSetsWorkspace, record: CodeSetsRecord, reports: CodeSetsReports },
    teamAccess: { workspace: TeamAccessWorkspace, record: TeamAccessRecord, reports: TeamAccessReports },
    accountSecurity: { workspace: AccountSecurityWorkspace, record: AccountSecurityRecord, reports: AccountSecurityReports },
    governanceConsent: { workspace: ConsentWorkspace, record: ConsentRecordPage, reports: ConsentReports },
    auditTrail: { workspace: AuditWorkspace, record: AuditRecord, reports: AuditReports },
    surveillanceOverview: { workspace: OverviewWorkspace, record: OverviewRecord, reports: OverviewReports },
    surveillanceCases: { workspace: CasesWorkspace, record: CasesRecord, reports: CasesReports },
    reportsFacility: { workspace: ReportsWorkspace, record: ReportsRecordPage, reports: ReportsReports },
    reportsFacilityPerformance: { workspace: PerformanceWorkspace, record: PerformanceRecordPage, reports: PerformanceReports },
    programmesVaccinationCampaigns: { workspace: CampaignsWorkspace, record: CampaignsRecordPage, reports: CampaignsReports },
    programmesPreventionCampaigns: { workspace: PreventionWorkspace, record: PreventionRecordPage, reports: PreventionReports },
    programmesImmunisation: { workspace: ImmunisationWorkspace, record: ImmunisationRecordPage, reports: ImmunisationReports },
    programmesChildHealth: { workspace: ChildHealthWorkspace, record: ChildHealthRecordPage, reports: ChildHealthReports },
    programmesMalaria: { workspace: MalariaWorkspace, record: MalariaRecordPage, reports: MalariaReports },
    programmesNcd: { workspace: NcdWorkspace, record: NcdRecordPage, reports: NcdReports },
    programmesMaternal: { workspace: MaternalWorkspace, record: MaternalRecordPage, reports: MaternalReports },
    programmesNtd: { workspace: NtdWorkspace, record: NtdRecordPage, reports: NtdReports },
    programmesTuberculosis: { workspace: TbWorkspace, record: TbRecordPage, reports: TbReports },
    programmesHiv: { workspace: HivWorkspace, record: HivRecordPage, reports: HivReports },
    surveillanceNotifications: { workspace: NotificationsWorkspace, record: NotificationsRecord, reports: NotificationsReports },
};
export function NotFound() {
    const { t } = useSession();
    useEffect(() => { document.title = `${t('notFoundTitle')} · ${t('appName')}`; }, [t]);
    return _jsxs(_Fragment, { children: [_jsx(PageHeader, { title: t('notFoundTitle'), description: t('notFoundBody') }), _jsx(Link, { className: "btn primary", to: paths.home(), children: t('backHome') })] });
}
export function Forbidden() {
    const { t } = useSession();
    useEffect(() => { document.title = `${t('notAllowedTitle')} · ${t('appName')}`; }, [t]);
    return _jsxs(_Fragment, { children: [_jsx(PageHeader, { title: t('notAllowedTitle') }), _jsx(Notice, { kind: "info", children: t('notAllowedBody') }), _jsx(Link, { className: "btn", to: paths.home(), children: t('backHome') })] });
}
function Guard({ areaKey, kind }) {
    const { token, capabilities, ready, t } = useSession();
    const { recordId } = useParams();
    const location = useLocation();
    if (!token)
        return _jsx(Navigate, { to: `${SIGN_IN_PATH}?returnTo=${encodeURIComponent(location.pathname)}`, replace: true });
    if (!ready)
        return _jsx("p", { className: "muted", role: "status", children: t('loading') });
    if (kind === 'record' && !(recordId && RECORD_ID.test(recordId)))
        return _jsx(NotFound, {});
    const a = area(areaKey);
    if (!allowed(a, kind, capabilities))
        return _jsx(Forbidden, {});
    const Page = PAGES[areaKey][kind];
    if (!Page)
        return _jsx(NotFound, {});
    return _jsx(Page, { id: recordId });
}
/** "/" resolves to the last authorised workspace in this session, otherwise the overview. */
function Landing() {
    const { capabilities, ready, token } = useSession();
    // A session that just ended goes to sign-in, where the explanation is shown; everyone else signed out sees the public page.
    if (!token)
        return sessionStorage.getItem('medisentria.notice') === 'sessionEnded' ? _jsx(Navigate, { to: SIGN_IN_PATH, replace: true }) : _jsx(PublicLanding, {});
    if (!ready)
        return null;
    const last = localStorage.getItem(LAST_ROUTE_KEY);
    const m = last ? matchPath(last) : null;
    return _jsx(Navigate, { to: m && allowed(m.area, m.kind, capabilities) ? last : paths.home(), replace: true });
}
function AfterSignIn({ requested }) {
    // Read once per mount so a re-render cannot lose the destination saved before the identity-provider round trip.
    const [saved] = useState(() => { const v = sessionStorage.getItem(RETURN_KEY); sessionStorage.removeItem(RETURN_KEY); return v; });
    return _jsx(Navigate, { to: safeReturnTo(requested ?? saved) ?? '/', replace: true });
}
function SignInRoute() {
    const { token } = useSession();
    const [params] = useSearchParams();
    // Returning from the identity provider with a one-time code: the code must be exchanged even when an older token exists
    // (re-verification for a sensitive action), so the fresh token replaces the stale one before the person moves on.
    const [exchanging, setExchanging] = useState(() => new URLSearchParams(window.location.search).has('code'));
    if (exchanging)
        return _jsx(SignIn, { onCallbackDone: () => setExchanging(false) });
    if (token)
        return _jsx(AfterSignIn, { requested: params.get('returnTo') });
    return _jsx(SignIn, {});
}
/** Signed-out visitors keep their deep link: it is passed on as returnTo and validated again after sign-in. */
function Shell() {
    const { token, signedOut } = useSession();
    const location = useLocation();
    if (!token && signedOut)
        return _jsx(Navigate, { to: SIGN_IN_PATH, replace: true });
    if (!token)
        return _jsx(Navigate, { to: `${SIGN_IN_PATH}?returnTo=${encodeURIComponent(location.pathname)}`, replace: true });
    // Every signed-in page sits in the Medicuria pattern frame (navy sidebar, white top bar).
    return _jsx(PatternShell, {});
}
export function App() {
    const location = useLocation();
    const canonical = canonicalRedirect(location.pathname, location.search);
    if (canonical)
        return _jsx(Navigate, { to: canonical, replace: true });
    return (_jsxs(Routes, { children: [_jsx(Route, { path: SIGN_IN_PATH, element: _jsx(SignInRoute, {}) }), _jsx(Route, { path: "/", element: _jsx(Landing, {}) }), _jsx(Route, { path: PUBLIC_PATHS.about, element: _jsx(About, {}) }), _jsx(Route, { path: PUBLIC_PATHS.monitor, element: _jsx(WhatWeMonitor, {}) }), _jsx(Route, { path: PUBLIC_PATHS.audience, element: _jsx(WhoItIsFor, {}) }), _jsx(Route, { path: PUBLIC_PATHS.access, element: _jsx(RequestAccess, {}) }), _jsxs(Route, { element: _jsx(Shell, {}), children: [AREAS.flatMap((a) => [
                        _jsx(Route, { path: a.base, element: _jsx(Guard, { areaKey: a.key, kind: "workspace" }) }, a.key),
                        ...(a.hasRecords ? [_jsx(Route, { path: `${a.base}/records/:recordId`, element: _jsx(Guard, { areaKey: a.key, kind: "record" }) }, a.key + 'r')] : []),
                        ...(a.hasReports ? [_jsx(Route, { path: `${a.base}/reports`, element: _jsx(Guard, { areaKey: a.key, kind: "reports" }) }, a.key + 'p')] : []),
                    ]), _jsx(Route, { path: "*", element: _jsx(NotFound, {}) })] })] }));
}
