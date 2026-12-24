import { useMemo } from 'react';
import { api, apiPage } from '../api';
import { today } from '../format';
import { useSession } from '../session';
import { useLoad } from './useLoad';

interface Named { code: string; name: string }
interface MapSnapshot { snapshotId: string; level: string; cells: { areaCode: string; areaName: string }[] }

/** The name of an administrative area from its code: from the register of areas when the person may read it, else from the newest maps. A code without a known name stays a code. */
export function useAreaNames(): (code: string) => string {
  const { can } = useSession();
  const register = can('administrative-areas.read'), maps = !register && can('analytics.maps.read');
  const load = useLoad<Named[]>(async () => {
    if (register) return api<Named[]>('GET', `/geography/units?asOf=${today()}`);
    if (!maps) return [];
    const newest = (await apiPage<MapSnapshot>('/analytics/maps?limit=10')).items;
    const ids = ['REGION', 'DISTRICT', 'HEALTH_AREA'].map((l) => newest.find((x) => x.level === l)?.snapshotId).filter((x) => x !== undefined);
    const full = await Promise.all(ids.map((id) => api<MapSnapshot>('GET', `/analytics/maps/${id}`)));
    return full.flatMap((x) => (x.cells ?? []).map((c) => ({ code: c.areaCode, name: c.areaName })));
  }, [register, maps]);
  const names = useMemo(() => new Map((Array.isArray(load.data) ? load.data : []).map((u) => [u.code, u.name])), [load.data]);
  return (code) => names.get(code) ?? code;
}
