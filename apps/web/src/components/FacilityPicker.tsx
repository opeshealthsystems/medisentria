import { api } from '../api';
import { Field } from './ui';
import { useLoad } from './useLoad';
import { useSession } from '../session';

export interface FacilityOption { facilityRef: string; officialCode: string; name?: string }

/** Server page size for facility options (ProgrammePaging.PAGE). */
export const FACILITY_PAGE = 200;

/** Reads every page of facility options: a full page means more may follow. */
export async function loadAllFacilities(fetchPage: (page: number) => Promise<FacilityOption[]>, maxPages = 50): Promise<FacilityOption[]> {
  const all: FacilityOption[] = [];
  for (let page = 0; page < maxPages; page++) {
    const rows = await fetchPage(page);
    all.push(...rows);
    if (rows.length < FACILITY_PAGE) break;
  }
  return all;
}

/** Chooses a registered facility for a programme record. The server lists only facilities the caller may use and checks the choice again. */
export function FacilityPicker({ base, value, onChange }: { base: string; value: string; onChange: (v: string) => void }) {
  const { t } = useSession();
  const options = useLoad(() => loadAllFacilities((page) => api<FacilityOption[]>('GET', `${base}/facilities?page=${page}`)), [base]);
  return (
    <Field label={t('progFacility')} hint={t('progFacilityHelp')}>{(id) => (
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">{t('progFacilityNone')}</option>
        {(options.data ?? []).map((o) => <option key={o.facilityRef} value={o.facilityRef}>{o.name && o.name !== o.officialCode ? `${o.name} (${o.officialCode})` : o.officialCode}</option>)}
      </select>)}</Field>
  );
}
