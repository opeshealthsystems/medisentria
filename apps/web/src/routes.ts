// The single source of truth for navigation. Paths are human-readable; internal module and screen codes never appear here
// (they live only in docs/specifications/v3.14.0/traceability.csv). Nothing builds a URL from anything but this table.
export type AreaKey = 'overview' | 'teamAccess' | 'facilities' | 'regions' | 'codeSets' | 'auditTrail' | 'accountSecurity';

export interface AppRoute {
  key: AreaKey;
  path: string;
  /** Roles that see this area. The server still decides every request; this only decides what the menu shows. Empty = everyone signed in. */
  roles: readonly string[];
}

export const SIGN_IN_PATH = '/sign-in';

export const ROUTES: readonly AppRoute[] = [
  { key: 'overview', path: '/overview', roles: [] },
  { key: 'facilities', path: '/facilities', roles: ['facility_registrar', 'registry_steward', 'government_reviewer'] },
  { key: 'regions', path: '/administrative-areas', roles: ['registry_steward', 'government_reviewer', 'facility_registrar', 'tenant_admin'] },
  { key: 'codeSets', path: '/code-sets', roles: ['terminology_steward', 'clinical_reviewer', 'registry_steward', 'government_reviewer'] },
  { key: 'teamAccess', path: '/team-access', roles: ['security_admin', 'tenant_admin', 'privacy_officer', 'government_reviewer'] },
  { key: 'accountSecurity', path: '/account-security', roles: ['security_admin', 'tenant_admin', 'auditor'] },
  { key: 'auditTrail', path: '/audit-trail', roles: ['auditor', 'privacy_officer'] },
];

export const KNOWN_ROLES = [
  'registry_steward', 'government_reviewer', 'facility_registrar', 'security_admin', 'tenant_admin', 'privacy_officer',
  'auditor', 'terminology_steward', 'clinical_reviewer',
] as const;

export function routeFor(key: AreaKey): AppRoute {
  const found = ROUTES.find((r) => r.key === key);
  if (!found) throw new Error(`Unknown area ${key}`);
  return found;
}

export function canSee(route: AppRoute, roles: readonly string[]): boolean {
  return route.roles.length === 0 || route.roles.some((r) => roles.includes(r));
}

export function visibleRoutes(roles: readonly string[]): AppRoute[] {
  return ROUTES.filter((r) => canSee(r, roles));
}

export function routeByPath(path: string): AppRoute | undefined {
  return ROUTES.find((r) => r.path === path);
}
