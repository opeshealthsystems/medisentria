import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, FilterBar, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, cellBars, Clip, Facts, NextStep, Person, Two, useAreaReport, useAreas, useDay, WorkList } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { dayText, loc, decimalText } from '../format';
import type { Key } from '../i18n';
import { ExportCsv } from '../components/ExportCsv';

interface Measurement { measurementId: string; measurementCode: string; measurement: number; unit: string; measurementMethod: string; sourceEvidence: string; measuredOn: string;
  ageAtEventMonths: number; actor: string; verification: string | null; verifiedBy: string | null; evaluationId: string | null; classification: string | null; criteriaVersion: string | null }
interface Referral { referralId: string; evaluationId: string; referralRef: string; assignee: string; dueOn: string; actor: string; outcome: string | null; outcomeBy: string | null; overdue: boolean }
interface Immunisation { linked: boolean; overdue: number; due: number; given: number }
interface ChildRecord { childId: string; familyName: string; givenName: string; birthDate: string; gender: string; areaCode: string; status: string;
  measurements: Measurement[]; referrals: Referral[]; immunisation: Immunisation; createdBy: string; createdAt: string }
interface PageOf { items: ChildRecord[]; asOf: string; unverifiedMeasurements: number; openReferrals: number }
interface Candidate { childId: string; score: number; classification: string; familyName: string; givenName: string; birthDate: string }
interface Registration { childId: string; outcome: string; score: number }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface ChReport { definitionVersion: string | null; packVersion: string | null; periodStart: string; periodEnd: string; areaCode: string | null; suppressionThreshold: number; cells: Cell[];
  denominatorAvailable: boolean; denominatorSource: string | null; denominatorYear: number | null; screeningCoveragePercent: string | null; referralCompletionPercent: string | null;
  unverifiedMeasurements: number; sourceWatermark: string | null }

interface Rule { lineNo: number; measurementCode: string; unit: string; method: string; minAgeMonths: number; maxAgeMonths: number; lowerBound: number | null; upperBound: number | null; classification: string }
interface CriteriaSet { criteriaId: string; versionLabel: string; state: string; proposedBy: string; decidedBy: string | null; approvalRef: string | null; packVersion: string | null; rules: Rule[] }
interface RuleDraft { measurementCode: string; unit: string; method: string; minAgeMonths: string; maxAgeMonths: string; lowerBound: string; upperBound: string; classification: string }

const C = '/programmes/child-health';
const UNITS: Record<string, string[]> = { WEIGHT: ['kg', 'g'], LENGTH_HEIGHT: ['cm'], MUAC: ['mm', 'cm'], HEAD_CIRCUMFERENCE: ['cm'], BILATERAL_OEDEMA: ['grade'] };
const STATUSES = ['REGISTERED', 'AWAITING_VERIFICATION', 'SCREENED', 'REFERRAL_OPEN', 'REFERRAL_CLOSED'];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const st = (lang: 'en' | 'fr', v: string) => { const s = label(STATE_LABELS, v, lang); return s[0].toUpperCase() + s.slice(1); };

const chTone = (s: string) => (s === 'REFERRAL_OPEN' || s === 'AWAITING_VERIFICATION' ? 'warning' : s === 'REGISTERED' ? 'info' : 'success');
const CH_NEXT: Record<string, Key> = { REGISTERED: 'pgx.chMeasure', AWAITING_VERIFICATION: 'pgx.chVerify', SCREENED: 'pgx.chEvaluate', REFERRAL_OPEN: 'pgx.chRefer' };

/** The next step of one child: a verified result that meets a criterion needs a referral, one that meets none needs nothing. */
const chNext = (r: ChildRecord): Key => { const m = (r.measurements ?? []).filter((x) => x.verification === 'VERIFIED').at(-1); return r.status === 'SCREENED' && m?.classification ? (m.classification === 'NO_CRITERION_MET' ? 'pgx.nothing' : 'pgx.chAssign') : CH_NEXT[r.status] ?? 'pgx.nothing'; };

