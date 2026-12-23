import { useState } from 'react';
import { api } from '../api';
import { Async, Pager, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { useSession } from '../session';
import { kindName } from './kinds';
import type { Issued } from './register';
import { p } from './words';

/** What this person printed or downloaded, and the way to withdraw a document that should not be used. */
export function IssuedDocuments() {
  const { lang } = useSession(), list = usePagedList<Issued>('/printed-documents', 20), step = useAction(), [asking, setAsking] = useState<string | null>(null);
  const w = (k: Parameters<typeof p>[1]) => p(lang, k);
  const withdraw = async (id: string) => { if (await step.run(() => api('POST', `/printed-documents/${encodeURIComponent(id)}/withdrawal`))) { setAsking(null); list.reload(); } };
  return (
    <Section title={w('mine')}>
      <p className="muted">{w('mineSay')}</p>
      {step.status}
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{w('mineNone')}</p> : (
        <Table paged caption={w('mine')} head={[w('number'), w('kind'), w('date'), w('state'), w('action')]} rows={rows.map((r) => [r.number, kindName(r.kind, lang) + (r.place ? ` · ${r.place}` : ''), when(r.issuedAt, lang),
          <StatusBadge key="s" text={w(r.withdrawnAt ? 'withdrawn' : 'valid')} tone={r.withdrawnAt ? 'danger' : 'success'} />,
          r.withdrawnAt ? '' : asking === r.documentId
            ? <span key="a" className="confirm-inline" role="group" aria-label={w('withdrawAsk')}><span className="confirm-text">{w('withdrawAsk')}</span><button type="button" className="btn small danger" disabled={step.busy} onClick={() => void withdraw(r.documentId)}>{w('withdraw')}</button><button type="button" className="btn small" onClick={() => setAsking(null)}>{w('cancel')}</button></span>
            : <button key="a" type="button" className="btn small" aria-label={`${w('withdraw')} ${r.number}`} onClick={() => setAsking(r.documentId)}>{w('withdraw')}</button>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}
