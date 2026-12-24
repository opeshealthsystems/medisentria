import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, barsOf } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { label, parseLines, ROLE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface StateDef { key: string; kind: string; timeoutHours: number | null }
interface TransitionDef { from: string; to: string; role: string }
interface Definition { defId: string; workflowKey: string; version: number; state: string; proposedBy: string; states: StateDef[]; transitions: TransitionDef[] }
interface Step { fromState: string | null; toState: string; actor: string; at: string }
interface Instance { instanceId: string; defId: string; workflowKey: string; version: number; subjectRef: string; current: string; terminal: boolean; enteredAt: string; next: TransitionDef[]; history: Step[] }
interface Rep { running: number; finished: number; stuck: { instanceId: string; workflowKey: string; subjectRef: string; state: string; hoursInState: number; timeoutHours: number }[]; byDefinition: Record<string, number> }

const W = '/administration/workflows';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info') as 'success' | 'danger' | 'info';

export function FlowsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const defs = usePagedList<Definition>(can('administration.workflows.definitions.read') ? `${W}/definitions` : null, 10);
  const insts = usePagedList<Instance>(`${W}/instances`, 15);
  const propose = useAction(); const decide = useAction(); const start = useAction(); const sim = useAction();
  const [df, setDf] = useState({ workflowKey: '', version: '1', states: '', transitions: '' });
  const [approval, setApproval] = useState('');
  const [sf, setSf] = useState({ defId: '', subjectRef: '' });
  const [pf, setPf] = useState({ defId: '', path: '' });
  const [result, setResult] = useState<string | null>(null);
  const doPropose = async () => {
    const states = parseLines(df.states).map(([k, kind, h]) => ({ key: k, kind, timeoutHours: h ? Number(h) : null }));
    const transitions = parseLines(df.transitions).map(([from, to, role]) => ({ from, to, role }));
    const defId = key.forContent(df);
    const v = await propose.run(() => api<Definition>('POST', `${W}/definitions`, { defId, workflowKey: df.workflowKey, version: Number(df.version), states, transitions }));
    if (v) { key.done(); defs.reload(); }
  };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<Definition>('POST', `${W}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (v) defs.reload(); };
  const doStart = async () => { const instanceId = key.forContent(sf); const v = await start.run(() => api<Instance>('POST', `${W}/instances`, { instanceId, ...sf })); if (v) { key.done(); nav(paths.record('workflows', v.instanceId)); } };
  const doSim = async () => { const r = await sim.run(() => api<{ valid: boolean; firstInvalidStep: number }>('POST', `${W}/definitions/${pf.defId}/simulation`, { path: pf.path.split(',').map((x) => x.trim()).filter(Boolean) })); if (r) setResult(r.valid ? t('wfPathOk') : t('wfPathBad', { n: String(r.firstInvalidStep + 1) })); };
  return (
    <Page areaKey="workflows" kind="workspace" title={t('nav.workflows')} description={t('desc.workflows')}>
      <ReportBoard<Rep> areaKey="workflows" charts={(r) => [
        { title: t('opsCasesByFlow'), empty: t('wfNone'), rows: barsOf(r.byDefinition, readable) },
        { title: t('wfStuck'), empty: t('opsNothingLate'), rows: [...(r.stuck ?? [])].sort((a, b) => b.hoursInState - a.hoursInState).map((x) => ({ label: `${readable(x.subjectRef)} · ${readable(x.state)}`, value: x.hoursInState, text: `${x.hoursInState} h / ${x.timeoutHours} h`, tone: 'act' as const })) }]} />
      <Section title={t('wfInstances')}>
        <Async load={insts}>{(rows) => rows.length === 0 ? <p className="muted">{t('wfNone')}</p> : (
          <Table caption={t('wfInstances')} head={[t('wfSubject'), t('wfKey'), t('wfCurrent'), t('opsSince'), t('actions')]}
            rows={rows.map((i) => [readable(i.subjectRef), `${readable(i.workflowKey)} v${i.version}`, <StatusBadge key="s" text={readable(i.current)} tone={i.terminal ? 'success' : 'info'} />, when(i.enteredAt, lang), <Link key={i.instanceId} className="btn small" to={paths.record('workflows', i.instanceId)}>{t('openRecord')}</Link>])} paged />
        )}</Async>
        <Pager list={insts} count={insts.data?.length ?? 0} />
      </Section>
      <Section title={t('wfDefinitions')}>
        {can('administration.workflows.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
        <Async load={defs}>{(rows) => rows.length === 0 ? <p className="muted">{t('wfNone')}</p> : (
          <Table caption={t('wfDefinitions')} head={[t('wfKey'), t('wfStates'), t('wfTransitions'), t('status'), t('actions')]}
            rows={rows.map((d) => [`${readable(d.workflowKey)} v${d.version}`, (d.states ?? []).map((s) => readable(s.key)).join(', '), <ul key="t" className="ops-steps">{(d.transitions ?? []).map((x) => <li key={`${x.from}${x.to}`}>{readable(x.from)} → {readable(x.to)} <span className="muted">({label(ROLE_LABELS, x.role, lang)})</span></li>)}</ul>, <StatusBadge key="s" text={t(`wfs.${d.state}` as Key)} tone={tone(d.state)} />,
              d.state === 'PROPOSED' && can('administration.workflows.decide') ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(d.defId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(d.defId, 'REJECT')}>{t('reject')}</button></span> : ''])} paged />
        )}</Async><Pager list={defs} count={defs.data?.length ?? 0} />{decide.status}
      </Section>
      <Async load={defs}>{(rows) => (<>
        <Entry title={t('wfDryRun')}>
          <Form busy={sim.busy} submitLabel={t('wfDryRunDo')} onSubmit={doSim}>
            <Field label={t('wfDefinition')}>{(id) => <select id={id} value={pf.defId} onChange={(e) => setPf({ ...pf, defId: e.target.value })} required><option value="">—</option>{rows.map((d) => <option key={d.defId} value={d.defId}>{d.workflowKey} v{d.version}</option>)}</select>}</Field>
            <Field label={t('wfPath')}>{(id) => <input id={id} value={pf.path} onChange={(e) => setPf({ ...pf, path: e.target.value })} required />}</Field>
          </Form>{result && <p role="status">{result}</p>}{sim.status}
        </Entry>
        {can('administration.workflows.start') && (
          <Entry title={t('wfStart')}>
            <Form busy={start.busy} submitLabel={t('wfStartDo')} onSubmit={doStart}>
              <Field label={t('wfApprovedDef')}>{(id) => <select id={id} value={sf.defId} onChange={(e) => setSf({ ...sf, defId: e.target.value })} required><option value="">—</option>{rows.filter((d) => d.state === 'APPROVED').map((d) => <option key={d.defId} value={d.defId}>{d.workflowKey} v{d.version}</option>)}</select>}</Field>
              <Field label={t('wfSubject')}>{(id) => <input id={id} value={sf.subjectRef} onChange={(e) => setSf({ ...sf, subjectRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>{start.status}
          </Entry>)}</>)}</Async>
      {can('administration.workflows.design') && (
        <Entry title={t('wfDesign')}>
          <p className="muted">{t('wfDesignHelp')}</p>
          <Form busy={propose.busy} submitLabel={t('wfProposeDo')} onSubmit={doPropose}>
            <Field label={t('wfKey')}>{(id) => <input id={id} value={df.workflowKey} onChange={(e) => setDf({ ...df, workflowKey: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('wfVersion')}>{(id) => <input id={id} type="number" min={1} value={df.version} onChange={(e) => setDf({ ...df, version: e.target.value })} required />}</Field>
            <Field label={t('wfStates')}>{(id) => <textarea id={id} rows={4} value={df.states} onChange={(e) => setDf({ ...df, states: e.target.value })} required />}</Field>
            <Field label={t('wfTransitions')}>{(id) => <textarea id={id} rows={4} value={df.transitions} onChange={(e) => setDf({ ...df, transitions: e.target.value })} required />}</Field>
          </Form>{propose.status}
        </Entry>)}
    </Page>
  );
}

export function FlowsRecordPage({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const inst = useLoad(() => api<Instance>('GET', `${W}/instances/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Instance | null>(null);
  const v = cur ?? inst.data;
  const go = async (to: string) => { const r = await step.run(() => api<Instance>('POST', `${W}/instances/${encodeURIComponent(id ?? '')}/transitions`, { toState: to })); if (r) setCur(r); };
  return (
    <Page areaKey="workflows" kind="record" title={t('recordTitle', { area: t('nav.workflows') })} recordLabel={v?.subjectRef}>
      <Async load={inst}>{() => null}</Async>
      {v && (<>
        <Section title={readable(v.subjectRef)}>
          <dl className="facts across">
            <div><dt>{t('wfKey')}</dt><dd>{readable(v.workflowKey)} v{v.version}</dd></div>
            <div><dt>{t('wfCurrent')}</dt><dd><StatusBadge text={readable(v.current)} tone={v.terminal ? 'success' : 'info'} /></dd></div>
          </dl>
          <p className="muted">{t('wfPinned')}</p>
          {v.terminal ? <Notice kind="info" role="status">{t('wfFinished')}</Notice> : (
            <div className="row-actions" aria-live="polite">{(v.next ?? []).map((x) => <button key={x.to} className="btn small" disabled={step.busy} onClick={() => go(x.to)}>{readable(x.to)} ({label(ROLE_LABELS, x.role, lang)})</button>)}</div>)}
          {step.status}
        </Section>
        <Section title={t('wfHistory')}>
          <Table caption={t('wfHistory')} head={[t('wfFrom'), t('wfTo'), t('wfBy'), t('ntWhen')]} rows={(v.history ?? []).map((h) => [readable(h.fromState), readable(h.toState), personText(h.actor), when(h.at, lang)])} />
        </Section>
      </>)}
    </Page>
  );
}

export function FlowsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${W}/report`));
  return (
    <Page areaKey="workflows" kind="reports" title={t('reportsTitle', { area: t('nav.workflows') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('wfSummary')}><Table caption={t('wfSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('wfRunning'), String(x.running)], [t('wfFinished'), String(x.finished)], [t('wfStuckCount'), String((x.stuck ?? []).length)]]} /></Section>
        <Section title={t('wfStuck')}>
          {(x.stuck ?? []).length === 0 ? <p className="muted">{t('wfNone')}</p> : (
            <Table caption={t('wfStuck')} head={[t('wfSubject'), t('wfKey'), t('wfCurrent'), t('wfHours'), t('actions')]}
              rows={(x.stuck ?? []).map((s) => [s.subjectRef, s.workflowKey, s.state, `${s.hoursInState} / ${s.timeoutHours}`, <Link key={s.instanceId} className="btn small" to={paths.record('workflows', s.instanceId)}>{t('openRecord')}</Link>])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${W}/report/export`} filename="workflows-report.csv" />}
    </Page>
  );
}
