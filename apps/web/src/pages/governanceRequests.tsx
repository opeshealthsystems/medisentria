import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { reasonText } from '../codes';
import { Entry } from '../components/AreaBoard';
import { personText, readable } from './opsText';
import { useSession } from '../session';

interface Request { requestId: string; kind: string; resourceType: string; resourceRef: string; auditSeq: number | null; reasonCode: string; openedBy: string; createdAt: string; state: string; decisionRef: string | null; copiesHandling: string | null; backupHandling: string | null; decidedBy: string | null; onHold: boolean }

const G = '/audit/governance-requests';
const KINDS = ['INCIDENT', 'DISCLOSURE', 'RETENTION', 'LEGAL_HOLD', 'HOLD_RELEASE', 'CORRECTION'];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';

/** Requests about a record after an audit review; a second person decides and says what happens to copies and backups. */
export function GovernanceRequestSection() {
  const { t, lang, can, subject } = useSession();
  const list = usePagedList<Request>(G, 10);
  const step = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ kind: 'INCIDENT', resourceType: '', resourceRef: '', reasonCode: '' });
  const [d, setD] = useState({ decisionRef: '', copiesHandling: 'NOT_HELD', backupHandling: 'EXPIRES' });
  const canDecide = can('audit-trail.export.decide');
  const open = async () => { if (await step.run(() => api('POST', G, { requestId: key.forContent(f), ...f }))) { key.done(); setF({ ...f, resourceRef: '', reasonCode: '' }); list.reload(); } };
  const decide = async (id: string, outcome: string) => {
    const body = { outcome, decisionRef: d.decisionRef, ...(outcome === 'APPLIED' ? { copiesHandling: d.copiesHandling, backupHandling: d.backupHandling } : {}) };
    if (await step.run(() => api('POST', `${G}/${encodeURIComponent(id)}/decision`, body))) list.reload();
  };
  const select = (id: string, value: string, options: string[], prefix: string, set: (v: string) => void) => <select id={id} value={value} onChange={(e) => set(e.target.value)}>{options.map((o) => <option key={o} value={o}>{t(`${prefix}.${o}` as Key)}</option>)}</select>;
  return (
    <><Section title={t('gvTitle')}>
      <p className="muted">{t('gvHelp')}</p>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('gvNone')}</p> : (<>
        {canDecide && rows.some((r) => r.state === 'OPEN' && r.openedBy !== subject) && <div className="row-actions">
          <Field label={t('gvDecisionRef')}>{(id) => <input id={id} value={d.decisionRef} onChange={(e) => setD({ ...d, decisionRef: e.target.value })} pattern={REF} />}</Field>
          <Field label={t('gvCopies')}>{(id) => select(id, d.copiesHandling, ['NOT_HELD', 'CLEARED', 'RESTRICTED'], 'gvc', (copiesHandling) => setD({ ...d, copiesHandling }))}</Field>
          <Field label={t('gvBackups')}>{(id) => select(id, d.backupHandling, ['EXPIRES', 'RESTRICTED', 'NOT_HELD'], 'gvb', (backupHandling) => setD({ ...d, backupHandling }))}</Field>
        </div>}
        <Table paged caption={t('gvTitle')} head={[t('gvKind'), t('gvRecord'), t('gvReason'), t('status'), t('gvOutcome'), t('actions')]}
          rows={rows.map((r) => [t(`gvk.${r.kind}` as Key), <span key="r">{readable(r.resourceType)} {readable(r.resourceRef)} {r.onHold && <StatusBadge text={t('gvOnHold')} tone="warning" />}</span>, `${reasonText(r.reasonCode, lang)} · ${personText(r.openedBy)} · ${when(r.createdAt, lang)}`,
            <StatusBadge key="s" text={t(`gvs.${r.state}` as Key)} tone={r.state === 'OPEN' ? 'info' : r.state === 'APPLIED' ? 'success' : 'neutral'} />,
            r.state === 'OPEN' ? '—' : [r.decisionRef, r.copiesHandling && `${t('gvCopies')}: ${t(`gvc.${r.copiesHandling}` as Key)}`, r.backupHandling && `${t('gvBackups')}: ${t(`gvb.${r.backupHandling}` as Key)}`, r.decidedBy && personText(r.decidedBy)].filter(Boolean).join(' · '),
            r.state === 'OPEN' && canDecide && r.openedBy !== subject ? <span key="a" className="row-actions"><button type="button" className="btn small" disabled={!d.decisionRef || step.busy} onClick={() => decide(r.requestId, 'APPLIED')}>{t('gvApply')}</button><button type="button" className="btn small" disabled={!d.decisionRef || step.busy} onClick={() => decide(r.requestId, 'REFUSED')}>{t('gvRefuse')}</button></span> : ''])} />
      </>)}</Async>
      {step.status}
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
    <Entry title={t('opsNewRequest')}>
      <Form busy={step.busy} submitLabel={t('gvOpen')} onSubmit={open}>
        <Field label={t('gvKind')}>{(id) => select(id, f.kind, KINDS, 'gvk', (kind) => setF({ ...f, kind }))}</Field>
        <Field label={t('gvType')} hint={t('gvTypeHint')}>{(id) => <input id={id} value={f.resourceType} onChange={(e) => setF({ ...f, resourceType: e.target.value })} required pattern={CODE} />}</Field>
        <Field label={t('gvRef')}>{(id) => <input id={id} value={f.resourceRef} onChange={(e) => setF({ ...f, resourceRef: e.target.value })} required pattern={REF} />}</Field>
        <Field label={t('gvReason')} hint={t('cmWhyHint')}>{(id) => <input id={id} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
      </Form>
      {step.status}
    </Entry></>
  );
}
