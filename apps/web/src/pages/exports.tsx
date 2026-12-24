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
import { AreaStrip, BarList, Charts, Entry, Facts, useAreaReport } from '../components/AreaBoard';
import { loc, monthText, recipientText } from '../format';

interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface Exp { exportId: string; period: string; recipientRef: string; indicatorSet: string; definitionHash: string; revision: number; supersedes: string | null; state: string; createdBy: string; superseded: boolean; figures: Figure[]; feeds: Feed[]; attempts: number }
interface Rep { drafts: number; approved: number; sent: number; reconciled: number; sendFailed: number; rejected: number; supersededRevisions: number; byRecipient: Record<string, number> }

const E = '/reports/exports';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'RECONCILED' ? 'success' : ['SENT', 'APPROVED'].includes(s) ? 'info' : ['SEND_FAILED', 'REJECTED'].includes(s) ? 'danger' : 'neutral') as 'success' | 'info' | 'danger' | 'neutral';
function State({ x }: { x: Exp }) { const { t } = useSession(); return <span><StatusBadge text={t(`exps.${x.state}` as Key)} tone={tone(x.state)} />{x.superseded ? <> <StatusBadge text={t('expSuperseded')} tone="warning" /></> : null}</span>; }

function ExportCharts({ x }: { x: Rep }) {
  const { t, lang } = useSession();
  return (
    <Charts>
      <BarList title={t('vizExports')} bars={[{ key: 'd', label: t('exps.DRAFT'), value: x.drafts, tone: 'wait' }, { key: 'a', label: t('exps.APPROVED'), value: x.approved, tone: 'wait' }, { key: 's', label: t('exps.SENT'), value: x.sent }, { key: 'r', label: t('exps.RECONCILED'), value: x.reconciled, tone: 'good' }, { key: 'f', label: t('exps.SEND_FAILED'), value: x.sendFailed, tone: 'act' }, { key: 'j', label: t('exps.REJECTED'), value: x.rejected, tone: 'act' }]} />
      <BarList title={t('vizByReceiver')} bars={Object.entries(x.byRecipient ?? {}).sort((a, b) => b[1] - a[1]).slice(0, 8).map(([k, n]) => ({ key: k, label: recipientText(k, lang), value: n }))} />
    </Charts>
  );
}

export function ExportsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Exp>(E, 25);
  const create = useAction();
  const report = useAreaReport<Rep>('reportsExports');
  const [f, setF] = useState({ period: '', recipientRef: 'mock:ok', revision: false });
  const submit = async () => { const exportId = key.forContent(f); const v = await create.run(() => api<Exp>('POST', E, { exportId, level: 'AGGREGATE', ...f })); if (v) { key.done(); nav(paths.record('reportsExports', v.exportId)); } };
  return (
    <Page areaKey="reportsExports" kind="workspace" title={t('nav.reportsExports')} description={t('desc.reportsExports')}>
      <AreaStrip areaKey="reportsExports" report={report} />
      {report.data && !report.error && <ExportCharts x={report.data} />}
      <Section title={t('expList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('expNone')}</p> : (
          <Table paged caption={t('expList')} head={[t('expPeriod'), t('expRecipient'), t('expRev'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="p">{monthText(x.period, lang)}</strong>, recipientText(x.recipientRef, lang), String(x.revision), <State key="s" x={x} />, <Link key={x.exportId} className="btn small" to={paths.record('reportsExports', x.exportId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('reports.exports.create') && (
        <Entry title={t('expCreate')}>
          <p className="muted">{t('expCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('expCreateDo')} onSubmit={submit}>
            <Field label={t('expPeriod')}>{(id) => <input id={id} type="month" value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required />}</Field>
            <Field label={t('expRecipient')}>{(id) => <select id={id} value={f.recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })}>{['mock:ok', 'mock:fail', 'mock:down'].map((r) => <option key={r} value={r}>{recipientText(r, lang)}</option>)}</select>}</Field>
            <label><input type="checkbox" checked={f.revision} onChange={(e) => setF({ ...f, revision: e.target.checked })} /> {t('expRevision')}</label>
          </Form>{create.status}
        </Entry>)}
      <Notice kind="info" role="note">{t('expTestRoute')}</Notice>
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
    <Page areaKey="reportsExports" kind="record" title={t('recordTitle', { area: t('nav.reportsExports') })} recordLabel={v ? `${monthText(v.period, lang)} · ${t('expRev')} ${v.revision}` : undefined}>
      <Async load={exp}>{() => null}</Async>
      {v && (<>
        <Section title={`${monthText(v.period, lang)} · ${recipientText(v.recipientRef, lang)} · ${t('expRev')} ${v.revision}`}>
          <Notice kind="info" role="note">{t('expTestRoute')}</Notice>
          <Facts items={[{ label: t('status'), value: <State x={v} /> }, { label: t('expRecipient'), value: recipientText(v.recipientRef, lang) }, { label: t('expRev'), value: v.revision }, { label: t('expAttempts'), value: v.attempts }]} />
          {v.state === 'SENT' && <Notice kind="info" role="status">{t('expSentNote')}</Notice>}
          {!v.superseded && ((v.state === 'DRAFT' && can('reports.exports.decide')) || (['APPROVED', 'SEND_FAILED', 'SENT'].includes(v.state) && can('reports.exports.send'))) && <div className="next-step">
          {['DRAFT', 'SENT'].includes(v.state) && <Field label={t('expReference')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && !v.superseded && can('reports.exports.decide') && (<>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'APPROVE', approvalRef: text })}>{t('approve')}</button>
              <button className="btn small" disabled={!text || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: text })}>{t('reject')}</button></>)}
            {['APPROVED', 'SEND_FAILED'].includes(v.state) && !v.superseded && can('reports.exports.send') && <button className="btn small" disabled={step.busy} onClick={() => run('dispatch', { attemptId: key.forContent({ id, n: v.attempts }) })}>{t('expSend')}</button>}
            {v.state === 'SENT' && can('reports.exports.send') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('reconciliation', { receiptRef: text })}>{t('expReconcile')}</button>}
          </div>
          </div>}
          {step.status}
          <details><summary>{t('vizTechnical')}</summary><p>{t('expHash')}: <code>{v.definitionHash}</code></p></details>
        </Section>
        <Section title={t('expFigures')}>
          <Table caption={t('expFigures')} head={[t('dashFigure'), t('dashValue'), t('dashFreshness')]}
            rows={(v.figures ?? []).map((f) => [t(`gri.${f.key}` as Key), f.status === 'OK' ? (f.value ?? 0).toLocaleString(loc(lang)) : t(`dashs.${f.status}` as Key), t(`dashf.${f.freshness}` as Key)])} />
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
          <ExportCharts x={x} />
          <Table caption={t('expSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('exps.DRAFT'), String(x.drafts)], [t('exps.APPROVED'), String(x.approved)], [t('exps.SENT'), String(x.sent)], [t('exps.RECONCILED'), String(x.reconciled)], [t('exps.SEND_FAILED'), String(x.sendFailed)], [t('exps.REJECTED'), String(x.rejected)], [t('expSuperseded'), String(x.supersededRevisions)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${E}/report/export`} filename="report-exports-report.csv" />}
    </Page>
  );
}
