import { useThreshold } from '../components/useThreshold';
import { ConfirmButton } from '../components/ConfirmButton';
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
import { AreaStrip, BarList, Charts, Entry, Facts, useAreaReport, type Bar } from '../components/AreaBoard';
import { dayText, monthText, recipientText } from '../format';

interface OutSummary { outputId: string; period: string; state: string; createdBy: string }
interface Req { requestId: string; title: string; researchQuestion: string; protocolRef: string; ethicsRef: string; dataUseAgreementRef: string; recipientRef: string; variables: string[]; retentionDays: number; expiresOn: string;
  state: string; contentHash: string; proposedBy: string; proposedAt: string; decidedBy: string | null; decisionRef: string | null; outputs: OutSummary[] }
interface Fig { variable: string; value: number | null; status: string }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface Out { outputId: string; requestId: string; period: string; level: string; definitionHash: string; state: string; createdBy: string; figures: Fig[]; feeds: Feed[]; attempts: number }
interface IndRef { indicatorId: string; key: string; version: number; name: string; state: string }
interface Evalu { evaluationId: string; evaluationKey: string; version: number; question: string; comparisonStart: string; comparisonEnd: string; indicators: IndRef[]; findings: string; state: string; superseded: boolean; contentHash: string; createdBy: string; decidedBy: string | null }
interface Study { requestId: string; title: string; recipientRef: string; state: string; expiresOn: string; retentionDays: number; outputsReleased: number; outputsPending: number }
interface Rep { requestsByState: Record<string, number>; outputsByState: Record<string, number>; evaluationsByState: Record<string, number>; approvedStudies: Study[]; expiringWithin30Days: Study[]; figuresSuppressed: number; figuresNotConfigured: number; smallCountThreshold: number }

const R = '/analytics/research';
/** The governed aggregate figures a study may ask for. The server holds the authoritative list and refuses anything else. */
const VARIABLES = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (['APPROVED', 'RECONCILED'].includes(s) ? 'success' : ['SENT'].includes(s) ? 'info' : ['REJECTED', 'REVOKED', 'EXPIRED', 'SEND_FAILED'].includes(s) ? 'danger' : 'neutral') as 'success' | 'info' | 'danger' | 'neutral';
function ReqState({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`resstate.${s}` as Key)} tone={tone(s)} />; }
function OutState({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`resout.${s}` as Key)} tone={tone(s)} />; }
function EvalState({ x }: { x: Evalu }) { const { t } = useSession(); return <span><StatusBadge text={t(`reseval.${x.state}` as Key)} tone={tone(x.state)} />{x.superseded ? <> <StatusBadge text={t('resSuperseded')} tone="warning" /></> : null}</span>; }
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';

function StudyCharts({ x }: { x: Rep }) {
  const { t } = useSession();
  const bars = (m: Record<string, number> | undefined, prefix: string): Bar[] => Object.entries(m ?? {}).map(([k, n]) => ({ key: k, label: t(`${prefix}.${k}` as Key), value: n, tone: ['APPROVED', 'RECONCILED'].includes(k) ? 'good' : ['PROPOSED', 'DRAFT'].includes(k) ? 'wait' : ['REJECTED', 'REVOKED', 'EXPIRED', 'SEND_FAILED'].includes(k) ? 'act' : undefined }));
  return <Charts><BarList title={t('resList')} bars={bars(x.requestsByState, 'resstate')} /><BarList title={t('resOutputs')} bars={bars(x.outputsByState, 'resout')} /><BarList title={t('resEvaluations')} bars={bars(x.evaluationsByState, 'reseval')} /></Charts>;
}