export function ChildHealthWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const reg = useAction();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', periodStart: '', periodEnd: '', search: '' });
  const [applied, setApplied] = useState(filter);
  const [f, setF] = useState({ familyName: '', givenName: '', birthDate: '', gender: 'female', areaCode: '' });
  const [candidates, setCandidates] = useState<Candidate[] | null>(null);
  const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
  const records = usePagedList<ChildRecord, Omit<PageOf, 'items'>>(`${C}/records${qs ? `?${qs}` : ''}`, 25, undefined, (b) => { const { items, ...head } = b as PageOf; return { items: items ?? [], head }; });
  const body = (requestId: string) => ({ requestId, ...f });
  const submit = async (decision?: { type: 'SAME' | 'DIFFERENT'; targetChildId?: string }) => {
    const requestId = key.forContent({ f, decision });
    const x = await reg.run(() => api<Registration>('POST', `${C}/records`, { child: body(requestId), decision: decision ? { ...decision, reasonCode: 'REVIEWED_IN_PERSON' } : null }));
    if (x) { key.done(); nav(paths.record('programmesChildHealth', x.childId)); return; }
    if (can('programmes.child-health.register')) {
      const c = await api<Candidate[]>('POST', `${C}/candidates`, body(requestId)).catch(() => null);
      if (c && c.length > 0) setCandidates(c);
    }
  };
  const report = useAreaReport<ChReport>('programmesChildHealth');
  const day = useDay(), area = useAreas();
  const reviewer = can('programmes.child-health.criteria.propose');
  return (
    <Page areaKey="programmesChildHealth" kind="workspace" title={t('nav.programmesChildHealth')} description={t('desc.programmesChildHealth')}>
      <AreaStrip areaKey="programmesChildHealth" />
      {report && (report.cells ?? []).length > 0 && <Section title={t('chRepTitle')}><Bars label={t('chRepTitle')} bars={cellBars(report.cells, (c) => t(`chc.${c}` as Key), t('chRepWithheld'), ['REFERRALS_OVERDUE', 'IMMUNISATION_OVERDUE'])} /></Section>}
      <Section title={t('chList')}>
        <div className="pg-filters">
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(filter); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}>
            <option value="">{t('filterAll')}</option>{STATUSES.map((s) => <option key={s} value={s}>{st(lang, s)}</option>)}</select>}</Field>
          <Field label={t('chPeriodStart')}>{(id) => <input id={id} type="date" value={filter.periodStart} onChange={(e) => setFilter({ ...filter, periodStart: e.target.value })} />}</Field>
          <Field label={t('chPeriodEnd')}>{(id) => <input id={id} type="date" value={filter.periodEnd} onChange={(e) => setFilter({ ...filter, periodEnd: e.target.value })} />}</Field>
          <Field label={t('chSearch')}>{(id) => <input id={id} value={filter.search} maxLength={120} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn small">{t('chApply')}</button>{qs && <button type="button" className="btn small" onClick={() => { const none = { status: '', periodStart: '', periodEnd: '', search: '' }; setFilter(none); setApplied(none); }}>{t('dashx.reset')}</button>}</div>
        </FilterBar>
        </div>
        <WorkList list={records} caption={t('chList')} filtered={!!qs} emptyTitle={t('pgx.chNone')} emptyText={t('pgx.chNoneSay')}
          head={[t('chChild'), t('chBirth'), t('pgx.area'), t('pgx.lastMeasure'), t('status'), t('pgx.next'), t('actions')]}
          row={(r) => { const m = (r.measurements ?? []).at(-1); return [<strong key="n">{`${r.familyName} ${r.givenName}`}</strong>, day(r.birthDate), area(r.areaCode), m ? <Two key="m" main={`${st(lang, m.measurementCode)}: ${m.measurement.toLocaleString(loc(lang))} ${m.unit}`} sub={day(m.measuredOn)} /> : <span key="m" className="muted">{t('pgx.noEntry')}</span>,
            <StatusBadge key="s" text={st(lang, r.status)} tone={chTone(r.status)} />, t(chNext(r)), <Link key={r.childId} className="btn small" to={paths.record('programmesChildHealth', r.childId)}>{t('openRecord')}</Link>]; }} />
        {records.head && <p className="muted pg-note">{t('chFreshness', { when: when(records.head.asOf, lang), unverified: String(records.head.unverifiedMeasurements), open: String(records.head.openReferrals) })}</p>}
      </Section>
      {can('programmes.child-health.register') && (
        <Entry title={t('chRegister')}>
          <Form busy={reg.busy} submitLabel={t('chRegister')} onSubmit={() => submit()}>
            <Field label={t('chFamily')}>{(id) => <input id={id} value={f.familyName} maxLength={120} onChange={(e) => setF({ ...f, familyName: e.target.value })} required />}</Field>
            <Field label={t('chGiven')}>{(id) => <input id={id} value={f.givenName} maxLength={120} onChange={(e) => setF({ ...f, givenName: e.target.value })} required />}</Field>
            <Field label={t('chBirth')}>{(id) => <input id={id} type="date" value={f.birthDate} onChange={(e) => setF({ ...f, birthDate: e.target.value })} required />}</Field>
            <Field label={t('chGender')}>{(id) => <select id={id} value={f.gender} onChange={(e) => setF({ ...f, gender: e.target.value })}>
              {['female', 'male', 'other', 'unknown'].map((g) => <option key={g} value={g}>{t(`chg.${g}` as Key)}</option>)}</select>}</Field>
            <Field label={t('chArea')}>{(id) => <input id={id} value={f.areaCode} onChange={(e) => setF({ ...f, areaCode: e.target.value })} required pattern={CODE} />}</Field>
          </Form>
          {reg.status}
          {candidates && (
            <Table caption={t('chCandidates')} head={[t('chFamily'), t('chGiven'), t('chBirth'), t('chScore'), t('actions')]}
              rows={candidates.map((c) => [c.familyName, c.givenName, day(c.birthDate), c.score?.toFixed(2),
                reviewer ? <span key="a" className="row-actions"><button className="btn small" onClick={() => submit({ type: 'SAME', targetChildId: c.childId })}>{t('chSame')}</button>
                  <button className="btn small" onClick={() => submit({ type: 'DIFFERENT' })}>{t('chDifferent')}</button></span> : t('chNeedsReview')])} />)}
        </Entry>
      )}
      {(can('programmes.child-health.read') || can('programmes.child-health.criteria.propose') || can('programmes.child-health.criteria.decide')) && <ChildHealthCriteria />}
    </Page>
  );
}

