import { api } from '../api';
import type { AreaKey } from '../routes';
import { useSession } from '../session';
import { useLoad } from './useLoad';

interface Scope { organisation: string; wholeOrganisation: boolean; facilities: string[]; areas: string[] }

/** First-phase pages and the permission whose reach decides what they show (the same one their server calls enforce). */
export const SCOPE_CAPABILITY: Partial<Record<AreaKey, string>> = {
  regions: 'administrative-areas.read', facilities: 'facilities.read', codeSets: 'code-sets.read', teamAccess: 'team-access.read', accountSecurity: 'account-security.read', auditTrail: 'audit-trail.read',
  dashboard: 'dashboard.read', dashboardFacility: 'dashboard.facility.read', dashboardDistrict: 'dashboard.district.read', dashboardRegion: 'dashboard.region.read',
  surveillanceOverview: 'surveillance.overview.read', surveillanceCases: 'surveillance.cases.read', surveillanceNotifications: 'surveillance.notifications.read',
  programmesMalaria: 'programmes.malaria.read', programmesMalariaFacility: 'programmes.malaria-facility-reports.read', programmesImmunisation: 'programmes.immunisation.read', reportsFacility: 'reports.facility.read', reportsFacilityPerformance: 'reports.facility-performance.read',
};

/** One line saying what this person's view of the page covers, from the server. Silent when it cannot be read: the page itself still works and is authorised on its own. */
export function ViewScope({ areaKey }: { areaKey: AreaKey }) {
  const { t, can } = useSession();
  const capability = SCOPE_CAPABILITY[areaKey];
  const ask = capability !== undefined && can(capability);
  const scope = useLoad<Scope | null>(() => (ask ? api<Scope>('GET', `/access/view-scope?capability=${encodeURIComponent(capability)}`) : Promise.resolve(null)), [ask, capability]);
  const s = scope.data;
  if (!s || typeof s.organisation !== 'string') return null;
  const org = s.organisation;
  const text = s.wholeOrganisation ? t('vsWhole', { org }) : (s.facilities ?? []).length ? t('vsFacilities', { org, list: s.facilities.join(', ') }) : (s.areas ?? []).length ? t('vsAreas', { org, list: s.areas.join(', ') }) : null;
  return text && <p className="muted view-scope">{text}</p>;
}
