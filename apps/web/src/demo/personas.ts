import { CATALOG } from './catalog';
import { AREAS } from '../routes';

/** Demo people. Each one holds a set of the server's capabilities; the real server would decide this from the person's grants. */
export type Mode = 'all' | 'read' | 'work' | 'decide';
export interface Persona { id: string; en: string; fr: string; roles: string[]; prefixes: string[]; mode: Mode }

export const PERSONAS: Persona[] = [
  { id: 'surveillance-officer', en: 'Surveillance officer', fr: 'Agent de surveillance', roles: ['surveillance_officer'], mode: 'work',
    prefixes: ['surveillance.', 'dashboard.read', 'dashboard.report.read', 'dashboard.snapshot', 'emergencies.', 'reports.programme-definitions', 'analytics.maps', 'analytics.indicators'] },
  { id: 'facility', en: 'Facility user', fr: 'Utilisateur de formation sanitaire', roles: ['facility_admin'], mode: 'work',
    prefixes: ['dashboard.facility', 'reports.facility', 'facilities', 'programmes.', 'community.', 'logistics.', 'identity.patients', 'reports.data-quality', 'surveillance.cases', 'surveillance.notifications', 'surveillance.laboratory'] },
  { id: 'district', en: 'District officer', fr: 'Agent de district', roles: ['district_officer'], mode: 'work',
    prefixes: ['dashboard.district', 'dashboard.read', 'reports.facility', 'programmes.', 'logistics.', 'surveillance.', 'community.'] },
  { id: 'regional', en: 'Regional officer', fr: 'Agent régional', roles: ['regional_data_officer'], mode: 'read',
    prefixes: ['dashboard.region', 'dashboard.read', 'dashboard.report', 'analytics.', 'programmes.', 'logistics.', 'reports.'] },
  { id: 'clinician', en: 'Clinician', fr: 'Clinicien', roles: ['clinical_reviewer'], mode: 'work',
    prefixes: ['programmes.', 'surveillance.cases', 'surveillance.laboratory', 'surveillance.pharmacovigilance', 'surveillance.vaccine-safety', 'surveillance.contacts', 'surveillance.notifications', 'identity.patients'] },
  { id: 'records', en: 'Records officer', fr: 'Agent des registres', roles: ['registry_steward'], mode: 'work',
    prefixes: ['identity.patients', 'surveillance.mortality', 'integrations.civil-registration', 'documents', 'administration.forms', 'governance.consent'] },
  { id: 'national-programme', en: 'National programme officer', fr: 'Responsable de programme national', roles: ['analyst'], mode: 'work',
    prefixes: ['programmes.', 'analytics.', 'dashboard', 'reports.', 'logistics.', 'community.', 'emergencies.', 'surveillance.'] },
  { id: 'administrator', en: 'Administrator', fr: 'Administrateur', roles: ['security_admin', 'tenant_admin'], mode: 'all',
    prefixes: ['administration.', 'administrative-areas', 'facilities', 'code-sets', 'team-access', 'account-security', 'operations.', 'support.', 'integrations.', 'synchronisation', 'identity.', 'documents', 'audit-trail'] },
  { id: 'auditor', en: 'Auditor', fr: 'Auditeur', roles: ['auditor'], mode: 'read', prefixes: [''] },
  { id: 'approver', en: 'Approver', fr: 'Approbateur', roles: ['government_reviewer'], mode: 'decide', prefixes: [''] },
];

const DECIDE = /(decide|approve|publish|activate|review|contain|revoke|sign|certify|release)/;
const READ = /\.(read|report\.read)$/;

// Every capability the app knows: the ones the pages check plus the ones each area needs to open its pages.
const UNIVERSE = [...new Set([...CATALOG.caps, ...AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])])].sort();

export function capabilitiesOf(p: Persona): string[] {
  return UNIVERSE.filter((c) => {
    if (!p.prefixes.some((x) => c.startsWith(x))) return false;
    if (p.mode === 'all') return true;
    if (p.mode === 'read') return READ.test(c);
    if (p.mode === 'work') return READ.test(c) || !DECIDE.test(c);
    return READ.test(c) || DECIDE.test(c);
  });
}

export const personaById = (id: string | null | undefined): Persona => PERSONAS.find((p) => p.id === id) ?? PERSONAS[0];

/** A labelled synthetic token: not a credential, it only carries the demo persona's name. */
export function demoToken(p: Persona): string {
  const b = (o: object) => btoa(JSON.stringify(o)).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
  return `${b({ alg: 'none' })}.${b({ sub: `demo.${p.id}@example.test`, demo: true, persona: p.id })}.demo`;
}
export function personaOfToken(token: string | null): Persona {
  try { return personaById(JSON.parse(atob((token ?? '').split('.')[1].replaceAll('-', '+').replaceAll('_', '/'))).persona); } catch { return PERSONAS[0]; }
}
