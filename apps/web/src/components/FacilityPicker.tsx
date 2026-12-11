import { api } from '../api';
import { Field } from './ui';
import { useLoad } from './useLoad';
import { useSession } from '../session';

export interface FacilityOption { facilityRef: string; officialCode: string }

/** Chooses a registered facility for a programme record. The server lists only facilities the caller may use and checks the choice again. */
export function FacilityPicker({ base, value, onChange }: { base: string; value: string; onChange: (v: string) => void }) {
  const { t } = useSession();
  const options = useLoad(() => api<FacilityOption[]>('GET', `${base}/facilities`), [base]);
  return (
    <Field label={t('progFacility')} hint={t('progFacilityHelp')}>{(id) => (
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">{t('progFacilityNone')}</option>
        {(options.data ?? []).map((o) => <option key={o.facilityRef} value={o.facilityRef}>{o.officialCode}</option>)}
      </select>)}</Field>
  );
}
