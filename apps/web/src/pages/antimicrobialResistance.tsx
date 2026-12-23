import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { FilterBar, Async, EmptyState, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { antimicrobialText, dayOf, organismText, who } from '../names';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
import { monthName } from '../components/Trend';
import type { Lang } from '../i18n';

interface Observation {
  observationId: string; labResultId: string; isolateRef: string; organismCode: string; antimicrobialCode: string; method: string | null; breakpointVersion: string | null; interpretation: string;
  collectedOn: string; period: string; state: string; quarantineReason: string | null; reasonCode: string | null; duplicate: boolean; counted: boolean; labResultEffective: boolean | null;
  organismCodeSet: string; antimicrobialCodeSet: string; receivedBy: string; validatedBy: string | null; receivedAt: string; validatedAt: string | null; note: string;
}
interface RateRow { organismCode: string; antimicrobialCode: string; tested: number; resistant: number; intermediate: number; susceptible: number; resistancePercent: number | null; rateNote: string }
interface Aggregate { aggregateId: string; period: string; scopeRef: string; definitionVersion: string; sourceWatermark: string | null; observations: number; state: string; submittedBy: string; decidedBy: string | null; approvalRef: string | null; createdAt: string; rows: RateRow[] }
interface Completeness { received: number; quarantined: number; pendingValidation: number; validated: number; rejected: number; duplicates: number; counted: number; completenessPercent: number | null }
interface Rep { period: string; completeness: Completeness; approved: Aggregate[]; awaitingApproval: number }

const A = '/surveillance/antimicrobial-resistance';
const AREA = 'surveillanceAntimicrobialResistance' as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUID_RE = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const SCOPE_RE = `scope:national|facility:${UUID_RE}`;
const tone = (s: string) => (s === 'VALIDATED' || s === 'APPROVED' ? 'success' : s === 'QUARANTINED' || s === 'RETURNED' ? 'warning' : s === 'REJECTED' ? 'danger' : 'info') as 'success' | 'warning' | 'danger' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`amrs.${s}` as Key)} tone={tone(s)} />; }
const pct = (v: number | null) => (v === null ? '—' : `${v} %`);
const thisMonth = () => new Date().toISOString().slice(0, 7);

