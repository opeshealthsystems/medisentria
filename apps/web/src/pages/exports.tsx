import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface Exp { exportId: string; period: string; recipientRef: string; indicatorSet: string; definitionHash: string; revision: number; supersedes: string | null; state: string; createdBy: string; superseded: boolean; figures: Figure[]; feeds: Feed[]; attempts: number }
interface Rep { drafts: number; approved: number; sent: number; reconciled: number; sendFailed: number; rejected: number; supersededRevisions: number; byRecipient: Record<string, number> }

const E = '/reports/exports';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'RECONCILED' ? 'success' : ['SENT', 'APPROVED'].includes(s) ? 'info' : ['SEND_FAILED', 'REJECTED'].includes(s) ? 'danger' : 'neutral') as 'success' | 'info' | 'danger' | 'neutral';
function State({ x }: { x: Exp }) { const { t } = useSession(); return <span><StatusBadge text={t(`exps.${x.state}` as Key)} tone={tone(x.state)} />{x.superseded ? <> <StatusBadge text={t('expSuperseded')} tone="warning" /></> : null}</span>; }

export function ExportsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Exp>(E);
  const create = useAction();
  const [f, setF] = useState({ period: '', recipientRef: 'mock:ok', revision: false });
  const submit = async () => { const exportId = key.forContent(f); const v = await create.run(() => api<Exp>('POST', E, { exportId, level: 'AGGREGATE', ...f })); if (v) { key.done(); nav(paths.record('reportsExports', v.exportId)); } };
  return (
    <Page areaKey="reportsExports" kind="workspace" title={t('nav.reportsExports')} description={t('desc.reportsExports')}>
      <Notice kind="info" role="note">{t('expTestRoute')}</Notice>
      {can('reports.exports.create') && (
        <Section title={t('expCreate')}>
          <p className="muted">{t('expCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('expCreateDo')} onSubmit={submit}>
            <Field label={t('expPeriod')}>{(id) => <input id={id} type="month" value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required />}</Field>
            <Field label={t('expRecipient')}>{(id) => <select id={id} value={f.recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })}>{['mock:ok', 'mock:fail', 'mock:down'].map((r) => <option key={r} value={r}>{r}</option>)}</select>}</Field>
            <label><input type="checkbox" checked={f.revision} onChange={(e) => setF({ ...f, revision: e.target.checked })} /> {t('expRevision')}</label>
          </Form>{create.status}
        </Section>)}
      <Section title={t('expList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('expNone')}</p> : (
          <Table paged caption={t('expList')} head={[t('expPeriod'), t('expRecipient'), t('expRev'), t('status'), t('actions')]}
            rows={rows.map((x) => [x.period, x.recipientRef, `r${x.revision}`, <State key="s" x={x} />, <Link key={x.exportId} className="btn small" to={paths.record('reportsExports', x.exportId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function ExportsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const exp = useLoad(() => api<Exp>('GET', `${E}/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Exp | null>(null);
  const [text, setText] = useState('');
  const v = cur ?? exp.data;
  const base = `${E}/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Exp>('POST', `${base}/${path}`, body)); if (r) { setCur(r); key.done(); } };
  return (
    <Page areaKey="reportsExports" kind="record" title={t('recordTitle', { area: t('nav.reportsExports') })} recordLabel={v ? `${v.period} r${v.revision}` : undefined}>
      <Async load={exp}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.period} · ${v.recipientRef} · r${v.revision}`}>
          <Notice kind="info" role="note">{t('expTestRoute')}</Notice>
          <dl className="facts"><dt>{t('status')}</dt><dd><State x={v} /></dd><dt>{t('expHash')}</dt><dd><code>{v.definitionHash}</code></dd><dt>{t('expAttempts')}</dt><dd>{v.attempts}</dd></dl>
          {v.state === 'SENT' && <Notice kind="info" role="status">{t('expSentNote')}</Notice>}
          <Field label={t('expReference')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && !v.superseded && can('reports.exports.decide') && (<>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'APPROVE', approvalRef: text })}>{t('approve')}</button>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: text })}>{t('reject')}</button></>)}
            {['APPROVED', 'SEND_FAILED'].includes(v.state) && !v.superseded && can('reports.exports.send') && <button className="btn small" disabled={step.busy} onClick={() => run('dispatch', { attemptId: key.forContent({ id, n: v.attempts }) })}>{t('expSend')}</button>}
            {v.state === 'SENT' && can('reports.exports.send') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('reconciliation', { receiptRef: text })}>{t('expReconcile')}</button>}
          </div>
          {step.status}
        </Section>
        <Section title={t('expFigures')}>
          <Table caption={t('expFigures')} head={[t('what'), t('dashValue'), t('dashFreshness')]}
            rows={(v.figures ?? []).map((f) => [t(`gri.${f.key}` as Key), f.status === 'OK' ? String(f.value) : t(`dashs.${f.status}` as Key), t(`dashf.${f.freshness}` as Key)])} />
          <p className="muted">{t('expFeedsAt', { when: (v.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}` as Key)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ') })}</p>
        </Section>
      </>)}
    </Page>
  );
}

export function ExportsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${E}/report`));
  return (
    <Page areaKey="reportsExports" kind="reports" title={t('reportsTitle', { area: t('nav.reportsExports') })}>
      <Async load={r}>{(x) => (
        <Section title={t('expSummary')}>
          <Table caption={t('expSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('exps.DRAFT'), String(x.drafts)], [t('exps.APPROVED'), String(x.approved)], [t('exps.SENT'), String(x.sent)], [t('exps.RECONCILED'), String(x.reconciled)], [t('exps.SEND_FAILED'), String(x.sendFailed)], [t('exps.REJECTED'), String(x.rejected)], [t('expSuperseded'), String(x.supersededRevisions)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${E}/report/export`} filename="report-exports-report.csv" />}
    </Page>
  );
}
