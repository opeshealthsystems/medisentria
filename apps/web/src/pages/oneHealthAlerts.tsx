import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, FilterBar, Form, Notice, Pager, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { When } from '../components/SurvBoard';
import { conditionText } from '../format';
import { Entry } from '../components/AreaBoard';
import { codeText } from '../names';

interface Alert { alertId: string; kind: string; districtCode: string; districtName: string; signalId: string; signalRef: string; sector: string; signalType: string; observedAt: string; humanSignalId: string | null; humanSignalRef: string | null;
  conditionCode: string | null; humanCases: { value: number | null; status: string } | null; windowDays: number; createdAt: string; state: string; reasonCode: string | null }
interface Rule { ruleId: string; sector: string; signalType: string; codeSystem: string; codeVersion: string; conditionCode: string; windowDays: number; minCases: number; basisRef: string; proposedBy: string; state: string }

const V = '/surveillance/one-health';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const STATES = ['OPEN', 'INVESTIGATING', 'CLOSED'];
const tone = (s: string) => (s === 'OPEN' ? 'danger' : s === 'INVESTIGATING' ? 'warning' : 'success') as 'danger' | 'warning' | 'success';

/** Alerts the system raised by itself: human and animal (or plant, or environmental) signals in the same district around the same time. Shown to both sides. */
export function OneHealthAlerts() {
  const { t, lang, can } = useSession();
  const [state, setState] = useState('OPEN');
  const list = usePagedList<Alert>(`${V}/alerts?state=${state}`, 10);
  const step = useAction();
  const [open, setOpen] = useState<Alert | null>(null);
  const [f, setF] = useState({ decision: 'INVESTIGATE', reasonCode: '' });
  const pick = (a: Alert) => { setOpen(a); setF({ decision: a.state === 'OPEN' ? 'INVESTIGATE' : 'CLOSE', reasonCode: '' }); };
  const decide = async (a: Alert) => { const r = await step.run(() => api<Alert>('POST', `${V}/alerts/${encodeURIComponent(a.alertId)}/decision`, f)); if (r) { setOpen(null); list.reload(); } };
  const signal = (id: string, ref: string) => (can('surveillance.one-health.read') ? <Link to={paths.record('surveillanceOneHealth', id)}>{ref}</Link> : ref);
  const people = (a: Alert) => (a.kind === 'SIGNALS' ? <>{t('ohaHumanSignal')} {signal(a.humanSignalId ?? '', a.humanSignalRef ?? '')}</>
    : <>{t('ohaCases', { condition: conditionText(a.conditionCode, lang) })} {a.humanCases?.status === 'OK' ? t('ohaAbout', { n: String(a.humanCases.value) }) : t('ohaFew')}</>);
  return (
    <Section title={t('ohaTitle')}>
      <FilterBar><Field label={t('ohaShow')}>{(id) => <select id={id} value={state} onChange={(e) => { setState(e.target.value); setOpen(null); }}>{STATES.map((s) => <option key={s} value={s}>{t(`ohas.${s}` as Key)}</option>)}</select>}</Field></FilterBar>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('ohaNone')}</p> : (
        <Table paged caption={t('ohaTitle')} head={[t('ohaDistrict'), t('ohaWarning'), t('ohaPeople'), t('ohaRaised'), t('status'), t('actions')]}
          rows={rows.map((a) => [<span key="d" title={a.districtCode}>{a.districtName}</span>, <span key="w">{t(`ohsec.${a.sector}` as Key)}: {codeText(a.signalType, lang)} {signal(a.signalId, a.signalRef)}, {when(a.observedAt, lang)}</span>, <span key="p">{people(a)}</span>, <When key="w21" at={a.createdAt} />,
            <StatusBadge key="s" text={t(`ohas.${a.state}` as Key)} tone={tone(a.state)} />,
            can('surveillance.one-health.alerts.decide') && a.state !== 'CLOSED' ? <button key="a" type="button" className="btn small" onClick={() => pick(a)}>{t('ohaHandle')}</button> : a.reasonCode ?? ''])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {open && (
        <div role="group" aria-label={t('ohaDecide')}>
          <h3>{t('ohaDecideFor', { district: open.districtName })}</h3>
          <Notice kind="info" role="note">{t('ohaNotProof', { days: String(open.windowDays) })}</Notice>
          <Form busy={step.busy} submitLabel={t('ohaDecide')} onSubmit={() => decide(open)}>
            <Field label={t('ohaDecision')}>{(id) => <select id={id} value={f.decision} onChange={(e) => setF({ ...f, decision: e.target.value })}>{(open.state === 'OPEN' ? ['INVESTIGATE', 'CLOSE'] : ['CLOSE']).map((d) => <option key={d} value={d}>{t(`ohad.${d}` as Key)}</option>)}</select>}</Field>
            <Field label={t('ohaReason')} hint={t('evcWhyHint')}>{(id) => <input id={id} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
          </Form>
        </div>)}
      {step.status}
      <p className="muted">{t('ohaHelp')}</p>
    </Section>
  );
}

/** Which kind of animal, plant or environmental signal should be watched together with which human disease: proposed by one person, approved by another. */
export function OneHealthRules() {
  const { t, lang, can } = useSession();
  const list = usePagedList<Rule>(`${V}/alert-rules`);
  const propose = useAction(); const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ sector: 'ANIMAL', signalType: '', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: '', windowDays: '14', minCases: '1', basisRef: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => { const ruleId = key.forContent(f); const r = await propose.run(() => api<Rule>('POST', `${V}/alert-rules`, { ruleId, ...f, windowDays: Number(f.windowDays), minCases: Number(f.minCases) })); if (r) { key.done(); list.reload(); } };
  const act = async (id: string, decision: string) => { const r = await decide.run(() => api<Rule>('POST', `${V}/alert-rules/${encodeURIComponent(id)}/decision`, { decision, approvalRef: approval })); if (r) list.reload(); };
  const mayDecide = can('surveillance.cases.policies.decide');
  return (
    <>
    <Section title={t('ohrTitle')}>
      {mayDecide && (list.data ?? []).some((r) => r.state === 'PROPOSED' || r.state === 'APPROVED') && <Field label={t('ohrApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(rows) => (
        <Table paged caption={t('ohrTitle')} head={[t('ohrType'), t('ohrCondition'), t('ohrDays'), t('ohrCases'), t('status'), t('actions')]}
          rows={rows.map((r) => [`${t(`ohsec.${r.sector}` as Key)}: ${codeText(r.signalType, lang)}`, <span key="c" title={`${r.codeSystem} ${r.codeVersion}`}>{conditionText(r.conditionCode, lang)}</span>, String(r.windowDays), String(r.minCases), r.state === 'ENDED' ? t('lnkEnded') : label(STATE_LABELS, r.state, lang),
            mayDecide && r.state === 'PROPOSED' ? <span key="a" className="row-actions"><button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'APPROVE')}>{t('ohrApprove')}</button>
              <button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'REJECT')}>{t('ohrReject')}</button></span>
              : mayDecide && r.state === 'APPROVED' ? <button key="e" type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'END')}>{t('ohrEnd')}</button> : ''])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
      <p className="muted">{t('ohrHelp')}</p>
    </Section>
    {can('surveillance.cases.policies.propose') && <Entry title={t('sv.newAlertRule')}><Form busy={propose.busy} submitLabel={t('ohrPropose')} onSubmit={submit}>
          <Field label={t('ohrSector')}>{(id) => <select id={id} value={f.sector} onChange={set('sector')}>{['ANIMAL', 'PLANT', 'ENVIRONMENT'].map((s) => <option key={s} value={s}>{t(`ohsec.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('ohrType')}>{(id) => <input id={id} value={f.signalType} onChange={set('signalType')} required pattern={CODE} placeholder="LIVESTOCK_DIE_OFF" />}</Field>
          <Field label={t('ohrCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required />}</Field>
          <Field label={t('ohrCodeList')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
          <Field label={t('ohrEdition')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
          <Field label={t('ohrDays')}>{(id) => <input id={id} type="number" min={1} max={60} value={f.windowDays} onChange={set('windowDays')} required />}</Field>
          <Field label={t('ohrCases')}>{(id) => <input id={id} type="number" min={1} max={1000} value={f.minCases} onChange={set('minCases')} required />}</Field>
          <Field label={t('ohrBasis')}>{(id) => <input id={id} value={f.basisRef} onChange={set('basisRef')} required pattern={REF} />}</Field>
        </Form>{propose.status}</Entry>}
    </>
  );
}
