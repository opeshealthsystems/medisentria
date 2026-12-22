import { useState } from 'react';
import type { ReactNode } from 'react';
import { useSession } from '../session';
import { Async, Field, FilterBar, Pager, Section, Table } from './ui';
import { usePagedList } from './usePagedList';

/** The rows a version or release holds, searched and paged by the server, so a reviewer sees what they approve. path is the numbered-page list (100 rows a page). */
export function HeldRows<T>({ title, path, head, row }: { title: string; path: string; head: string[]; row: (item: T) => ReactNode[] }) {
  const { t } = useSession();
  const [draft, setDraft] = useState('');
  const [search, setSearch] = useState('');
  const list = usePagedList<T>(`${path}${search ? `?search=${encodeURIComponent(search)}` : ''}`, undefined, 100);
  return (
    <Section title={title}>
      <FilterBar onSubmit={(e) => { e.preventDefault(); setSearch(draft.trim()); }}>
        <Field label={t('heldSearch')}>{(id) => <input id={id} type="search" value={draft} maxLength={100} onChange={(e) => { setDraft(e.target.value); if (e.target.value === '') setSearch(''); }} />}</Field>
        <div className="row-actions"><button type="submit" className="btn small">{t('lfSearchDo')}</button></div>
      </FilterBar>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t(search ? 'filterNoMatch' : 'none')}</p> : <Table paged caption={title} head={head} rows={rows.map(row)} />}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}
