import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, EmptyState, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, When } from '../components/SurvBoard';
import { dayOf, who } from '../names';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { conditionText } from '../format';

interface Ref { ref: string; at: string }
interface Task { taskId: string; title: string; actionOwner: string; dueAt: string; done: boolean; overdue: boolean; outcomeRef: string | null; doneAt: string | null }
interface Incident {
  incidentId: string; incidentRef: string; signalRef: string; conditionCode: string; status: string; commander: string; pendingTransferId: string | null; pendingTransferTo: string | null;
  protocolRef: string | null; protocolVersion: number | null; reviewRef: string | null; caseRefs: Ref[]; sampleRefs: Ref[]; tasks: Task[]; createdAt: string;
}
interface Evaluation { evaluationId: string; conditionCode: string; asOf: string; outcome: string; review: string | null }
interface Rep { incidents: number; openIncidents: number; investigating: number; confirmed: number; ruledOut: number; closed: number; noActionYet: number; tasks: number; tasksDone: number; tasksOverdue: number; meanHoursToFirstAction: number }

const O = '/surveillance/outbreaks';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'CONFIRMED' ? 'danger' : s === 'INVESTIGATING' ? 'warning' : s === 'CLOSED' || s === 'RULED_OUT' ? 'success' : 'info') as 'danger' | 'warning' | 'success' | 'info';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`obs.${s}` as Key)} tone={sTone(s)} />; }