export function ResearchWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const evKey = useRequestKey();
  const list = usePagedList<Req>(R, 25);
  const report = useAreaReport<Rep>('analyticsResearch');
  const evals = usePagedList<Evalu>(`${R}/evaluations`, 25);
  const create = useAction();
  const createEval = useAction();
  const decideEval = useAction();
  const [f, setF] = useState({ title: '', researchQuestion: '', protocolRef: '', ethicsRef: '', dataUseAgreementRef: '', recipientRef: 'mock:ok', retentionDays: '365', expiresOn: '', variables: [] as string[] });
  const [e, setE] = useState({ evaluationKey: '', version: '1', question: '', comparisonStart: '', comparisonEnd: '', indicatorIds: '', findings: '' });
  const [ref, setRef] = useState('');
  const [picked, setPicked] = useState<Evalu | null>(null);
  const toggle = (v: string) => setF({ ...f, variables: f.variables.includes(v) ? (f.variables ?? []).filter((x) => x !== v) : [...f.variables, v] });
  const submit = async () => {
    const body = { ...f, retentionDays: Number(f.retentionDays) };
    const requestId = key.forContent(body);
    const v = await create.run(() => api<Req>('POST', R, { requestId, ...body }));
    if (v) { key.done(); nav(paths.record('analyticsResearch', v.requestId)); }
  };
  const submitEval = async () => {
    const body = { ...e, version: Number(e.version), indicatorIds: e.indicatorIds.split(/[\s,]+/).filter(Boolean) };
    const evaluationId = evKey.forContent(body);
    const v = await createEval.run(() => api<Evalu>('POST', `${R}/evaluations`, { evaluationId, ...body }));
    if (v) { evKey.done(); setPicked(v); evals.reload(); }
  };
  const decide = async (decision: string) => {
    if (!picked) return;
    const r = await decideEval.run(() => api<Evalu>('POST', `${R}/evaluations/${picked.evaluationId}/decision`, { decision, approvalRef: ref }));
    if (r) { setPicked(r); evals.reload(); }
  };
  return (
    <Page areaKey="analyticsResearch" kind="workspace" title={t('nav.analyticsResearch')} description={t('desc.analyticsResearch')}>
      <AreaStrip areaKey="analyticsResearch" report={report} />
      {report.data && !report.error && <StudyCharts x={report.data} />}
      <Section title={t('resList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('resNone')}</p> : (
          <Table paged caption={t('resList')} head={[t('resTitle'), t('resRecipient'), t('resExpires'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="t">{x.title}</strong>, recipientText(x.recipientRef, lang), dayText(x.expiresOn, lang), <ReqState key="s" s={x.state} />, <Link key={x.requestId} className="btn small" to={paths.record('analyticsResearch', x.requestId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      <Section title={t('resEvaluations')}>
        <p className="muted">{t('resEvaluationsHelp')}</p>
        <Async load={evals}>{(rows) => rows.length === 0 ? <p className="muted">{t('resEvalNone')}</p> : (
          <Table paged caption={t('resEvaluations')} head={[t('resEvalQuestion'), t('resEvalVersion'), t('resEvalPeriod'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="q">{x.question}</strong>, String(x.version), `${monthText(x.comparisonStart, lang)} – ${monthText(x.comparisonEnd, lang)}`, <EvalState key="s" x={x} />, <button key={x.evaluationId} className="btn small" onClick={() => setPicked(x)}>{t('resShow')}</button>])} />
        )}</Async><Pager list={evals} count={evals.data?.length ?? 0} />
        {picked && (
          <div role="region" aria-label={t('resEvalDetail')}>
            <Facts items={[{ label: t('resEvalKey'), value: `${picked.evaluationKey} · ${t('resEvalVersion')} ${picked.version}` }, { label: t('status'), value: <EvalState x={picked} /> }, { label: t('resEvalPeriod'), value: `${monthText(picked.comparisonStart, lang)} – ${monthText(picked.comparisonEnd, lang)}` }, { label: t('resProposedBy'), value: picked.createdBy }, picked.decidedBy && { label: t('resDecidedBy'), value: picked.decidedBy },
              { label: t('resEvalQuestion'), value: picked.question, wide: true }, { label: t('resEvalIndicators'), value: (picked.indicators ?? []).map((i) => `${i.name} (v${i.version})`).join('; '), wide: true }, { label: t('resEvalFindings'), value: picked.findings, wide: true }]} />
            {picked.state === 'PROPOSED' && can('analytics.research.decide') && (<div className="next-step">
              <Field label={t('resReference')}>{(fid) => <input id={fid} value={ref} onChange={(ev) => setRef(ev.target.value)} pattern={REF} />}</Field>
              <div className="row-actions" aria-live="polite">
                <button className="btn small" disabled={!ref || decideEval.busy} onClick={() => decide('APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!ref || decideEval.busy} onClick={() => decide('REJECT')}>{t('reject')}</button>
              </div></div>)}
            {decideEval.status}
          </div>)}
      </Section>
      {can('analytics.research.propose') && (
        <Entry title={t('resCreate')}>
          <p className="muted">{t('resCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('resCreateDo')} onSubmit={submit}>
            <Field label={t('resTitle')}>{(id) => <input id={id} value={f.title} maxLength={200} onChange={(ev) => setF({ ...f, title: ev.target.value })} required />}</Field>
            <Field label={t('resQuestion')}>{(id) => <textarea id={id} value={f.researchQuestion} maxLength={1000} onChange={(ev) => setF({ ...f, researchQuestion: ev.target.value })} required />}</Field>
            <Field label={t('resProtocol')}>{(id) => <input id={id} value={f.protocolRef} pattern={REF} onChange={(ev) => setF({ ...f, protocolRef: ev.target.value })} required />}</Field>
            <Field label={t('resEthics')}>{(id) => <input id={id} value={f.ethicsRef} pattern={REF} onChange={(ev) => setF({ ...f, ethicsRef: ev.target.value })} required />}</Field>
            <Field label={t('resDua')}>{(id) => <input id={id} value={f.dataUseAgreementRef} pattern={REF} onChange={(ev) => setF({ ...f, dataUseAgreementRef: ev.target.value })} required />}</Field>
            <Field label={t('resRecipient')} hint={t('resRecipientHint')}>{(id) => <select id={id} value={f.recipientRef} onChange={(ev) => setF({ ...f, recipientRef: ev.target.value })}>{['mock:ok', 'mock:fail', 'mock:down'].map((r) => <option key={r} value={r}>{recipientText(r, lang)}</option>)}</select>}</Field>
            <Field label={t('resRetention')}>{(id) => <input id={id} type="number" min={1} max={3650} value={f.retentionDays} onChange={(ev) => setF({ ...f, retentionDays: ev.target.value })} required />}</Field>
            <Field label={t('resExpires')}>{(id) => <input id={id} type="date" value={f.expiresOn} onChange={(ev) => setF({ ...f, expiresOn: ev.target.value })} required />}</Field>
            <fieldset><legend>{t('resVariables')}</legend>
              <p className="muted">{t('resVariablesHint')}</p>
              {VARIABLES.map((v) => <div key={v}><label><input type="checkbox" checked={f.variables.includes(v)} onChange={() => toggle(v)} /> {t(`gri.${v}` as Key)}</label></div>)}
            </fieldset>
          </Form>{create.status}
        </Entry>)}
      {can('analytics.research.propose') && (
        <Entry title={t('resEvalCreate')}>
          <p className="muted">{t('resEvalCreateHelp')}</p>
          <Form busy={createEval.busy} submitLabel={t('resEvalDo')} onSubmit={submitEval}>
            <Field label={t('resEvalKey')} hint={t('resEvalKeyHint')}>{(id) => <input id={id} value={e.evaluationKey} pattern="[a-z][a-z0-9_\-]{1,59}" onChange={(ev) => setE({ ...e, evaluationKey: ev.target.value })} required />}</Field>
            <Field label={t('resEvalVersion')}>{(id) => <input id={id} type="number" min={1} value={e.version} onChange={(ev) => setE({ ...e, version: ev.target.value })} required />}</Field>
            <Field label={t('resEvalQuestion')}>{(id) => <textarea id={id} value={e.question} maxLength={1000} onChange={(ev) => setE({ ...e, question: ev.target.value })} required />}</Field>
            <Field label={t('resEvalStart')}>{(id) => <input id={id} type="month" value={e.comparisonStart} onChange={(ev) => setE({ ...e, comparisonStart: ev.target.value })} required />}</Field>
            <Field label={t('resEvalEnd')}>{(id) => <input id={id} type="month" value={e.comparisonEnd} onChange={(ev) => setE({ ...e, comparisonEnd: ev.target.value })} required />}</Field>
            <Field label={t('resEvalIndicators')} hint={t('resEvalIndicatorsHint')}>{(id) => <textarea id={id} value={e.indicatorIds} onChange={(ev) => setE({ ...e, indicatorIds: ev.target.value })} required />}</Field>
            <Field label={t('resEvalFindings')}>{(id) => <textarea id={id} rows={5} value={e.findings} maxLength={4000} onChange={(ev) => setE({ ...e, findings: ev.target.value })} required />}</Field>
          </Form>{createEval.status}
        </Entry>)}
      <Notice kind="info" role="note">{t('resAggregateOnly')}</Notice>
    </Page>
  );
}

export function ResearchRecordPage({ id }: { id?: string }) {
  const threshold = useThreshold();
  const { t, lang, can } = useSession();
  const base = `${R}/${encodeURIComponent(id ?? '')}`;
  const req = useLoad(() => api<Req>('GET', base), [id]);
  const step = useAction();
  const outAct = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Req | null>(null);
  const [out, setOut] = useState<Out | null>(null);
  const [ref, setRef] = useState('');
  const [o, setO] = useState({ period: '', variables: [] as string[] });
  const v = cur ?? req.data;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Req>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  const reload = async () => { const r = await api<Req>('GET', base); setCur(r); };
  const show = async (outputId: string) => { const r = await outAct.run(() => api<Out>('GET', `${R}/outputs/${outputId}`)); if (r) setOut(r); };
  const act = async (path: string, body: unknown) => { if (!out) return; const r = await outAct.run(() => api<Out>('POST', `${R}/outputs/${out.outputId}/${path}`, body)); if (r) { setOut(r); key.done(); reload(); } };
  const prepare = async () => {
    const body = { level: 'AGGREGATE', period: o.period, variables: o.variables };
    const outputId = key.forContent({ id, ...body });
    const r = await outAct.run(() => api<Out>('POST', `${base}/outputs`, { outputId, ...body }));
    if (r) { key.done(); setOut(r); reload(); }
  };
  const toggle = (x: string) => setO({ ...o, variables: o.variables.includes(x) ? (o.variables ?? []).filter((y) => y !== x) : [...o.variables, x] });
  return (
    <Page areaKey="analyticsResearch" kind="record" title={t('recordTitle', { area: t('nav.analyticsResearch') })} recordLabel={v ? v.title : undefined}>
      <Async load={req}>{() => null}</Async>
      {v && (<>
        <Section title={v.title}>
          <Facts items={[{ label: t('status'), value: <ReqState s={v.state} /> }, { label: t('resExpires'), value: dayText(v.expiresOn, lang) }, { label: t('resRecipient'), value: recipientText(v.recipientRef, lang) }, { label: t('resRetention'), value: v.retentionDays }, { label: t('resProposedBy'), value: `${v.proposedBy} · ${when(v.proposedAt, lang)}` }, v.decidedBy && { label: t('resDecidedBy'), value: v.decidedBy },
            { label: t('resProtocol'), value: v.protocolRef }, { label: t('resEthics'), value: v.ethicsRef }, { label: t('resDua'), value: v.dataUseAgreementRef }, { label: t('resQuestion'), value: v.researchQuestion, wide: true }, { label: t('resVariables'), value: (v.variables ?? []).map((x) => t(`gri.${x}` as Key)).join('; '), wide: true }]} />
          {['PROPOSED', 'APPROVED'].includes(v.state) && can('analytics.research.decide') && (<div className="next-step">
            <Field label={t('resReference')}>{(fid) => <input id={fid} value={ref} onChange={(ev) => setRef(ev.target.value)} pattern={REF} />}</Field>
            <div className="row-actions" aria-live="polite">
              {v.state === 'PROPOSED' && (<>
                <button className="btn small" disabled={!ref || step.busy} onClick={() => run('decision', { decision: 'APPROVE', approvalRef: ref })}>{t('approve')}</button>
                <button className="btn small" disabled={!ref || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: ref })}>{t('reject')}</button></>)}
              {v.state === 'APPROVED' && <ConfirmButton label={t('resRevoke')} disabled={!ref || step.busy} onConfirm={() => run('revocation', { approvalRef: ref })} />}
            </div></div>)}
          {step.status}
          <p className="muted">{t('resAggregateOnly')}</p>
          <details><summary>{t('vizTechnical')}</summary><p>{t('resHash')}: <code>{v.contentHash}</code></p></details>
        </Section>
        <Section title={t('resOutputs')}>
          {(v.outputs ?? []).length === 0 ? <p className="muted">{t('resOutputsNone')}</p> : (
            <Table caption={t('resOutputs')} head={[t('resPeriod'), t('status'), t('actions')]}
              rows={(v.outputs ?? []).map((x) => [monthText(x.period, lang), <OutState key="s" s={x.state} />, <button key={x.outputId} className="btn small" onClick={() => show(x.outputId)}>{t('resShow')}</button>])} />)}
          {v.state === 'APPROVED' && can('analytics.research.propose') && (
            <Form busy={outAct.busy} submitLabel={t('resOutputDo')} onSubmit={prepare}>
              <p className="muted">{t('resOutputHelp')}</p>
              <Field label={t('resPeriod')}>{(fid) => <input id={fid} type="month" value={o.period} onChange={(ev) => setO({ ...o, period: ev.target.value })} required />}</Field>
              <fieldset><legend>{t('resVariables')}</legend>
                {(v.variables ?? []).map((x) => <div key={x}><label><input type="checkbox" checked={o.variables.includes(x)} onChange={() => toggle(x)} /> {t(`gri.${x}` as Key)}</label></div>)}
              </fieldset>
            </Form>)}
          {outAct.status}
        </Section>
        {out && (
          <Section title={`${t('resOutput')} · ${monthText(out.period, lang)}`}>
            <Facts items={[{ label: t('status'), value: <OutState s={out.state} /> }, { label: t('resAttempts'), value: out.attempts }, { label: t('resHash'), value: <code>{out.definitionHash}</code>, wide: true }]} />
            {out.state === 'SENT' && <Notice kind="info" role="status">{t('resSentNote')}</Notice>}
            {(out.figures ?? []).some((x) => x.status === 'SUPPRESSED') && <Notice kind="info" role="note">{t('resSuppressedNote', { n: threshold ?? '…' })}</Notice>}
            {(out.figures ?? []).some((x) => x.status === 'NOT_CONFIGURED') && <Notice kind="info" role="note">{t('resMissingNote')}</Notice>}
            <Table caption={t('resFigures')} head={[t('dashFigure'), t('dashValue')]} rows={(out.figures ?? []).map((x) => [t(`gri.${x.variable}` as Key), x.status === 'OK' ? String(x.value) : t(`dashs.${x.status}` as Key)])} />
            <p className="muted">{t('resFeedsAt', { when: (out.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}` as Key)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ') })}</p>
            {((out.state === 'DRAFT' && can('analytics.research.decide')) || (['APPROVED', 'SEND_FAILED', 'SENT'].includes(out.state) && can('analytics.research.release'))) && <div className="next-step">
            <Field label={t('resReference')}>{(fid) => <input id={fid} value={ref} onChange={(ev) => setRef(ev.target.value)} pattern={REF} />}</Field>
            <div className="row-actions" aria-live="polite">
              {out.state === 'DRAFT' && can('analytics.research.decide') && (<>
                <button className="btn small" disabled={!ref || outAct.busy} onClick={() => act('decision', { decision: 'APPROVE', approvalRef: ref })}>{t('resApproveOutput')}</button>
                <button className="btn small" disabled={!ref || outAct.busy} onClick={() => act('decision', { decision: 'REJECT', approvalRef: ref })}>{t('reject')}</button></>)}
              {['APPROVED', 'SEND_FAILED'].includes(out.state) && can('analytics.research.release') && <button className="btn small" disabled={outAct.busy} onClick={() => act('dispatch', { attemptId: key.forContent({ id: out.outputId, n: out.attempts }) })}>{t('resSend')}</button>}
              {out.state === 'SENT' && can('analytics.research.release') && <button className="btn small" disabled={!ref || outAct.busy} onClick={() => act('reconciliation', { receiptRef: ref })}>{t('resReconcile')}</button>}
            </div>
            </div>}
          </Section>)}
      </>)}
    </Page>
  );
}

export function ResearchReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${R}/report`));
  const rows = (m: Record<string, number>, prefix: string) => Object.entries(m ?? {}).map(([k, n]) => [t(`${prefix}.${k}` as Key), String(n)]);
  return (
    <Page areaKey="analyticsResearch" kind="reports" title={t('reportsTitle', { area: t('nav.analyticsResearch') })}>
      <Async load={r}>{(x) => (<>
        <StudyCharts x={x} />
        <Section title={t('resSummary')}>
          <Table caption={t('resSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[...rows(x.requestsByState, 'resstate'), ...rows(x.outputsByState, 'resout'), ...rows(x.evaluationsByState, 'reseval'), [t('resFiguresSuppressed'), String(x.figuresSuppressed)], [t('resFiguresMissing'), String(x.figuresNotConfigured)]]} />
          <p className="muted">{t('resSuppressedNote', { n: x.smallCountThreshold })}</p>
        </Section>
        <Section title={t('resStudies')}>
          {(x.approvedStudies ?? []).length === 0 ? <p className="muted">{t('resNone')}</p> : (
            <Table caption={t('resStudies')} head={[t('resTitle'), t('resRecipient'), t('resExpires'), t('status'), t('resReleased'), t('resPending'), t('actions')]}
              rows={(x.approvedStudies ?? []).map((s) => [s.title, recipientText(s.recipientRef, lang), dayText(s.expiresOn, lang), <ReqState key="s" s={s.state} />, String(s.outputsReleased), String(s.outputsPending), <Link key={s.requestId} className="btn small" to={paths.record('analyticsResearch', s.requestId)}>{t('openRecord')}</Link>])} />)}
        </Section>
        <Section title={t('resExpiringSoon')}>
          {(x.expiringWithin30Days ?? []).length === 0 ? <p className="muted">{t('resNoneListed')}</p> : (
            <Table caption={t('resExpiringSoon')} head={[t('resTitle'), t('resExpires'), t('actions')]}
              rows={(x.expiringWithin30Days ?? []).map((s) => [s.title, dayText(s.expiresOn, lang), <Link key={s.requestId} className="btn small" to={paths.record('analyticsResearch', s.requestId)}>{t('openRecord')}</Link>])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${R}/report/export`} filename="research-report.csv" />}
    </Page>
  );
}
