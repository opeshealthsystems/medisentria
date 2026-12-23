import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, EmptyState, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Pager } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { codeText, who } from '../names';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { loc } from '../format';
import { ReportExport } from '../components/ReportExport';

interface LevelRequest { requestId: string; level: string; reasonCode: string; requestedBy: string; requestedAt: string; state: string; authorityRef: string | null; decidedBy: string | null }
interface Action { actionId: string; title: string; actionOwner: string; dueAt: string; state: string; overdue: boolean; outcomeRef: string | null; reasonCode: string | null }
interface Resource { resourceId: string; kind: string; quantity: number; requestedBy: string; state: string; fulfilmentRef: string | null }
interface Comm { commId: string; audience: string; textRef: string; author: string; state: string }
interface Emergency {
  emergencyId: string; emergencyRef: string; title: string; incidentId: string | null; status: string; coordinator: string; level: string | null;
  levelRequests: LevelRequest[]; actions: Action[]; resources: Resource[]; communications: Comm[]; reviewRef: string | null; createdAt: string;
}
interface Rep {
  emergencies: number; open: number; closed: number; undeclared: number; level1: number; level2: number; level3: number; escalationsPending: number; resourceRequests: number; resourcesUnfulfilled: number;
  actions: number; actionsOverdue: number; communicationsIssued: number; communicationsPendingApproval: number;
}

const E = '/emergencies/coordination';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'LEVEL_3' ? 'danger' : s === 'LEVEL_2' ? 'warning' : s === 'DECLARED' || s === 'APPROVED' || s === 'FULFILLED' || s === 'ISSUED' || s === 'DONE' || s === 'CLOSED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info') as 'danger' | 'warning' | 'success' | 'info';
function Level({ level }: { level: string | null }) { const { t } = useSession(); return <StatusBadge text={t(`ecl.${level ?? 'NONE'}` as Key)} tone={level ? tone(level) : 'info'} />; }
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`ecs.${s}` as Key)} tone={tone(s)} />; }

function OpenForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const open = useAction();
  const [f, setF] = useState({ emergencyRef: '', title: '', incidentId: '' });
  const go = async () => {
    const emergencyId = key.forContent(f);
    const v = await open.run(() => api<Emergency>('POST', `${E}/emergencies`, { emergencyId, emergencyRef: f.emergencyRef, title: f.title, incidentId: f.incidentId || null }));
    if (v) { key.done(); onDone(v.emergencyId); }
  };
  return (
    <Form busy={open.busy} submitLabel={t('ecOpenDo')} onSubmit={go}>
      <Field label={t('ecRef')}>{(id) => <input id={id} value={f.emergencyRef} onChange={(e) => setF({ ...f, emergencyRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('ecTitle')}>{(id) => <input id={id} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required maxLength={200} />}</Field>
      <Field label={t('ecIncident')}>{(id) => <input id={id} value={f.incidentId} onChange={(e) => setF({ ...f, incidentId: e.target.value })} pattern="[0-9a-fA-F\-]{36}" />}</Field>
    </Form>
  );
}

export function EmergenciesWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const list = usePagedList<Emergency>(`${E}/emergencies`, 15);
  const step = (x: Emergency) => (x.status === 'CLOSED' ? null : (x.levelRequests ?? []).some((q) => q.state === 'PENDING') ? 'LEVEL' : x.level === null ? 'ASK_LEVEL' : (x.actions ?? []).some((a) => a.overdue) ? 'ACTIONS' : 'RESPOND');
  const work = (x: Emergency) => { const all = (x.actions ?? []).length, done = (x.actions ?? []).filter((a) => a.state !== 'PENDING').length, late = (x.actions ?? []).filter((a) => a.overdue && a.state === 'PENDING').length;
    return all === 0 ? '—' : <span>{t('sv.tasksCell', { done, all })} {late > 0 && <StatusBadge text={t('sv.lateCell', { n: late })} tone="danger" />}</span>; };
  return (
    <Page areaKey="emergenciesCoordination" kind="workspace" title={t('nav.emergenciesCoordination')} description={t('desc.emergenciesCoordination')}>
      <ReportTop<Rep> areaKey="emergenciesCoordination" charts={(r) => emergencyCharts(r, t)} />
      <Section title={t('ecList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyEc')}>{t('sv.emptyEcText')}</EmptyState> : (
          <Table paged caption={t('ecList')} head={[t('ecRef'), t('ecTitle'), t('ecLevel'), t('ecStatus'), t('sv.tasks'), t('ecOpenedAt'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [x.emergencyRef, x.title, <Level key="l" level={x.level} />, <State key="s" s={x.status} />, work(x), <When key="w22" at={x.createdAt} />, <Step key="n" of={step(x)} />, <Link key={x.emergencyId} className="btn small" to={paths.record('emergenciesCoordination', x.emergencyId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('emergencies.coordination.open') && <Entry title={t('ecOpenTitle')}><OpenForm onDone={(id) => nav(paths.record('emergenciesCoordination', id))} /></Entry>}
      <Foot>{t('ecNote')}</Foot>
    </Page>
  );
}

const emergencyCharts = (r: Rep, t: ReturnType<typeof useSession>['t']): Chart[] => [
  { title: t('sv.levels'), bars: [{ label: t('ecl.LEVEL_3'), value: r.level3, tone: 'act' }, { label: t('ecl.LEVEL_2'), value: r.level2, tone: 'wait' }, { label: t('ecl.LEVEL_1'), value: r.level1 }, { label: t('ecl.NONE'), value: r.undeclared }] },
  { title: t('sv.ecWork'), bars: [{ label: t('sv.ecActionsLate'), value: r.actionsOverdue, tone: 'act' }, { label: t('sv.ecResources'), value: r.resourcesUnfulfilled, tone: 'wait' }, { label: t('sv.ecTexts'), value: r.communicationsPendingApproval, tone: 'wait' }] },
];

export function EmergenciesRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const eid = encodeURIComponent(id ?? '');
  const em = useLoad(() => api<Emergency>('GET', `${E}/emergencies/${eid}`), [id]);
  const step = useAction();
  const keys = { level: useRequestKey(), action: useRequestKey(), resource: useRequestKey(), comm: useRequestKey() };
  const [cur, setCur] = useState<Emergency | null>(null);
  const [lv, setLv] = useState({ level: 'LEVEL_1', reasonCode: '' });
  const [authorityRef, setAuthorityRef] = useState('');
  const [act, setAct] = useState({ title: '', actionOwner: '', dueAt: '' });
  const [outcome, setOutcome] = useState(''); const [waiver, setWaiver] = useState('');
  const [res, setRes] = useState({ kind: '', quantity: '1' }); const [delivery, setDelivery] = useState('');
  const [comm, setComm] = useState({ audience: '', textRef: '' });
  const [review, setReview] = useState('');
  const v = cur ?? em.data;
  const send = async (path: string, body?: unknown, after?: () => void) => { const r = await step.run(() => api<Emergency>('POST', `${E}/emergencies/${eid}/${path}`, body ?? {})); if (r) { setCur(r); after?.(); } };
  const live = v && v.status !== 'CLOSED';
  const manage = can('emergencies.coordination.manage');
  const decide = can('emergencies.coordination.decide');
  const pending = (v?.levelRequests ?? []).find((q) => q.state === 'PENDING');
  return (
    <Page areaKey="emergenciesCoordination" kind="record" title={t('recordTitle', { area: t('nav.emergenciesCoordination') })} recordLabel={v ? `${v.emergencyRef} · ${v.title}` : undefined}>
      <Async load={em}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.emergencyRef} · ${v.title}`}>
          <dl className="facts sb-facts">
            <div><dt>{t('ecStatus')}</dt><dd><State s={v.status} /></dd></div><div><dt>{t('ecLevel')}</dt><dd><Level level={v.level} /></dd></div><div><dt>{t('ecCoordinator')}</dt><dd>{who(v.coordinator)}</dd></div>
            <div><dt>{t('ecOpenedAt')}</dt><dd>{when(v.createdAt, lang)}</dd></div><div><dt>{t('ecReviewIs')}</dt><dd>{v.reviewRef ?? '—'}</dd></div>
          </dl>
          {step.status}
        </Section>

        <Section title={t('ecLevels')}>
          {v.level === null && <p className="muted">{t('ecUndeclared')}</p>}
          {(v.levelRequests ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ecLevels')} head={[t('ecLevel'), t('ecReason'), t('ecRequestedBy'), t('ecStatus'), t('ecAuthorityRef')]}
              rows={(v.levelRequests ?? []).map((q) => [<Level key="l" level={q.level} />, codeText(q.reasonCode, lang), who(q.requestedBy), <State key="s" s={q.state} />, q.authorityRef ?? '—'])} />)}
          {decide && live && pending && (<>
            <Field label={t('ecAuthorityRef')}>{(fid) => <input id={fid} value={authorityRef} onChange={(e) => setAuthorityRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions">
              <button className="btn small" disabled={!authorityRef || step.busy} onClick={() => send('level-decision', { requestId: pending.requestId, decision: 'DECLARE', authorityRef })}>{t('ecDeclare')}</button>
              <button className="btn small" disabled={!authorityRef || step.busy} onClick={() => send('level-decision', { requestId: pending.requestId, decision: 'REJECT', authorityRef })}>{t('ecRejectLevel')}</button>
            </div>
          </>)}
          {manage && live && !pending && <Entry title={t('sv.askLevel')}><Form busy={step.busy} submitLabel={t('ecRequestLevel')} onSubmit={() => send('level-requests', { requestId: keys.level.forContent(lv), ...lv }, () => { keys.level.done(); setLv({ level: 'LEVEL_1', reasonCode: '' }); })}>
              <Field label={t('ecRequestedLevel')}>{(fid) => <select id={fid} value={lv.level} onChange={(e) => setLv({ ...lv, level: e.target.value })}>{['LEVEL_1', 'LEVEL_2', 'LEVEL_3'].map((l) => <option key={l} value={l}>{t(`ecl.${l}` as Key)}</option>)}</select>}</Field>
              <Field label={t('ecReason')}>{(fid) => <input id={fid} value={lv.reasonCode} onChange={(e) => setLv({ ...lv, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form></Entry>}
        </Section>

        <Section title={t('ecActions')}>
          <Table caption={t('ecActions')} head={[t('ecAction'), t('ecOwner'), t('ecDue'), t('ecStatus'), t('actions')]}
            rows={(v.actions ?? []).map((k) => [k.title, who(k.actionOwner), <When key="w23" at={k.dueAt} />, k.state === 'PENDING' ? <StatusBadge key="s" text={k.overdue ? t('ecOverdue') : t('ecs.PENDING')} tone={k.overdue ? 'danger' : 'info'} /> : <State key="s" s={k.state} />,
              k.state === 'PENDING' && live ? (<span key="a" className="row-actions">
                {can('emergencies.coordination.task') && <button className="btn small" disabled={!outcome || step.busy} onClick={() => send(`actions/${k.actionId}/complete`, { outcomeRef: outcome })}>{t('ecComplete')}</button>}
                {manage && <button className="btn small" disabled={!waiver || step.busy} onClick={() => send(`actions/${k.actionId}/waive`, { reasonCode: waiver })}>{t('ecWaive')}</button>}
              </span>) : k.outcomeRef ?? k.reasonCode ?? ''])} />
          {live && (v.actions ?? []).some((k) => k.state === 'PENDING') && can('emergencies.coordination.task') && <Field label={t('ecOutcomeRef')}>{(fid) => <input id={fid} value={outcome} onChange={(e) => setOutcome(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
          {live && (v.actions ?? []).some((k) => k.state === 'PENDING') && manage && <Field label={t('ecWaiverReason')}>{(fid) => <input id={fid} value={waiver} onChange={(e) => setWaiver(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
          {manage && live && <Entry title={t('sv.newAction')}><Form busy={step.busy} submitLabel={t('ecAssign')} onSubmit={() => send('actions', { actionId: keys.action.forContent(act), ...act, dueAt: new Date(act.dueAt).toISOString() }, () => { keys.action.done(); setAct({ title: '', actionOwner: '', dueAt: '' }); })}>
              <Field label={t('ecAction')}>{(fid) => <input id={fid} value={act.title} onChange={(e) => setAct({ ...act, title: e.target.value })} required maxLength={200} />}</Field>
              <Field label={t('ecOwner')}>{(fid) => <input id={fid} value={act.actionOwner} onChange={(e) => setAct({ ...act, actionOwner: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
              <Field label={t('ecDue')}>{(fid) => <input id={fid} type="datetime-local" value={act.dueAt} onChange={(e) => setAct({ ...act, dueAt: e.target.value })} required />}</Field>
            </Form></Entry>}
        </Section>

        <Section title={t('ecResources')}>
          {(v.resources ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ecResources')} head={[t('ecKind'), t('ecQuantity'), t('ecRequestedBy'), t('ecStatus'), t('actions')]}
              rows={(v.resources ?? []).map((r) => [codeText(r.kind, lang), r.quantity.toLocaleString(loc(lang)), who(r.requestedBy), <State key="s" s={r.state} />,
                live && r.state === 'REQUESTED' && decide ? (<span key="a" className="row-actions">
                  <button className="btn small" disabled={step.busy} onClick={() => send(`resources/${r.resourceId}/decision`, { decision: 'APPROVE' })}>{t('ecApprove')}</button>
                  <button className="btn small" disabled={step.busy} onClick={() => send(`resources/${r.resourceId}/decision`, { decision: 'REJECT' })}>{t('ecReject')}</button>
                </span>) : live && r.state === 'APPROVED' && manage ? <button key="f" className="btn small" disabled={!delivery || step.busy} onClick={() => send(`resources/${r.resourceId}/fulfil`, { fulfilmentRef: delivery })}>{t('ecFulfil')}</button> : r.fulfilmentRef ?? ''])} />)}
          {live && manage && (v.resources ?? []).some((r) => r.state === 'APPROVED') && <Field label={t('ecDeliveryRef')}>{(fid) => <input id={fid} value={delivery} onChange={(e) => setDelivery(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
          {manage && live && <Entry title={t('sv.askResource')}><Form busy={step.busy} submitLabel={t('ecRequestResource')} onSubmit={() => send('resources', { resourceId: keys.resource.forContent(res), kind: res.kind, quantity: Number(res.quantity) }, () => { keys.resource.done(); setRes({ kind: '', quantity: '1' }); })}>
              <Field label={t('ecKind')}>{(fid) => <input id={fid} value={res.kind} onChange={(e) => setRes({ ...res, kind: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('ecQuantity')}>{(fid) => <input id={fid} type="number" min={1} max={1000000} value={res.quantity} onChange={(e) => setRes({ ...res, quantity: e.target.value })} required />}</Field>
            </Form></Entry>}
        </Section>

        <Section title={t('ecComms')}>
          {(v.communications ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ecComms')} head={[t('ecAudience'), t('ecTextRef'), t('ecAuthor'), t('ecStatus'), t('actions')]}
              rows={(v.communications ?? []).map((c) => [codeText(c.audience, lang), <Clip key="t">{c.textRef}</Clip>, who(c.author), <State key="s" s={c.state} />,
                live && c.state === 'DRAFT' && can('emergencies.coordination.approve') ? (<span key="a" className="row-actions">
                  <button className="btn small" disabled={step.busy} onClick={() => send(`communications/${c.commId}/decision`, { decision: 'APPROVE' })}>{t('ecApproveText')}</button>
                  <button className="btn small" disabled={step.busy} onClick={() => send(`communications/${c.commId}/decision`, { decision: 'REJECT' })}>{t('ecRejectText')}</button>
                </span>) : live && c.state === 'APPROVED' && manage ? <button key="i" className="btn small" disabled={step.busy} onClick={() => send(`communications/${c.commId}/issue`)}>{t('ecIssue')}</button> : ''])} />)}
          {manage && live && <Entry title={t('sv.newText')}><Form busy={step.busy} submitLabel={t('ecDraft')} onSubmit={() => send('communications', { commId: keys.comm.forContent(comm), ...comm }, () => { keys.comm.done(); setComm({ audience: '', textRef: '' }); })}>
              <Field label={t('ecAudience')}>{(fid) => <input id={fid} value={comm.audience} onChange={(e) => setComm({ ...comm, audience: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('ecTextRef')}>{(fid) => <input id={fid} value={comm.textRef} onChange={(e) => setComm({ ...comm, textRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form></Entry>}
          <p className="muted">{t('ecCommNote')}</p>
        </Section>

        {decide && live && (
          <Section title={t('ecClose')}>
            <Field label={t('ecReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('ecCloseDo')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
          </Section>)}
      </>)}
    </Page>
  );
}

export function EmergenciesReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${E}/report`));
  return (
    <Page areaKey="emergenciesCoordination" kind="reports" title={t('reportsTitle', { area: t('nav.emergenciesCoordination') })}>
      <Async load={r}>{(x) => (<>
        <Side>{emergencyCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('ecSummary')}>
          <Table caption={t('ecSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('ecRepOpen'), String(x.open)], [t('ecRepL1'), String(x.level1)], [t('ecRepL2'), String(x.level2)], [t('ecRepL3'), String(x.level3)], [t('ecRepUndeclared'), String(x.undeclared)],
            [t('ecRepEscalations'), String(x.escalationsPending)], [t('ecRepClosed'), String(x.closed)], [t('ecRepResUnfulfilled'), `${x.resourcesUnfulfilled} / ${x.resourceRequests}`], [t('ecRepOverdue'), `${x.actionsOverdue} / ${x.actions}`],
            [t('ecRepIssued'), String(x.communicationsIssued)], [t('ecRepPending'), String(x.communicationsPendingApproval)]]} />
        </Section></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${E}/report/export`} filename="emergencies-report.csv" /></Entry>
    </Page>
  );
}