export function AntimicrobialResistanceWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ period: thisMonth(), status: '', search: '' });
  const list = usePagedList<Observation>(`${A}/observations?period=${encodeURIComponent(filter.period)}${filter.status ? `&state=${filter.status}` : ''}`, 15);
  const recv = useAction();
  const [f, setF] = useState({ labResultId: '', isolateRef: '', organismCode: '', antimicrobialCode: '', method: '', breakpointVersion: '', interpretation: 'R', collectedOn: new Date().toISOString().slice(0, 10), facilityRef: '' });
  const doReceive = async () => {
    const observationId = key.forContent(f);
    const v = await recv.run(() => api<Observation>('POST', `${A}/observations`, { observationId, ...f, method: f.method || null, breakpointVersion: f.breakpointVersion || null, facilityRef: f.facilityRef || null }));
    if (v) { key.done(); nav(paths.record(AREA, v.observationId)); }
  };
  const q = filter.search.trim().toLowerCase();
  return (
    <Page areaKey={AREA} kind="workspace" title={t('nav.surveillanceAntimicrobialResistance')} description={t('desc.surveillanceAntimicrobialResistance')}>
      <ReportTop<Rep> areaKey={AREA} charts={(r) => amrCharts(r, t, lang)} />
      <Section title={t('amrList')}>
        <FilterBar>
          <Field label={t('amrPeriod')}>{(id) => <input id={id} type="month" value={filter.period} onChange={(e) => setFilter({ ...filter, period: e.target.value })} />}</Field>
          <Field label={t('amrStatus')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('amrAll')}</option>{['RECEIVED', 'QUARANTINED', 'VALIDATED', 'REJECTED'].map((s) => <option key={s} value={s}>{t(`amrs.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('amrSearch')}>{(id) => <input id={id} type="search" value={filter.search} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
        </FilterBar>
        <Async load={list}>{(rows) => {
          const shown = rows.filter((x) => !q || `${x.isolateRef} ${x.organismCode} ${x.antimicrobialCode} ${organismText(x.organismCode)} ${antimicrobialText(x.antimicrobialCode, lang)}`.toLowerCase().includes(q));
          const open = rows.filter((x) => x.state === 'QUARANTINED' || x.state === 'RECEIVED').length;
          return (<>
            {shown.length === 0 ? <EmptyState title={t('sv.emptyAmr')}>{t('sv.emptyAmrText')}</EmptyState> : (
              <Table paged caption={t('amrList')} head={[t('amrIsolate'), t('amrOrganism'), t('amrDrug'), t('amrInterp'), t('amrStatus'), t('amrReceivedAt'), t('sv.next'), t('amrOpen')]}
                rows={shown.map((x) => [<Clip key="i">{x.isolateRef}</Clip>, <span key="g" title={x.organismCode}>{organismText(x.organismCode)}</span>, <span key="d" title={x.antimicrobialCode}>{antimicrobialText(x.antimicrobialCode, lang)}</span>, <StatusBadge key="r" text={t(`amri.${x.interpretation}` as Key)} tone={x.interpretation === 'R' ? 'danger' : x.interpretation === 'I' ? 'warning' : 'neutral'} />, <State key="s" s={x.state} />, <When key="w13" at={x.receivedAt} />, <Step key="n" of={({ RECEIVED: 'VALIDATE', QUARANTINED: 'METHOD' } as Record<string, string>)[x.state]} />,
                  <Link key={x.observationId} className="btn small" to={paths.record(AREA, x.observationId)}>{t('openRecord')}</Link>])} />)}
            {open > 0 && <p className="muted">{t(list.hasMore ? 'amrOpenExceptionsPartial' : 'amrOpenExceptions', { n: open })}</p>}
          </>);
        }}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('surveillance.antimicrobial-resistance.receive') && <Entry title={t('amrReceive')}><Form busy={recv.busy} submitLabel={t('amrReceiveDo')} onSubmit={doReceive}>
            <Field label={t('amrLabResult')}>{(id) => <input id={id} value={f.labResultId} onChange={(e) => setF({ ...f, labResultId: e.target.value })} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
            <Field label={t('amrIsolate')}>{(id) => <input id={id} value={f.isolateRef} onChange={(e) => setF({ ...f, isolateRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('amrOrganism')} hint={t('amrOrganismHint')}>{(id) => <input id={id} value={f.organismCode} onChange={(e) => setF({ ...f, organismCode: e.target.value })} required pattern="[0-9]{6,18}" />}</Field>
            <Field label={t('amrDrug')} hint={t('amrDrugHint')}>{(id) => <input id={id} value={f.antimicrobialCode} onChange={(e) => setF({ ...f, antimicrobialCode: e.target.value })} required pattern="[A-Z][0-9]{2}[A-Z]{2}[0-9]{2}" />}</Field>
            <Field label={t('amrMethod')}>{(id) => <select id={id} value={f.method} onChange={(e) => setF({ ...f, method: e.target.value })}><option value="">{t('amrNotGiven')}</option>{['DISK_DIFFUSION', 'BROTH_MICRODILUTION', 'GRADIENT_STRIP', 'AUTOMATED'].map((m) => <option key={m} value={m}>{t(`amrm.${m}` as Key)}</option>)}</select>}</Field>
            <Field label={t('amrBreakpoint')}>{(id) => <input id={id} value={f.breakpointVersion} onChange={(e) => setF({ ...f, breakpointVersion: e.target.value })} pattern={REF} />}</Field>
            <Field label={t('amrInterp')}>{(id) => <select id={id} value={f.interpretation} onChange={(e) => setF({ ...f, interpretation: e.target.value })}>{['S', 'I', 'R'].map((m) => <option key={m} value={m}>{t(`amri.${m}` as Key)}</option>)}</select>}</Field>
            <Field label={t('amrCollected')}>{(id) => <input id={id} type="date" value={f.collectedOn} onChange={(e) => setF({ ...f, collectedOn: e.target.value })} required />}</Field>
            <Field label={t('amrFacility')} hint={t('amrFacilityHint')}>{(id) => <input id={id} value={f.facilityRef} onChange={(e) => setF({ ...f, facilityRef: e.target.value })} pattern={UUID_RE} />}</Field>
          </Form>{recv.status}</Entry>}
      <Foot>{t('amrNote')}</Foot>
    </Page>
  );
}

/** Where this month's results stand, and the resistance of the newest approved summary; a rate exists only after a second person approved it. */
const amrCharts = (r: Rep, t: ReturnType<typeof useSession>['t'], lang: Lang): Chart[] => {
  const c = r.completeness;
  const top = (r.approved ?? [])[0];
  return [
    ...(c ? [{ title: t('sv.amrStates'), bars: [{ label: t('amrs.VALIDATED'), value: c.validated, tone: 'ok' as const }, { label: t('amrs.RECEIVED'), value: c.pendingValidation, tone: 'wait' as const }, { label: t('amrs.QUARANTINED'), value: c.quarantined, tone: 'wait' as const }, { label: t('amrs.REJECTED'), value: c.rejected }] }] : []),
    ...(top ? [{ title: t('sv.amrRates'), max: 100, bars: [...(top.rows ?? [])].sort((a, b) => (b.resistancePercent ?? -1) - (a.resistancePercent ?? -1)).map((x) => ({ label: `${organismText(x.organismCode)} · ${antimicrobialText(x.antimicrobialCode, lang)}`, value: x.resistancePercent, text: x.resistancePercent === null ? undefined : `${x.resistancePercent} % (${t('sv.labOf', { n: x.resistant, all: x.tested })})`, tone: 'act' as const })), note: `${scopeText(top.scopeRef, t)} · ${monthName(top.period, lang, 'long')}` }] : []),
  ];
};
const scopeText = (ref: string, t: ReturnType<typeof useSession>['t']) => (ref === 'scope:national' ? t('sv.national') : ref);

export function AntimicrobialResistanceRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const ob = useLoad(() => api<Observation>('GET', `${A}/observations/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Observation | null>(null);
  const [reason, setReason] = useState('');
  const [confirm, setConfirm] = useState<string | null>(null);
  const v = cur ?? ob.data;
  const go = async (decision: string) => {
    const r = await step.run(() => api<Observation>('POST', `${A}/observations/${encodeURIComponent(id ?? '')}/validation`, { decision, reasonCode: decision === 'REJECT' ? reason : null }));
    setConfirm(null); if (r) setCur(r);
  };
  return (
    <Page areaKey={AREA} kind="record" title={t('recordTitle', { area: t('nav.surveillanceAntimicrobialResistance') })} recordLabel={v ? `${v.isolateRef} · ${antimicrobialText(v.antimicrobialCode, lang)}` : undefined}>
      <Async load={ob}>{() => null}</Async>
      {v && (
        <Section title={`${v.isolateRef} · ${organismText(v.organismCode)} · ${antimicrobialText(v.antimicrobialCode, lang)}`}>
          {v.quarantineReason && <Notice kind="warning" role="status">{t('amrQuarantined', { reason: reasonText(v.quarantineReason, lang) })}</Notice>}
          {v.labResultEffective === false && <Notice kind="warning" role="status">{reasonText('LAB_RESULT_SUPERSEDED', lang)}</Notice>}
          <dl className="facts sb-facts">
            <div><dt>{t('amrStatus')}</dt><dd><State s={v.state} />{v.duplicate ? ` ${t('amrDuplicate')}` : ''}</dd></div>
            <div><dt>{t('amrCounted')}</dt><dd>{v.counted ? t('amrYes') : t('amrNo')}</dd></div>
            <div><dt>{t('amrOrganism')}</dt><dd>{organismText(v.organismCode)} · {v.organismCode} ({reasonText(v.organismCodeSet, lang)})</dd></div>
            <div><dt>{t('amrDrug')}</dt><dd>{antimicrobialText(v.antimicrobialCode, lang)} · {v.antimicrobialCode} ({reasonText(v.antimicrobialCodeSet, lang)})</dd></div>
            <div><dt>{t('amrMethod')}</dt><dd>{v.method ? t(`amrm.${v.method}` as Key) : t('amrNotGiven')}</dd></div>
            <div><dt>{t('amrBreakpoint')}</dt><dd>{v.breakpointVersion ?? t('amrNotGiven')}</dd></div>
            <div><dt>{t('amrInterp')}</dt><dd>{t(`amri.${v.interpretation}` as Key)}</dd></div>
            <div><dt>{t('amrCollected')}</dt><dd>{dayOf(v.collectedOn, lang)}</dd></div>
            <div><dt>{t('amrLabResult')}</dt><dd>{can('surveillance.laboratory.read') ? <Link to={paths.record('surveillanceLaboratory', v.labResultId)}>{t('sv.openResult')}</Link> : <Clip>{v.labResultId}</Clip>}</dd></div>
            <div><dt>{t('amrReceivedAt')}</dt><dd>{when(v.receivedAt, lang)} · {who(v.receivedBy)}</dd></div>
            <div><dt>{t('amrValidatedAt')}</dt><dd>{v.validatedAt ? `${when(v.validatedAt, lang)} · ${who(v.validatedBy)}` : '—'}{v.reasonCode ? ` (${v.reasonCode})` : ''}</dd></div>
          </dl>
          {(v.state === 'RECEIVED' || v.state === 'QUARANTINED') && can('surveillance.antimicrobial-resistance.validate') && (
            <div className="row-actions" aria-live="polite">
              {v.state === 'RECEIVED' && <button className="btn small" disabled={step.busy} onClick={() => setConfirm('VALIDATE')}>{t('amrValidate')}</button>}
              <Field label={t('amrRejectReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
              <button className="btn small" disabled={!reason || step.busy} onClick={() => setConfirm('REJECT')}>{t('amrReject')}</button>
            </div>)}
          {confirm && (
            <Notice kind="info" role="dialog" label={t('amrConfirm')}>
              <p>{t(confirm === 'VALIDATE' ? 'amrConfirmValidate' : 'amrConfirmReject')}</p>
              <span className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => go(confirm)}>{t('amrConfirm')}</button><button className="btn small" onClick={() => setConfirm(null)}>{t('amrCancel')}</button></span>
            </Notice>)}
          {step.status}
        </Section>)}
      <Foot>{t('amrNote')}</Foot>
    </Page>
  );
}

function Rates({ a }: { a: Aggregate }) {
  const { t, lang } = useSession();
  return (
    <Table caption={`${a.scopeRef} · ${a.period}`} head={[t('amrOrganism'), t('amrDrug'), t('amrTested'), t('amrResistant'), t('amrIntermediate'), t('amrSusceptible'), t('amrRate')]} numeric={[2, 3, 4, 5, 6]}
      rows={(a.rows ?? []).map((r) => [organismText(r.organismCode), antimicrobialText(r.antimicrobialCode, lang), String(r.tested), String(r.resistant), String(r.intermediate), String(r.susceptible), pct(r.resistancePercent)])} />
  );
}

export function AntimicrobialResistanceReports() {
  const { t, lang, can } = useSession();
  const key = useRequestKey();
  const [period, setPeriod] = useState(thisMonth());
  const r = useLoad(() => api<Rep>('GET', `${A}/report?period=${encodeURIComponent(period)}`), [period]);
  const aggs = usePagedList<Aggregate>(`${A}/aggregates`);
  const submit = useAction(); const decide = useAction();
  const [sf, setSf] = useState({ scopeRef: '', definitionVersion: 'FIRST_ISOLATE_MONTHLY_V1' });
  const [approval, setApproval] = useState('');
  const doSubmit = async () => { const body = { period, ...sf }; const aggregateId = key.forContent(body); const v = await submit.run(() => api<Aggregate>('POST', `${A}/aggregates`, { aggregateId, ...body })); if (v) { key.done(); aggs.reload(); r.reload(); } };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<Aggregate>('POST', `${A}/aggregates/${id}/decision`, { decision, approvalRef: approval })); if (v) { aggs.reload(); r.reload(); } };
  return (
    <Page areaKey={AREA} kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceAntimicrobialResistance') })}>
      <Field label={t('amrPeriod')}>{(id) => <input id={id} type="month" value={period} onChange={(e) => setPeriod(e.target.value)} />}</Field>
      <Async load={r}>{(x) => (<>
        <Side>{amrCharts(x, t, lang).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('amrCompleteness')}>
          <Table caption={t('amrCompleteness')} head={[t('amrWhat'), t('amrCount')]} rows={[[t('amrReceivedCount'), String(x.completeness?.received)], [t('amrQuarantinedCount'), String(x.completeness?.quarantined)], [t('amrPending'), String(x.completeness?.pendingValidation)],
            [t('amrValidatedCount'), String(x.completeness?.validated)], [t('amrRejectedCount'), String(x.completeness?.rejected)], [t('amrDuplicates'), String(x.completeness?.duplicates)], [t('amrCountedCount'), String(x.completeness?.counted)],
            [t('amrCompletenessPct'), pct(x.completeness?.completenessPercent)], [t('amrAwaiting'), String(x.awaitingApproval)]]} />
        </Section>
        <Section title={t('amrApprovedRates')}>
          {(x.approved ?? []).length === 0 ? <p className="muted">{t('amrNoApproved')}</p> : (x.approved ?? []).slice(0, 5).map((a) => <Rates key={a.aggregateId} a={a} />)}
        </Section></>)}</Async>
      <Section title={t('amrAggregates')}>
        {can('surveillance.antimicrobial-resistance.aggregate.decide') && (aggs.data ?? []).some((a) => a.state === 'SUBMITTED') && <Field label={t('amrApprovalRef')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REF} />}</Field>}
        <Async load={aggs}>{(rows) => rows.length === 0 ? <p className="muted">{t('amrNone')}</p> : (
          <Table paged caption={t('amrAggregates')} head={[t('amrPeriod'), t('amrScope'), t('amrCount'), t('amrStatus'), t('amrSubmittedAt'), t('amrActions')]}
            rows={rows.map((a) => [monthName(a.period, lang, 'long'), scopeText(a.scopeRef, t), String(a.observations), <State key="s" s={a.state} />, <When key="w14" at={a.createdAt} />,
              a.state === 'SUBMITTED' && can('surveillance.antimicrobial-resistance.aggregate.decide') ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(a.aggregateId, 'APPROVE')}>{t('amrApprove')}</button><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(a.aggregateId, 'RETURN')}>{t('amrReturn')}</button></span> : ''])} />
        )}</Async><Pager list={aggs} count={aggs.data?.length ?? 0} />{decide.status}
      </Section>
      {can('surveillance.antimicrobial-resistance.aggregate.submit') && (
        <Entry title={t('amrSubmit')}>
          <Form busy={submit.busy} submitLabel={t('amrSubmitDo')} onSubmit={doSubmit}>
            <Field label={t('amrScope')} hint={t('amrScopeHint')}>{(id) => <input id={id} value={sf.scopeRef} onChange={(e) => setSf({ ...sf, scopeRef: e.target.value })} required pattern={SCOPE_RE} placeholder="scope:national" />}</Field>
            <Field label={t('amrDefinition')}>{(id) => <select id={id} value={sf.definitionVersion} onChange={(e) => setSf({ ...sf, definitionVersion: e.target.value })}><option value="FIRST_ISOLATE_MONTHLY_V1">{t('amrDefFirstIsolate')}</option></select>}</Field>
          </Form>{submit.status}
        </Entry>)}
      <Entry title={t('sv.export')}><ExportCsv path={`${A}/report/export?period=${encodeURIComponent(period)}`} filename="antimicrobial-resistance-report.csv" /></Entry>
      <Foot>{t('amrNote')}</Foot>
    </Page>
  );
}
