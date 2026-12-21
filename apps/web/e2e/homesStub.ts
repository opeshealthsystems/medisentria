import type { Page } from '@playwright/test';
import { jwt } from './myWorkStub';

// Synthetic server replies for the National overview and My approvals homes. Proves rendering and behaviour only, NOT authorisation (the Java tests prove the server's rules).
export const NATIONAL_CAPS = ['dashboard.region.read', 'emergencies.coordination.read', 'emergencies.coordination.report.read', 'surveillance.outbreaks.read', 'surveillance.outbreaks.report.read', 'programmes.immunisation.read', 'programmes.malaria.read'];
export const APPROVER_CAPS = ['surveillance.cases.policies.decide', 'surveillance.alerts.decide', 'surveillance.outbreaks.protocols.decide', 'team-access.decide', 'audit-trail.export.decide', 'administration.forms.decide'];
const fig = (key: string, source: string, value: number | null, status = 'OK') => ({ key, source, value, status, freshness: 'FRESH' });
export const REGION = {
  level: 'REGION', areaCode: 'R1', areaName: 'Synthetic Region One', areas: [{ code: 'R1', name: 'Synthetic Region One' }, { code: 'R2', name: 'Synthetic Region Two' }], rows: [], feeds: [], smallCellThreshold: 5, rowsCapped: false, facilityCount: 12, generatedAt: new Date().toISOString(),
  total: { code: 'R1', name: 'Synthetic Region One', level: 'REGION', facilityRef: null, district: null, region: null, facilities: 12, figures: [
    fig('IMM_FIRST_DOSE_COVERAGE', 'IMMUNISATION', 874), fig('SIGNALS_AWAITING', 'SURVEILLANCE', 7), fig('NOTIFICATIONS_OVERDUE', 'SURVEILLANCE', null, 'SUPPRESSED'),
    fig('REPORTS_DUE', 'REPORTING', 4), fig('REPORTS_OVERDUE', 'REPORTING', 3), fig('QUALITY_ISSUES_OPEN', 'QUALITY', 9),
  ] },
};
export const OUTBREAK_REPORT = { incidents: 5, openIncidents: 2, investigating: 1, confirmed: 1, ruledOut: 0, closed: 3, noActionYet: 0, tasks: 8, tasksDone: 5, tasksOverdue: 1, meanHoursToFirstAction: 6 };
export const EMERGENCY_REPORT = { emergencies: 3, open: 1, closed: 2, undeclared: 0, level1: 1, level2: 0, level3: 0, escalationsPending: 2, resourceRequests: 1, resourcesUnfulfilled: 1, actions: 4, actionsOverdue: 0, communicationsIssued: 1, communicationsPendingApproval: 0 };
export const SELF = 'approver.synthetic';
export const APPROVALS = {
  '/surveillance/policies': [{ policyId: 'p1', diseaseCode: 'A00', state: 'PROPOSED', proposedBy: 'maker.one' }, { policyId: 'p2', diseaseCode: 'B50', state: 'PROPOSED', proposedBy: SELF }, { policyId: 'p3', diseaseCode: 'A92', state: 'APPROVED', proposedBy: 'maker.one' }],
  '/surveillance/alerts/thresholds': [{ thresholdId: 't1', conditionCode: 'A39', versionLabel: 'v2', state: 'PROPOSED', proposedBy: 'maker.two' }],
  '/access/grants': [{ grantId: 'g1', subject: 'new.officer', role: 'surveillance_officer', state: 'REQUESTED', requestedBy: 'maker.two' }],
} as Record<string, unknown[]>;

export interface HomeStub { caps: string[]; fail?: Record<string, number>; empty?: boolean; lang?: 'en' | 'fr'; delayMs?: number }

/** Signs in as a synthetic person and answers the API from synthetic data. Unlisted paths answer an empty list. */
export async function stubHomes(page: Page, o: HomeStub): Promise<void> {
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt(SELF), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const path = new URL(route.request().url()).pathname.replace(/^\/api\/v1\/(foundation\/)?/, '/');
    if (o.delayMs) await new Promise((r) => setTimeout(r, o.delayMs));
    const failing = Object.entries(o.fail ?? {}).find(([p]) => path.endsWith(p));
    if (failing) return route.fulfill({ status: failing[1], json: { error: 'ERR', reason: 'SERVER_ERROR' } });
    const json = (b: unknown) => route.fulfill({ json: b });
    if (path.endsWith('/access/me')) return json({ subject: SELF, roles: ['programme_officer'], capabilities: o.caps });
    if (o.empty) return json(path === '/dashboard/region' ? { ...REGION, total: null, areas: [] } : path.endsWith('/report') ? {} : []);
    if (path === '/dashboard/region') return json(REGION);
    if (path === '/surveillance/outbreaks/report') return json(OUTBREAK_REPORT);
    if (path === '/emergencies/coordination/report') return json(EMERGENCY_REPORT);
    if (path in APPROVALS) return json(APPROVALS[path]);
    return json([]);
  });
}
