import type { Page } from '@playwright/test';

// Synthetic server replies, shaped like the real surveillance endpoints, for browser tests and screenshots only.
// This proves rendering. It is NOT proof of authorisation: the Java tests prove the server's scope rules.
export const jwt = (sub = 'officer.synthetic') => `x.${Buffer.from(JSON.stringify({ sub })).toString('base64url')}.y`;
export const OFFICER_CAPS = ['surveillance.overview.read', 'surveillance.overview.report.read', 'surveillance.cases.read', 'surveillance.cases.report.read', 'surveillance.cases.ingest', 'surveillance.cases.review',
  'surveillance.notifications.read', 'surveillance.notifications.report.read', 'surveillance.notifications.send', 'surveillance.notifications.receipt',
  'surveillance.outbreaks.read', 'surveillance.laboratory.read'];

const iso = (minutesAgo: number) => new Date(Date.now() - minutesAgo * 60_000).toISOString();
const sig = (n: number, code: string, state: string, notificationState: string | null, minutesAgo: number) => ({
  signalId: `00000000-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`, evidenceRef: `EV-2026-12-${String(n).padStart(3, '0')}`, sourceVersion: '1', patientLink: 'opaque', codeSystem: 'ICD10', codeVersion: '2019',
  conditionCode: code, eventTime: iso(minutesAgo + 30), state, classification: state === 'CLASSIFIED' ? 'CONFIRMED' : null, reasonCode: null, ingestedBy: 'facility.synthetic', ingestedAt: iso(minutesAgo),
  notificationId: notificationState ? `00000000-0000-4000-9000-0000000000${String(n).padStart(2, '0')}` : null, notificationState, episodeId: null,
});
export const SIGNALS = [
  sig(1, 'A00.9', 'CANDIDATE', null, 12), sig(2, 'B50.9', 'CANDIDATE', null, 25), sig(3, 'A39.0', 'CANDIDATE', null, 61), sig(4, 'B05.9', 'CANDIDATE', null, 140), sig(5, 'A92.0', 'CANDIDATE', null, 300),
  sig(6, 'A98.4', 'QUARANTINED', null, 90), sig(7, 'A82.9', 'QUARANTINED', null, 400),
  sig(8, 'A00.9', 'CLASSIFIED', 'SENT', 180), sig(9, 'B50.9', 'CLASSIFIED', 'SENT', 220), sig(10, 'B05.9', 'CLASSIFIED', 'SENT', 500),
  sig(11, 'A98.4', 'CLASSIFIED', 'ESCALATED', 700),
  sig(12, 'B50.9', 'CLASSIFIED', 'ACKNOWLEDGED', 900), sig(13, 'A39.0', 'CLASSIFIED', 'ACKNOWLEDGED', 1100), sig(14, 'A92.0', 'CLASSIFIED', null, 1300),
];
const note = (s: (typeof SIGNALS)[number], overdue: boolean, hoursLeft: number) => ({ notificationId: s.notificationId!, signalId: s.signalId, recipientRef: 'ministry:surveillance', legalBasis: 'public-health-act', deadline: new Date(Date.now() + hoursLeft * 3_600_000).toISOString(), version: 1, state: s.notificationState!, route: 'portal', receiptRef: null, overdue });
export const NOTIFICATIONS = [note(SIGNALS[7], true, -5), note(SIGNALS[8], true, -2), note(SIGNALS[9], false, 20), note(SIGNALS[10], true, -30), note(SIGNALS[11], false, 40), note(SIGNALS[12], false, 60)];
export const REPORT = { signalsPendingClassification: 5, quarantined: 2, classified: 7, averageIngestionLatencyMinutes: 14, notificationsAcknowledgedOnTime: 18, notificationsAwaitingReceipt: 3, notificationsOverdue: 3, notificationsEscalated: 1 };
export const LAB = [{ resultId: 'r1', effective: true, episodeId: null }, { resultId: 'r2', effective: true, episodeId: null }, { resultId: 'r3', effective: true, episodeId: 'e1' }, { resultId: 'r4', effective: false, episodeId: null }];
export const OUTBREAKS = [{ incidentId: 'i1', status: 'INVESTIGATING' }, { incidentId: 'i2', status: 'CONFIRMED' }, { incidentId: 'i3', status: 'CLOSED' }];

export interface StubOptions {
  caps?: string[]; roles?: string[]; signals?: unknown[]; notifications?: unknown[]; report?: unknown; lab?: unknown[]; outbreaks?: unknown[];
  /** HTTP status to answer for a path suffix, e.g. { '/surveillance/signals': 500 } */
  fail?: Record<string, number>; delayMs?: number; lang?: 'en' | 'fr';
}

/** Signs in as the synthetic officer (token in session storage) and answers the API from synthetic data. */
export async function stubMyWork(page: Page, o: StubOptions = {}): Promise<void> {
  const caps = o.caps ?? OFFICER_CAPS;
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt(), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const path = new URL(route.request().url()).pathname.replace(/^\/api\/v1\/(foundation\/)?/, '/');
    if (o.delayMs) await new Promise((r) => setTimeout(r, o.delayMs));
    const failing = Object.entries(o.fail ?? {}).find(([p]) => path.endsWith(p));
    if (failing) return route.fulfill({ status: failing[1], json: failing[1] === 401 ? {} : { error: 'ERR', reason: 'SERVER_ERROR' } });
    const json = (body: unknown) => route.fulfill({ json: body });
    if (path.endsWith('/access/me')) return json({ subject: 'officer.synthetic', roles: o.roles ?? ['surveillance_officer'], capabilities: caps });
    if (path === '/surveillance/report') return json(o.report ?? REPORT);
    if (path === '/surveillance/signals') return json(o.signals ?? SIGNALS);
    if (path === '/surveillance/notifications') return json(o.notifications ?? NOTIFICATIONS);
    if (path === '/surveillance/laboratory/results') return json(o.lab ?? LAB);
    if (path === '/surveillance/outbreaks/incidents') return json(o.outbreaks ?? OUTBREAKS);
    return json([]);
  });
}
