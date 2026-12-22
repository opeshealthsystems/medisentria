import type { Page } from '@playwright/test';
import { jwt } from './myWorkStub';

// Synthetic server replies, shaped like the real child-health, maternal-health and patient-identity endpoints, for browser tests only.
// This proves rendering. It is NOT proof of authorisation: the Java tests prove the server's scope rules.
export const CLINIC_CAPS = ['programmes.child-health.read', 'programmes.maternal-health.read', 'programmes.maternal-health.report.read', 'surveillance.cases.read'];
export const RECORDS_CAPS = ['identity.patients.read', 'programmes.child-health.read', 'programmes.maternal-health.read', 'programmes.maternal-health.report.read'];

const day = (offset: number) => new Date(Date.now() + offset * 86_400_000).toISOString().slice(0, 10);
const ref = (n: number, child: string, outcome: string | null, due: number, overdue: boolean) => ({ referralId: `r${n}`, evaluationId: `e${n}`, referralRef: `REF-2026-${String(n).padStart(3, '0')}`, assignee: 'clinic.synthetic', dueOn: day(due), actor: 'nurse.synthetic', outcome, outcomeBy: null, overdue, childId: child });
export const CHILDREN = {
  items: [
    { childId: 'c1', familyName: 'Testfamily', givenName: 'Amina', birthDate: '2025-01-10', gender: 'female', areaCode: 'A1', status: 'ACTIVE', measurements: [], referrals: [ref(1, 'c1', null, -3, true), ref(2, 'c1', 'COMPLETED', -10, false)], immunisation: { linked: false, overdue: 0, due: 0, given: 0 } },
    { childId: 'c2', familyName: 'Sampleson', givenName: 'Kofi', birthDate: '2024-06-02', gender: 'male', areaCode: 'A1', status: 'ACTIVE', measurements: [], referrals: [ref(3, 'c2', null, 5, false)], immunisation: { linked: false, overdue: 0, due: 0, given: 0 } },
  ],
  asOf: new Date().toISOString(), unverifiedMeasurements: 4, openReferrals: 2,
};
export const MATERNAL = { programmeRef: 'MN', definitionVersion: '1', suppressionThreshold: 5, indicators: [], unverifiedEvents: 3, unverifiedNewbornLinks: 1, referrals: 2, expectedDeliveryUnknown: 0, sourceWatermark: null };
export const SIGNALS = [{ signalId: 's1', state: 'CANDIDATE' }, { signalId: 's2', state: 'CANDIDATE' }, { signalId: 's3', state: 'CLASSIFIED' }];
export const PEOPLE = {
  items: [
    { recordId: 'p1', sourceNamespace: 'clinic-a', sourcePatientRef: 'X1', identifierIssuer: 'i', identifierValue: 'v', familyName: 'Testfamily', givenName: 'Amina', birthDate: '1990-03-04', gender: 'female', linkId: 'l1', linkVersion: 1, status: 'ACTIVE', nationalLinked: false, registeredBy: 'a', createdAt: new Date().toISOString() },
    { recordId: 'p2', sourceNamespace: 'clinic-b', sourcePatientRef: 'X2', identifierIssuer: 'i', identifierValue: 'v2', familyName: 'Sampleson', givenName: 'Kofi', birthDate: '1985-11-20', gender: 'male', linkId: 'l2', linkVersion: 1, status: 'ACTIVE', nationalLinked: false, registeredBy: 'a', createdAt: new Date().toISOString() },
  ],
  nextCursor: null, asOf: new Date().toISOString(), openCandidates: 2,
};
export const IDENTITY_REPORT = { openCandidates: 2, pendingChanges: 1, unmatchedSources: 6, correctionsRecorded: 5, mergesApproved: 3 };

export interface HomesOptions { caps: string[]; lang?: 'en' | 'fr'; children?: unknown; maternal?: unknown; signals?: unknown; people?: unknown; report?: unknown; fail?: Record<string, number> }

/** Signs in as a synthetic user (token in session storage) and answers the API from synthetic data. */
export async function stubHomes(page: Page, o: HomesOptions): Promise<void> {
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt('clinic.synthetic'), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const path = new URL(route.request().url()).pathname.replace(/^\/api\/v1\/(foundation\/)?/, '/');
    const failing = Object.entries(o.fail ?? {}).find(([p]) => path.endsWith(p));
    if (failing) return route.fulfill({ status: failing[1], json: failing[1] === 401 ? {} : { error: 'ERR', reason: 'SERVER_ERROR' } });
    const json = (body: unknown) => route.fulfill({ json: body });
    if (path.endsWith('/access/me')) return json({ subject: 'clinic.synthetic', roles: [], capabilities: o.caps });
    if (path === '/programmes/child-health/records') return json(o.children ?? CHILDREN);
    if (path === '/programmes/maternal-health/report') return json(o.maternal ?? MATERNAL);
    if (path === '/surveillance/signals') return json(o.signals ?? SIGNALS);
    if (path === '/identity/patients/records') return json(o.people ?? PEOPLE);
    if (path === '/identity/patients/report') return json(o.report ?? IDENTITY_REPORT);
    return json([]);
  });
}
