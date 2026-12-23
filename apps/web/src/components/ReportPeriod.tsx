import { useState } from 'react';
import type { Key } from '../i18n';
import { useSession } from '../session';
import { listQuery } from './ListFilters';
import { Field, FilterBar } from './ui';

/** The period the counts of a report cover, chosen here and applied by the server. Not kept in the address: a list on the same page may carry its own period there. */
export function usePeriod() {
  const [v, set] = useState({ from: '', to: '' });
  return { v, set, chosen: Boolean(v.from || v.to), query: v.from && v.to && v.from > v.to ? '' : listQuery({ ...v, status: '' }, '') };
}

/** hint: which day of a record decides, and what is not limited by the period. */
export function PeriodBar({ period: { v, set }, hint = 'repCountHint' }: { period: ReturnType<typeof usePeriod>; hint?: Key }) {
  const { t } = useSession();
  return (<>
    <FilterBar>
      <Field label={t('repCountFrom')} hint={t(hint)}>{(id) => <input id={id} type="date" value={v.from} onChange={(e) => set({ ...v, from: e.target.value })} />}</Field>
      <Field label={t('repCountTo')}>{(id) => <input id={id} type="date" value={v.to} onChange={(e) => set({ ...v, to: e.target.value })} />}</Field>
    </FilterBar>
    {v.from && v.to && v.from > v.to && <p role="alert">{t('acctPeriodInvalid')}</p>}
  </>);
}