function OpenForm({ taken, onDone }: { taken: Set<string>; onDone: (id: string) => void }) {
  const { t, lang } = useSession();
  const key = useRequestKey();
  const evs = usePagedList<Evaluation>('/surveillance/alerts/evaluations');
  const open = useAction();
  const [f, setF] = useState({ signalRef: '', incidentRef: '', commander: '' });
  const go = async () => { const incidentId = key.forContent(f); const v = await open.run(() => api<Incident>('POST', `${O}/incidents`, { incidentId, ...f })); if (v) { key.done(); onDone(v.incidentId); } };
  return (
    <>
    <Async load={evs}>{(rows) => {
      const ready = rows.filter((e) => e.outcome === 'THRESHOLD_EXCEEDED' && e.review === 'INVESTIGATE' && !taken.has(e.evaluationId));
      return ready.length === 0 ? <p className="muted">{t('obNoSignals')}</p> : (
        <Form busy={open.busy} submitLabel={t('obOpenDo')} onSubmit={go}>
          <Field label={t('obSignal')}>{(id) => <select id={id} value={f.signalRef} onChange={(e) => setF({ ...f, signalRef: e.target.value })} required><option value="">—</option>{ready.map((e) => <option key={e.evaluationId} value={e.evaluationId}>{conditionText(e.conditionCode, lang)} · {dayOf(e.asOf, lang)}</option>)}</select>}</Field>
          <Field label={t('obRef')}>{(id) => <input id={id} value={f.incidentRef} onChange={(e) => setF({ ...f, incidentRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
          <Field label={t('obCommander')}>{(id) => <input id={id} value={f.commander} onChange={(e) => setF({ ...f, commander: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
        </Form>);
    }}</Async>
        <Pager list={evs} count={evs.data?.length ?? 0} />
    </>
  );
}

export function OutbreaksWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const list = usePagedList<Incident>(`${O}/incidents`, 15);
  const step = (x: Incident) => ({ OPEN: 'INVESTIGATE', INVESTIGATING: 'DECIDE', CONFIRMED: 'CLOSE', RULED_OUT: 'CLOSE' } as Record<string, string>)[x.status];
  const work = (x: Incident) => { const all = (x.tasks ?? []).length, done = (x.tasks ?? []).filter((k) => k.done).length, late = (x.tasks ?? []).filter((k) => k.overdue && !k.done).length;
    return all === 0 ? '—' : <span>{t('sv.tasksCell', { done, all })} {late > 0 && <StatusBadge text={t('sv.lateCell', { n: late })} tone="danger" />}</span>; };
  return (
    <Page areaKey="surveillanceOutbreaks" kind="workspace" title={t('nav.surveillanceOutbreaks')} description={t('desc.surveillanceOutbreaks')}>
      <ReportTop<Rep> areaKey="surveillanceOutbreaks" charts={(r) => outbreakCharts(r, t)} />
      <Section title={t('obIncidents')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyOutbreaks')}>{t('sv.emptyOutbreaksText')}</EmptyState> : (
          <Table paged caption={t('obIncidents')} head={[t('obRef'), t('obCondition'), t('obStatus'), t('sv.tasks'), t('obCommanderIs'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [x.incidentRef, conditionText(x.conditionCode, lang), <Stage key="s" s={x.status} />, work(x), <Clip key="c">{who(x.commander)}</Clip>, <Step key="n" of={step(x)} />, <Link key={x.incidentId} className="btn small" to={paths.record('surveillanceOutbreaks', x.incidentId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('surveillance.outbreaks.open') && can('surveillance.alerts.read') && list.data && (
        <Entry title={t('obOpenTitle')}><OpenForm taken={new Set(list.data.map((r) => r.signalRef))} onDone={(id) => nav(paths.record('surveillanceOutbreaks', id))} /></Entry>)}
      <ProtocolSection />
      <Foot>{t('obNote')}</Foot>
    </Page>
  );
}

const outbreakCharts = (r: Rep, t: ReturnType<typeof useSession>['t']) => [
  { title: t('sv.incidentStates'), bars: [{ label: t('obs.INVESTIGATING'), value: r.investigating, tone: 'wait' as const }, { label: t('obs.CONFIRMED'), value: r.confirmed, tone: 'act' as const }, { label: t('obs.RULED_OUT'), value: r.ruledOut }, { label: t('obs.CLOSED'), value: r.closed, tone: 'ok' as const }] },
  { title: t('sv.taskStates'), bars: [{ label: t('sv.tasksDone'), value: r.tasksDone, tone: 'ok' as const }, { label: t('sv.tasksOpen'), value: Math.max(0, r.tasks - r.tasksDone - r.tasksOverdue) }, { label: t('sv.tasksLate'), value: r.tasksOverdue, tone: 'act' as const }] },
];

interface Protocol { protocolId: string; protocolRef: string; version: number; conditionCode: string; title: string; steps: string; proposedBy: string; state: string; inForce: boolean }
function ProtocolSection() {
  const { t, lang, can } = useSession();
  const list = usePagedList<Protocol>(`${O}/protocols`);
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ protocolRef: '', conditionCode: '', title: '', steps: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const protocolId = key.forContent(f);
    const v = await propose.run(() => api<Protocol>('POST', `${O}/protocols`, { ...f, protocolId }));
    if (v) { key.done(); list.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Protocol>('POST', `${O}/protocols/${id}/decision`, { decision, approvalRef: approval })); if (r) list.reload(); };
  return (
    <>
    <Section title={t('obProtoTitle')}>
      {can('surveillance.outbreaks.protocols.decide') && (list.data ?? []).some((p) => p.state === 'PROPOSED') && <Field label={t('obProtoApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(rows) => (
        <Table paged caption={t('obProtoTitle')} head={[t('obProtoRef'), t('obCondition'), t('obProtoVersion'), t('obProtoName'), t('obProtoSteps'), t('obStatus'), ...(can('surveillance.outbreaks.protocols.decide') ? [t('actions')] : [])]}
          rows={rows.map((p) => [p.protocolRef, conditionText(p.conditionCode, lang),
            <span key="v">{`v${p.version}`}{p.inForce ? <> <strong>{t('obProtoInForce')}</strong></> : p.state === 'APPROVED' ? <span className="muted"> {t('obProtoReplaced')}</span> : null}</span>,
            p.title, p.steps, <StatusBadge key="s" text={t(`obProto${p.state}` as 'obProtoPROPOSED')} tone={p.state === 'APPROVED' ? 'success' : p.state === 'REJECTED' ? 'danger' : 'warning'} />,
            p.state === 'PROPOSED' && can('surveillance.outbreaks.protocols.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.protocolId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.protocolId, 'REJECT')}>{t('reject')}</button></span> : ''].slice(0, can('surveillance.outbreaks.protocols.decide') ? undefined : -1))} />
      )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
      <p className="muted">{t('obProtoHelp')}</p>
    </Section>
    {can('surveillance.outbreaks.protocols.propose') && (
      <Entry title={t('sv.newProtocol')}>
        <Form busy={propose.busy} submitLabel={t('obProtoPropose')} onSubmit={submit}>
          <Field label={t('obProtoRef')}>{(id) => <input id={id} value={f.protocolRef} onChange={set('protocolRef')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('obCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required pattern="[A-Za-z0-9_.\-]{1,80}" />}</Field>
          <Field label={t('obProtoName')}>{(id) => <input id={id} value={f.title} onChange={set('title')} required maxLength={200} />}</Field>
          <Field label={t('obProtoSteps')}>{(id) => <textarea id={id} value={f.steps} onChange={set('steps')} required maxLength={4000} rows={4} />}</Field>
        </Form>{propose.status}
      </Entry>)}
    </>
  );
}

export function OutbreaksRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const iid = encodeURIComponent(id ?? '');
  const inc = useLoad(() => api<Incident>('GET', `${O}/incidents/${iid}`), [id]);
  const step = useAction();
  const taskKey = useRequestKey(); const transferKey = useRequestKey();
  const [cur, setCur] = useState<Incident | null>(null);
  const [caseId, setCaseId] = useState(''); const [sample, setSample] = useState('');
  const [task, setTask] = useState({ title: '', actionOwner: '', dueAt: '' });
  const [outcome, setOutcome] = useState('');
  const [tr, setTr] = useState({ toCommander: '', reasonCode: '' });
  const [protocol, setProtocol] = useState(''); const [review, setReview] = useState('');
  const v = cur ?? inc.data;
  const send = async (path: string, body?: unknown, after?: () => void) => { const r = await step.run(() => api<Incident>('POST', `${O}/incidents/${iid}/${path}`, body ?? {})); if (r) { setCur(r); after?.(); } };
  const live = v && v.status !== 'CLOSED' && v.status !== 'RULED_OUT';
  const manage = can('surveillance.outbreaks.manage');
  return (
    <Page areaKey="surveillanceOutbreaks" kind="record" title={t('recordTitle', { area: t('nav.surveillanceOutbreaks') })} recordLabel={v ? `${v.incidentRef} · ${conditionText(v.conditionCode, lang)}` : undefined}>
      <Async load={inc}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.incidentRef} · ${conditionText(v.conditionCode, lang)}`}>
          {v.status === 'CONFIRMED' && <Notice kind="warning" role="status">{t('obs.CONFIRMED')}</Notice>}
          <dl className="facts sb-facts">
            <div><dt>{t('obStatus')}</dt><dd><Stage s={v.status} /></dd></div><div><dt>{t('obCommanderIs')}</dt><dd>{who(v.commander)}</dd></div><div><dt>{t('obOpenedAt')}</dt><dd>{when(v.createdAt, lang)}</dd></div>
            <div><dt>{t('obProtocol')}</dt><dd>{v.protocolRef ?? '—'}</dd></div><div><dt>{t('obProtocolVersion')}</dt><dd>{v.protocolVersion ? `v${v.protocolVersion}` : '—'}</dd></div><div><dt>{t('obReviewIs')}</dt><dd>{v.reviewRef ?? '—'}</dd></div>
          </dl>
          {manage && v.status === 'OPEN' && <div className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => send('investigate')}>{t('obStart')}</button></div>}
          {step.status}
        </Section>
        {can('surveillance.outbreaks.decide') && v.status === 'INVESTIGATING' && (
          <Section title={t('obDecision')}>
            <Field label={t('obProtocolRef')}>{(fid) => <input id={fid} value={protocol} onChange={(e) => setProtocol(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions">
              <button className="btn small" disabled={!protocol || step.busy} onClick={() => send('decision', { decision: 'CONFIRM', protocolRef: protocol })}>{t('obConfirm')}</button>
              <button className="btn small" disabled={!protocol || step.busy} onClick={() => send('decision', { decision: 'RULE_OUT', protocolRef: protocol })}>{t('obRuleOut')}</button>
            </div>
          </Section>)}
        {can('surveillance.outbreaks.decide') && (v.status === 'CONFIRMED' || v.status === 'RULED_OUT') && (
          <Section title={t('obClose')}>
            <Field label={t('obReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('obClose')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
          </Section>)}
        <Section title={t('obTasks')}>
          <Table caption={t('obTasks')} head={[t('obTask'), t('obTaskOwner'), t('obTaskDue'), t('obStatus'), t('actions')]}
            rows={(v.tasks ?? []).map((k) => [k.title, who(k.actionOwner), <When key="w5" at={k.dueAt} />, <StatusBadge key="s" text={k.done ? t('obDone') : k.overdue ? t('obOverdue') : t('obPendingTask')} tone={k.done ? 'success' : k.overdue ? 'danger' : 'info'} />,
              !k.done && can('surveillance.outbreaks.task') ? <button key="c" className="btn small" disabled={!outcome || step.busy} onClick={() => send(`tasks/${k.taskId}/complete`, { outcomeRef: outcome })}>{t('obComplete')}</button> : k.outcomeRef ?? ''])} />
          {can('surveillance.outbreaks.task') && (v.tasks ?? []).some((k) => !k.done) && <Field label={t('obOutcomeRef')}>{(fid) => <input id={fid} value={outcome} onChange={(e) => setOutcome(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
          {manage && live && <Entry title={t('sv.newTask')}><Form busy={step.busy} submitLabel={t('obAssign')} onSubmit={() => send('tasks', { taskId: taskKey.forContent(task), ...task, dueAt: new Date(task.dueAt).toISOString() }, () => { taskKey.done(); setTask({ title: '', actionOwner: '', dueAt: '' }); })}>
              <Field label={t('obTask')}>{(fid) => <input id={fid} value={task.title} onChange={(e) => setTask({ ...task, title: e.target.value })} required maxLength={200} />}</Field>
              <Field label={t('obTaskOwner')}>{(fid) => <input id={fid} value={task.actionOwner} onChange={(e) => setTask({ ...task, actionOwner: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
              <Field label={t('obTaskDue')}>{(fid) => <input id={fid} type="datetime-local" value={task.dueAt} onChange={(e) => setTask({ ...task, dueAt: e.target.value })} required />}</Field>
            </Form></Entry>}
        </Section>
        <Side>
        <Section title={t('obCases')}>
          {(v.caseRefs ?? []).length === 0 ? <p className="muted">{t('none')}</p> : <ul>{(v.caseRefs ?? []).map((c) => <li key={c.ref}>{c.ref}</li>)}</ul>}
          {manage && live && <Entry title={t('sv.linkCase')}><Form busy={step.busy} submitLabel={t('obLinkCase')} onSubmit={() => send('cases', { episodeId: caseId }, () => setCaseId(''))}>
              <Field label={t('obCaseId')}>{(fid) => <input id={fid} value={caseId} onChange={(e) => setCaseId(e.target.value)} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
            </Form></Entry>}
        </Section>
        <Section title={t('obSamples')}>
          {(v.sampleRefs ?? []).length === 0 ? <p className="muted">{t('none')}</p> : <ul>{(v.sampleRefs ?? []).map((c) => <li key={c.ref}>{c.ref}</li>)}</ul>}
          {manage && live && <Entry title={t('sv.linkSample')}><Form busy={step.busy} submitLabel={t('obLinkSample')} onSubmit={() => send('samples', { sampleRef: sample }, () => setSample(''))}>
              <Field label={t('obSampleRef')}>{(fid) => <input id={fid} value={sample} onChange={(e) => setSample(e.target.value)} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form></Entry>}
        </Section>
        </Side>
        {live && (manage || v.pendingTransferId) && (
          <Section title={t('obTransfer')}>
            {v.pendingTransferId ? (<>
              <Notice kind="info" role="status">{t('obWaiting', { who: who(v.pendingTransferTo) })}</Notice>
              {manage && subject === v.pendingTransferTo && <div className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => send(`transfers/${v.pendingTransferId}/acknowledge`)}>{t('obAck')}</button></div>}
              {manage && subject === v.commander && <div className="row-actions"><ConfirmButton className="btn small" label={t('obCancelTransfer')} disabled={step.busy} onConfirm={() => send(`transfers/${v.pendingTransferId}/cancel`, { reasonCode: 'withdrawn_by_sender' })} /></div>}
            </>) : manage && (
              <Form busy={step.busy} submitLabel={t('obTransferDo')} onSubmit={() => send('transfers', { transferId: transferKey.forContent(tr), ...tr }, () => { transferKey.done(); setTr({ toCommander: '', reasonCode: '' }); })}>
                <Field label={t('obToCommander')}>{(fid) => <input id={fid} value={tr.toCommander} onChange={(e) => setTr({ ...tr, toCommander: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
                <Field label={t('obReason')}>{(fid) => <input id={fid} value={tr.reasonCode} onChange={(e) => setTr({ ...tr, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              </Form>)}
          </Section>)}
      </>)}
    </Page>
  );
}

export function OutbreaksReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${O}/report`));
  return (
    <Page areaKey="surveillanceOutbreaks" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceOutbreaks') })}>
      <Async load={r}>{(x) => (<>
        <Side>{outbreakCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('obSummary')}>
          <Table caption={t('obSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('obRepOpen'), String(x.openIncidents)], [t('obRepInv'), String(x.investigating)], [t('obRepConf'), String(x.confirmed)], [t('obRepOut'), String(x.ruledOut)], [t('obRepClosed'), String(x.closed)],
            [t('obRepNoAction'), String(x.noActionYet)], [t('obRepTasks'), String(x.tasks)], [t('obRepDone'), String(x.tasksDone)], [t('obRepOverdue'), String(x.tasksOverdue)], [t('obRepLatency'), `${x.meanHoursToFirstAction} h`]]} />
        </Section></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${O}/report/export`} filename="outbreaks-report.csv" /></Entry>
    </Page>
  );
}
