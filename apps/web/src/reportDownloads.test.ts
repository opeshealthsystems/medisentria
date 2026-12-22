import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

/** Every administration and analytics report page offers the governed CSV of its own report. */
const PAGES: [string, string][] = [
  ['packs', 'programme-definitions'], ['synchronisation', 'synchronisation'], ['patientIdentity', 'identity-patients'], ['dataQuality', 'data-quality'], ['notifications', 'notifications'],
  ['languages', 'languages'], ['healthWorkers', 'health-workers'], ['subscriptions', 'subscriptions'], ['workflows', 'workflows'], ['forms', 'forms'], ['exchanges', 'exchanges'],
  ['portal', 'developer-portal'], ['exports', 'report-exports'], ['population', 'population'], ['research', 'research'], ['maps', 'maps'], ['forecasting', 'forecasting'],
  ['indicators', 'indicators'], ['facilities', 'facilities'], ['backups', 'backups'], ['organisations', 'organisations'], ['supportIncidents', 'support-incidents'],
  ['monitoring', 'monitoring'], ['documents', 'documents'],
];

describe('report downloads', () => {
  it.each(PAGES)('%s shows the download once its report has loaded', (file, name) => {
    const source = readFileSync(new URL(`./pages/${file}.tsx`, import.meta.url), 'utf8');
    expect(source).toMatch(new RegExp(`\\.data && <ReportExport path=[^\\n]*report/export[^\\n]* filename="${name}-report\\.csv" />`));
  });
});
