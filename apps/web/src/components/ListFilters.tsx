import { useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { isoDate, oneOf, useUrlFilters, type FilterSpec } from '../hooks/useUrlFilters';
import { useSession } from '../session';
import { Field, FilterBar } from './ui';

/** The query string a filtered list sends to the server ('' when nothing is chosen). */
export function listQuery(v: Readonly<Record<string, string>>, search: string): string {
  const q = new URLSearchParams();
  const { from, to, status, ...more } = v;
  for (const [k, val] of Object.entries({ from, to, status, ...more, search: search.trim() })) if (val) q.set(k, val);
  const s = q.toString();
  return s ? `?${s}` : '';
}

/**
 * Filters of a paged work list, applied by the server so a match is never hidden behind a page that is not loaded yet. Dates and status live in the address bar;
 * the search text does not, because it may hold a reference to a person. more: further choices of one page (a role, a code system), a constant of the module; its fields are the children of ListFilters.
 */
const NO_MORE: FilterSpec = {};
export function useListFilters(statuses: readonly string[], more: FilterSpec = NO_MORE) {
  const spec = useMemo<FilterSpec>(() => ({ ...more, from: isoDate, to: isoDate, status: oneOf(statuses) }), [statuses, more]);
  const [v, set] = useUrlFilters(spec);
  const [search, setSearch] = useState('');
  return { statuses, v, set, search, setSearch, query: listQuery(v, search), active: Boolean(Object.values(v).some(Boolean) || search) };
}

export function ListFilters({ filters, statusLabel, statusText, searchLabel, dateHint, children }: { filters: ReturnType<typeof useListFilters>; statusLabel?: string; statusText: (s: string) => string; searchLabel: string; dateHint: string; children?: ReactNode }) {
  const { t } = useSession();
  const { v, set, search, setSearch, statuses, active } = filters;
  const [draft, setDraft] = useState(search);
  return (<>
    <FilterBar onSubmit={(e) => { e.preventDefault(); setSearch(draft); }}>
      <Field label={t('lfFrom')} hint={dateHint}>{(id) => <input id={id} type="date" value={v.from} onChange={(e) => set({ from: e.target.value, ...(v.to && e.target.value > v.to ? { to: e.target.value } : {}) })} />}</Field>
      <Field label={t('lfTo')}>{(id) => <input id={id} type="date" value={v.to} onChange={(e) => set({ to: e.target.value, ...(v.from && e.target.value && e.target.value < v.from ? { from: e.target.value } : {}) })} />}</Field>
      <Field label={statusLabel ?? t('status')}>{(id) => (
        <select id={id} value={v.status} onChange={(e) => set({ status: e.target.value })}><option value="">{t('filterAll')}</option>{statuses.map((s) => <option key={s} value={s}>{statusText(s)}</option>)}</select>)}</Field>
      {children}
      <Field label={searchLabel}>{(id) => <input id={id} type="search" value={draft} maxLength={100} onChange={(e) => { setDraft(e.target.value); if (e.target.value === '') setSearch(''); }} />}</Field>
      <div className="row-actions"><button type="submit" className="btn small">{t('lfSearchDo')}</button>
        {active && <button type="button" className="btn small" onClick={() => { set(Object.fromEntries(Object.keys(v).map((k) => [k, '']))); setDraft(''); setSearch(''); }}>{t('dashx.reset')}</button>}</div>
    </FilterBar>
  </>);
}
