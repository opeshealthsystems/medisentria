import type { Page } from '@playwright/test';
import { jwt } from './myWorkStub';

// Synthetic server replies, shaped like the real report endpoints, for the Administrator and Auditor homes.
// This proves rendering only. It is NOT proof of authorisation: the Java tests prove the server's rules.
export const ADMIN_CAPS = ['team-access.read', 'team-access.report.read', 'operations.monitoring.read', 'operations.monitoring.report.read', 'operations.backups.read', 'operations.backups.report.read',
  'support.incidents.read', 'support.incidents.report.read', 'integrations.exchanges.read', 'integrations.exchanges.report.read'];
export const AUDIT_CAPS = ['audit-trail.read', 'audit-trail.report.read', 'team-access.read', 'team-access.report.read', 'reports.exports.read', 'reports.exports.report.read'];
const grant = (n: number) => ({ grantId: `g${n}`, subject: 'user.synthetic', role: 'auditor', resourceScope: 'tenant', purpose: 'audit_review', validFrom: '2026-01-01T00:00:00Z', validTo: '2027-01-01T00:00:00Z', requestedBy: 'admin.synthetic', state: 'ACTIVE' });
export const REPLIES: Record<string, unknown> = {
  '/access/report': { expiringWithin30Days: [grant(1), grant(2)], deniedAccessesByReason: { OUT_OF_SCOPE: 3, NO_GRANT: 4 } },
  '/operations/monitoring/report': { incidents: 9, open: 2, bySeverity: { SEV1: 1, SEV2: 1 }, services: [], resources: {}, sourceWatermark: null },
  '/operations/backups/report': { backups: 14, scheduled: 1, validated: 10, quarantined: 0, restored: 2, passed: 2, failed: 0, restoreSuccessRate: 0.5, meanRpoMinutes: 15, meanRtoMinutes: 42, maxRtoMinutes: 60, unresolvedExceptions: 3, sourceWatermark: null },
  '/support/incidents/report': { definitionVersion: '1', cases: 20, open: 6, resolved: 14, responded: 18, withinSla: 15, breached: 3, meanHoursToResponse: 2, securityIncidents: 1, accessGrants: 0, recurring: [], sourceWatermark: null },
  '/integrations/exchanges/report': { outboxPending: 7, outboxDeadLettered: 2, oldestPendingSeconds: 30, quarantined: 4, rejectedByReason: {}, appliedBySource: {}, highestVersionBySource: {} },
  '/audit/verification': { valid: true, verifiedCount: 1204, brokenAtSeq: null },
  '/audit/coverage': { total: 1204, allowed: 1100, denied: 104, byAction: {}, integrity: { valid: true, verifiedCount: 1204, brokenAtSeq: null } },
  '/reports/exports/report': { drafts: 2, approved: 1, sent: 5, reconciled: 4, sendFailed: 1, rejected: 0, supersededRevisions: 0, byRecipient: {} },
};
export interface HomeStub { caps: string[]; replies?: Record<string, unknown>; fail?: Record<string, number>; lang?: 'en' | 'fr'; delayMs?: number }

/** Signs in as a synthetic person and answers the API from synthetic data. */
export async function stubHome(page: Page, o: HomeStub): Promise<void> {
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt('admin.synthetic'), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const path = new URL(route.request().url()).pathname.replace(/^\/api\/v1\/(foundation\/)?/, '/');
    if (o.delayMs) await new Promise((r) => setTimeout(r, o.delayMs));
    const failing = Object.entries(o.fail ?? {}).find(([p]) => path.endsWith(p));
    if (failing) return route.fulfill({ status: failing[1], json: { error: 'ERR', reason: 'SERVER_ERROR' } });
    if (path.endsWith('/access/me')) return route.fulfill({ json: { subject: 'admin.synthetic', roles: [], capabilities: o.caps } });
    const body = (o.replies ?? REPLIES)[path];
    return route.fulfill({ json: body ?? [] });
  });
}