const EMPTY_RULE: RuleDraft = { measurementCode: 'MUAC', unit: 'mm', method: 'TAPE', minAgeMonths: '6', maxAgeMonths: '59', lowerBound: '', upperBound: '', classification: '' };
const UPPER = '[A-Z][A-Z0-9_]{1,59}';

/** Governed age-specific classification criteria: one officer proposes a versioned rule set, a different clinician approves it (step-up), bound to the active programme definition. */
function ChildHealthCriteria() {
  const { t, lang, can, subject } = useSession();
  const list = usePagedList<CriteriaSet>(`${C}/criteria`);
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [version, setVersion] = useState('');
  const [rules, setRules] = useState<RuleDraft[]>([{ ...EMPTY_RULE }]);
  const [approvalRef, setApprovalRef] = useState('');
  const setRule = (i: number, k: keyof RuleDraft, v: string) => setRules(rules.map((r, j) => (j === i ? { ...r, [k]: v, ...(k === 'measurementCode' ? { unit: UNITS[v]?.[0] ?? '' } : {}) } : r)));
  const num = (v: string) => (v.trim() === '' ? null : Number(v));
  const doPropose = async () => {
    const body = { versionLabel: version, rules: rules.map((r) => ({ measurementCode: r.measurementCode, unit: r.unit, method: r.method, minAgeMonths: Number(r.minAgeMonths), maxAgeMonths: Number(r.maxAgeMonths),
      lowerBound: num(r.lowerBound), upperBound: num(r.upperBound), classification: r.classification })) };
    const criteriaId = key.forContent(body);
    const x = await propose.run(() => api<CriteriaSet>('POST', `${C}/criteria`, { criteriaId, ...body }));
    if (x) { key.done(); setVersion(''); setRules([{ ...EMPTY_RULE }]); list.reload(); }
  };
  const doDecide = async (id: string, decision: 'APPROVE' | 'REJECT') => { if (await decide.run(() => api<CriteriaSet>('POST', `${C}/criteria/${encodeURIComponent(id)}/decision`, { decision, approvalRef }))) list.reload(); };
  const bound = (r: Rule) => (r.lowerBound === null ? `< ${r.upperBound} ${r.unit}` : r.upperBound === null ? `≥ ${r.lowerBound} ${r.unit}` : `${r.lowerBound} – ${r.upperBound} ${r.unit}`);
  return (<>
    <Section title={t('chCriteria')}>
      <Async load={list}>{(sets) => sets.length === 0 ? <p className="muted">{t('chCriteriaNone')}</p> : (<>
        {can('programmes.child-health.criteria.decide') && sets.some((c) => c.state === 'PROPOSED' && c.proposedBy !== subject) && <>
          <Notice kind="info" role="note">{t('chDecideStepUp')}</Notice>
          <div className="pg-reason"><Field label={t('chApprovalRef')}>{(id) => <input id={id} value={approvalRef} onChange={(e) => setApprovalRef(e.target.value)} pattern={REF} />}</Field></div></>}
        {sets.map((c) => (<div key={c.criteriaId}><p className="pg-set"><strong>{c.versionLabel}</strong> <StatusBadge text={st(lang, c.state)} tone={toneOf(c.state)} /></p>
          <Table paged caption={`${c.versionLabel} · ${st(lang, c.state)}${c.packVersion ? ` · ${c.packVersion}` : ''}`}
            head={[t('chMeasureCode'), t('chMethod'), t('chAgeRange'), t('chBounds'), t('chClassification')]}
            rows={[...(c.rules ?? []).map((r) => [st(lang, r.measurementCode), st(lang, r.method), `${r.minAgeMonths}–${r.maxAgeMonths}`, bound(r), st(lang, r.classification)]),
              ...(c.state !== 'PROPOSED' ? [[t('chDecidedBy', { who: c.decidedBy ?? '—', ref: c.approvalRef ?? '—' }), '', '', '', '']] : []),
              ...(c.state === 'PROPOSED' && can('programmes.child-health.criteria.decide') && c.proposedBy === subject ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '', t('chOwnProposal')]] : []),
              ...(c.state === 'PROPOSED' && !can('programmes.child-health.criteria.decide') ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '', t('chAwaitingDecision')]] : []),
              ...(c.state === 'PROPOSED' && can('programmes.child-health.criteria.decide') && c.proposedBy !== subject ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '',
                <span key="d" className="row-actions"><button className="btn small" disabled={decide.busy || !approvalRef} onClick={() => doDecide(c.criteriaId, 'APPROVE')}>{t('chApproveCriteria')}</button>
                  <button className="btn small" disabled={decide.busy || !approvalRef} onClick={() => doDecide(c.criteriaId, 'REJECT')}>{t('chRejectCriteria')}</button></span>]] : [])]} /></div>))}
        {decide.status}
      </>)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      <p className="muted pg-note">{t('chCriteriaHelp')}</p>
    </Section>
    {can('programmes.child-health.criteria.propose') && <Entry title={t('chProposeCriteria')}>
        <Form busy={propose.busy} submitLabel={t('chProposeCriteria')} onSubmit={doPropose}>
          <Field label={t('chCriteriaVersion')}>{(id) => <input id={id} value={version} onChange={(e) => setVersion(e.target.value)} required pattern={CODE} />}</Field>
          {rules.map((r, i) => (
            <fieldset key={i} className="row-actions">
              <legend>{t('chRuleN', { n: String(i + 1) })}</legend>
              <Field label={t('chMeasureCode')}>{(id) => <select id={id} value={r.measurementCode} onChange={(e) => setRule(i, 'measurementCode', e.target.value)}>{Object.keys(UNITS).map((m) => <option key={m} value={m}>{st(lang, m)}</option>)}</select>}</Field>
              <Field label={t('chUnit')}>{(id) => <select id={id} value={r.unit} onChange={(e) => setRule(i, 'unit', e.target.value)}>{(UNITS[r.measurementCode] ?? []).map((u) => <option key={u} value={u}>{u}</option>)}</select>}</Field>
              <Field label={t('chMethod')}>{(id) => <input id={id} value={r.method} onChange={(e) => setRule(i, 'method', e.target.value)} required pattern={UPPER} />}</Field>
              <Field label={t('chMinAge')}>{(id) => <input id={id} type="number" min={0} max={216} value={r.minAgeMonths} onChange={(e) => setRule(i, 'minAgeMonths', e.target.value)} required />}</Field>
              <Field label={t('chMaxAge')}>{(id) => <input id={id} type="number" min={0} max={216} value={r.maxAgeMonths} onChange={(e) => setRule(i, 'maxAgeMonths', e.target.value)} required />}</Field>
              <Field label={t('chLower')}>{(id) => <input id={id} type="number" step="any" value={r.lowerBound} onChange={(e) => setRule(i, 'lowerBound', e.target.value)} />}</Field>
              <Field label={t('chUpper')}>{(id) => <input id={id} type="number" step="any" value={r.upperBound} onChange={(e) => setRule(i, 'upperBound', e.target.value)} />}</Field>
              <Field label={t('chClassification')}>{(id) => <input id={id} value={r.classification} onChange={(e) => setRule(i, 'classification', e.target.value)} required pattern={UPPER} />}</Field>
              {rules.length > 1 && <button type="button" className="btn small" onClick={() => setRules(rules.filter((_, j) => j !== i))}>{t('chRemoveRule')}</button>}
            </fieldset>))}
          <button type="button" className="btn small" onClick={() => setRules([...rules, { ...EMPTY_RULE }])}>{t('chAddRule')}</button>
        </Form>
      {propose.status}
    </Entry>}
  </>);
}

export function ChildHealthRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const day = useDay(), area = useAreas();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<ChildRecord>('GET', `${C}/records/${rid}`), [id]);
  const add = useAction(), verify = useAction(), evaluate = useAction(), refer = useAction(), outcome = useAction();
  const addKey = useRequestKey(), refKey = useRequestKey();
  const [current, setCurrent] = useState<ChildRecord | null>(null);
  const [m, setM] = useState({ measurementCode: 'MUAC', measurement: '', unit: 'mm', measurementMethod: '', sourceEvidence: '', measuredOn: '' });
  const [reason, setReason] = useState('SOURCE_CHECKED');
  const [r, setR] = useState({ evaluationId: '', referralRef: '', assignee: '', dueOn: '' });
  const [o, setO] = useState({ outcome: 'COMPLETED', reasonCode: 'ATTENDED_FACILITY' });
  const v = current ?? rec.data;
  const submitMeasurement = async () => {
    const measurementId = addKey.forContent(m);
    const x = await add.run(() => api<ChildRecord>('POST', `${C}/records/${rid}/measurements`, { ...m, measurement: Number(m.measurement), measurementId }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const decide = async (mid: string, decision: 'VERIFIED' | 'REJECTED') => {
    const x = await verify.run(() => api<ChildRecord>('POST', `${C}/records/${rid}/measurements/${encodeURIComponent(mid)}/verification`, { decision, reasonCode: reason }));
    if (x) setCurrent(x);
  };
  const runEvaluation = async (mid: string) => {
    const x = await evaluate.run(() => api<ChildRecord>('POST', `${C}/records/${rid}/measurements/${encodeURIComponent(mid)}/evaluation`, { evaluationId: crypto.randomUUID() }));
    if (x) setCurrent(x);
  };
  const submitReferral = async () => {
    const referralId = refKey.forContent(r);
    const x = await refer.run(() => api<ChildRecord>('POST', `${C}/records/${rid}/referrals`, { ...r, referralId }));
    if (x) { refKey.done(); setCurrent(x); }
  };
  const submitOutcome = async (referralId: string) => {
    const x = await outcome.run(() => api<ChildRecord>('POST', `${C}/records/${rid}/referrals/${encodeURIComponent(referralId)}/outcome`, o));
    if (x) setCurrent(x);
  };
  const referable = v ? (v.measurements ?? []).filter((x) => x.evaluationId && x.classification && x.classification !== 'NO_CRITERION_MET' && !(v.referrals ?? []).some((y) => y.evaluationId === x.evaluationId)) : [];
  return (
    <Page areaKey="programmesChildHealth" kind="record" title={t('recordTitle', { area: t('nav.programmesChildHealth') })} recordLabel={v ? `${v.familyName} ${v.givenName}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.familyName} ${v.givenName}`}>
          <Facts items={[[t('status'), <StatusBadge key="s" text={st(lang, v.status)} tone={chTone(v.status)} />], [t('chBirth'), day(v.birthDate)], [t('chGender'), t(`chg.${v.gender}` as Key)], [t('pgx.area'), area(v.areaCode)],
            [t('chImmunisation'), v.immunisation?.linked ? t('chImmSummary', { overdue: String(v.immunisation?.overdue), due: String(v.immunisation?.due), given: String(v.immunisation?.given) }) : t('chImmNotLinked')]]} />
          <NextStep>{t(chNext(v))}</NextStep>
        </Section>
        {can('programmes.child-health.measure') && <Entry title={t('chAddMeasurement')} open={!(v.measurements ?? []).some((x) => !x.verification)}>
            <Form busy={add.busy} submitLabel={t('chAddMeasurement')} onSubmit={submitMeasurement}>
              <Field label={t('chKind')}>{(fid) => <select id={fid} value={m.measurementCode} onChange={(e) => setM({ ...m, measurementCode: e.target.value, unit: UNITS[e.target.value][0] })}>
                {Object.keys(UNITS).map((k) => <option key={k} value={k}>{st(lang, k)}</option>)}</select>}</Field>
              <Field label={t('chValue')}>{(fid) => <input id={fid} type="number" step="0.001" min="0" value={m.measurement} onChange={(e) => setM({ ...m, measurement: e.target.value })} required />}</Field>
              <Field label={t('chUnit')}>{(fid) => <select id={fid} value={m.unit} onChange={(e) => setM({ ...m, unit: e.target.value })}>
                {UNITS[m.measurementCode].map((u) => <option key={u} value={u}>{u}</option>)}</select>}</Field>
              <Field label={t('chMethod')}>{(fid) => <input id={fid} value={m.measurementMethod} onChange={(e) => setM({ ...m, measurementMethod: e.target.value })} required pattern={CODE} />}</Field>
              <Field label={t('chSource')}>{(fid) => <input id={fid} value={m.sourceEvidence} onChange={(e) => setM({ ...m, sourceEvidence: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('chMeasuredOn')}>{(fid) => <input id={fid} type="date" value={m.measuredOn} onChange={(e) => setM({ ...m, measuredOn: e.target.value })} required />}</Field>
            </Form>
          {add.status}
        </Entry>}
        {can('programmes.child-health.referral.assign') && referable.length > 0 && <Entry title={t('chAssign')} open>
            <Form busy={refer.busy} submitLabel={t('chAssign')} onSubmit={submitReferral}>
              <Field label={t('chClassification')}>{(fid) => <select id={fid} value={r.evaluationId} onChange={(e) => setR({ ...r, evaluationId: e.target.value })} required>
                <option value="">—</option>{referable.map((x) => <option key={x.evaluationId!} value={x.evaluationId!}>{`${st(lang, x.classification!)} · ${day(x.measuredOn)}`}</option>)}</select>}</Field>
              <Field label={t('chReferralRef')}>{(fid) => <input id={fid} value={r.referralRef} onChange={(e) => setR({ ...r, referralRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('chAssignee')}>{(fid) => <input id={fid} value={r.assignee} onChange={(e) => setR({ ...r, assignee: e.target.value })} required />}</Field>
              <Field label={t('chDue')}>{(fid) => <input id={fid} type="date" value={r.dueOn} onChange={(e) => setR({ ...r, dueOn: e.target.value })} required />}</Field>
            </Form>
        </Entry>}
        {refer.status}
        <Section title={t('chMeasurements')}>
          {can('programmes.child-health.verify') && (v.measurements ?? []).some((x) => !x.verification) && <div className="pg-reason"><Field label={t('chVerifyReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field></div>}
          {(v.measurements ?? []).length === 0 ? <p className="muted">{t('chNoMeasurements')}</p> : (
            <Table caption={t('chMeasurements')} head={[t('chKind'), t('chValue'), `${t('chMethod')} · ${t('chSource')}`, t('chAge'), t('chVerification'), t('hivResult')]}
              rows={[...(v.measurements ?? [])].sort((x, y) => Number(!!x.verification) - Number(!!y.verification)).map((x) => [st(lang, x.measurementCode), `${x.measurement.toLocaleString(loc(lang))} ${x.unit}`, <Two key="e" main={st(lang, x.measurementMethod)} sub={<Clip>{x.sourceEvidence}</Clip>} />, t('chMonths', { n: String(x.ageAtEventMonths) }),
                x.verification ? <StatusBadge key="s" text={st(lang, x.verification)} tone={x.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : can('programmes.child-health.verify')
                    ? <span key="a" className="row-actions"><button className="btn small" disabled={verify.busy} onClick={() => decide(x.measurementId, 'VERIFIED')}>{t('chVerify')}</button>
                      <button className="btn small" disabled={verify.busy} onClick={() => decide(x.measurementId, 'REJECTED')}>{t('chReject')}</button></span>
                    : <StatusBadge key="p" text={t('chPending')} tone={toneOf('PENDING')} />,
                x.classification ? `${st(lang, x.classification)} (${x.criteriaVersion ?? ''})`
                  : x.verification === 'VERIFIED' && can('programmes.child-health.evaluate')
                    ? <button key="e" className="btn small" disabled={evaluate.busy} onClick={() => runEvaluation(x.measurementId)}>{t('chEvaluate')}</button> : '—'])} />)}
          {verify.status}{evaluate.status}
          <p className="muted pg-note">{t('chNoManualClass')}</p>
        </Section>
        <Section title={t('chReferrals')}>
          {(v.referrals ?? []).length === 0 ? <p className="muted">{t('chNoReferrals')}</p> : (
            <Table caption={t('chReferrals')} head={[t('chReferralRef'), t('chAssignee'), t('chDue'), t('chOutcome')]}
              rows={(v.referrals ?? []).map((x) => [<Clip key="r">{x.referralRef}</Clip>, <Person key="p">{x.assignee}</Person>, day(x.dueOn),
                x.outcome ? st(lang, x.outcome)
                  : can('programmes.child-health.referral.outcome') && subject === x.assignee
                    ? <button key="o" className="btn small" disabled={outcome.busy} onClick={() => submitOutcome(x.referralId)}>{t('chRecordOutcome')}</button>
                    : <StatusBadge key="w" text={x.overdue ? t('chOverdue') : t('chOpen')} tone={x.overdue ? 'danger' : toneOf('PENDING')} />])} />)}
          {can('programmes.child-health.referral.outcome') && (v.referrals ?? []).some((x) => !x.outcome) && (<div className="pg-two">
            <Field label={t('chOutcome')}>{(fid) => <select id={fid} value={o.outcome} onChange={(e) => setO({ ...o, outcome: e.target.value })}>
              {['COMPLETED', 'NOT_COMPLETED', 'DECLINED'].map((x) => <option key={x} value={x}>{st(lang, x)}</option>)}</select>}</Field>
            <Field label={t('sigReason')}>{(fid) => <input id={fid} value={o.reasonCode} onChange={(e) => setO({ ...o, reasonCode: e.target.value })} pattern={CODE} />}</Field>
          </div>)}
          {outcome.status}
        </Section>
      </>)}
    </Page>
  );
}

export function ChildHealthReports() {
  const { t, lang } = useSession();
  const [q, setQ] = useState({ periodStart: '', periodEnd: '', areaCode: '' });
  const [applied, setApplied] = useState(q);
  const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
  const report = useLoad(() => api<ChReport>('GET', `${C}/report${qs ? `?${qs}` : ''}`), [qs]);
  return (
    <Page areaKey="programmesChildHealth" kind="reports" title={t('reportsTitle', { area: t('nav.programmesChildHealth') })}>
      <Form busy={false} submitLabel={t('chApply')} onSubmit={() => setApplied(q)}>
        <Field label={t('chPeriodStart')}>{(id) => <input id={id} type="date" value={q.periodStart} onChange={(e) => setQ({ ...q, periodStart: e.target.value })} />}</Field>
        <Field label={t('chPeriodEnd')}>{(id) => <input id={id} type="date" value={q.periodEnd} onChange={(e) => setQ({ ...q, periodEnd: e.target.value })} />}</Field>
        <Field label={t('chArea')}>{(id) => <input id={id} value={q.areaCode} onChange={(e) => setQ({ ...q, areaCode: e.target.value })} pattern={CODE} />}</Field>
      </Form>
      <ExportCsv path={`${C}/report/export${qs ? `?${qs}` : ''}`} filename="child-health-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('chRepTitle')}>
          <div className="pg-report-chart"><Bars label={t('chRepTitle')} bars={cellBars(r.cells, (c) => t(`chc.${c}` as Key), t('chRepWithheld'), ['REFERRALS_OVERDUE', 'IMMUNISATION_OVERDUE'])} /></div>
          <Table caption={t('chRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.cells ?? []).map((c) => [t(`chc.${c.indicator}` as Key), c.suppressed ? t('chRepWithheld') : String(c.value)]),
            [t('chRepCoverage'), r.screeningCoveragePercent ? decimalText(r.screeningCoveragePercent, lang) : t('repNoData')],
            [t('chRepDenominator'), r.denominatorAvailable ? `${r.denominatorSource ?? ''} (${r.denominatorYear ?? ''})` : t('chRepNoDenominator')],
            [t('chRepCompletion'), r.referralCompletionPercent ? decimalText(r.referralCompletionPercent, lang) : t('repNoData')],
            [t('chRepUnverified'), String(r.unverifiedMeasurements)],
            [t('chRepVersion'), r.definitionVersion ? `${r.definitionVersion} / ${r.packVersion ?? ''}` : t('repNoData')],
            [t('chRepPeriod'), `${dayText(r.periodStart, lang)} – ${dayText(r.periodEnd, lang)}`],
            [t('chRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
          <p className="muted pg-note">{t('chRepHelp')}</p>
        </Section>)}</Async>
    </Page>
  );
}
