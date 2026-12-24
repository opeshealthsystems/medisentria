import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { Async, Pager, Field, Form, Notice, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, useDay, WorkList, Two, type Bar } from '../components/Programme';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { isoMonth, registerCode, useUrlFilters, writeFilters } from '../hooks/useUrlFilters';
import { lastMonths, period } from './dashboardExplore';
import { monthName, Trend } from '../components/Trend';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { conditionText, linkText, loc, decimalText } from '../format';

interface Evidence { evidenceId: string; kind: string; evidenceRef: string; resultCode: string; occurredOn: string; actor: string }
interface Review { reconciliationId: string; decision: string; relatedRecordId: string | null; reasonCode: string; actor: string }
interface MalariaRecord { recordId: string; episodeId: string; definitionId: string; policyVersion: string; caseClassification: string | null; stillConfirmed: boolean; patientLink: string;
  latestOutcome: string | null; evidence: Evidence[]; reconciliations: Review[]; possibleRecurrences: string[]; linkedBy: string }
interface Definition { definitionId: string; policyId: string; codeSystem: string; codeVersion: string; conditionCode: string; state: string; proposedBy: string }
interface Eligible { episodeId: string; definitionId: string; conditionCode: string; patientLink: string }
interface PolicyRow { policyId: string; codeSystem: string; codeVersion: string; diseaseCode: string; state: string }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface MalariaReport { suppressionThreshold: number; cells: Cell[]; interventionCoveragePercent: string | null }
const CELL_LABELS = { CONFIRMED_CASES: 'malRepConfirmed', LINKED_NO_LONGER_CONFIRMED: 'malRepNoLonger', TESTED: 'malRepTested', TESTED_POSITIVE: 'malRepPositive', TREATMENT_RECORDED: 'malRepTreated',
  DEATHS: 'malRepDeaths', WITHOUT_OUTCOME: 'malRepNoOutcome', PREVENTION_RECORDED: 'malRepPrevention', RECURRENCE_NOT_RECONCILED: 'malRepRecurrence' } as const;

const M = '/programmes/malaria';
const OUTCOMES = ['RECOVERED', 'DIED', 'REFERRED', 'LOST_TO_FOLLOW_UP', 'UNKNOWN', 'NONE'] as const;
const KINDS = ['TEST', 'TREATMENT', 'PREVENTION', 'OUTCOME', 'FOLLOW_UP'];
const RESULTS: Record<string, string[] | null> = { TEST: ['POSITIVE', 'NEGATIVE', 'INCONCLUSIVE'], OUTCOME: ['RECOVERED', 'DIED', 'REFERRED', 'LOST_TO_FOLLOW_UP', 'UNKNOWN'], TREATMENT: null, PREVENTION: null, FOLLOW_UP: null };
const tone = (s: string) => (['APPROVED'].includes(s) ? 'success' : ['REJECTED'].includes(s) ? 'danger' : ['PROPOSED'].includes(s) ? 'info' : toneOf(s));
const Badge = ({ state }: { state: string }) => { const { lang } = useSession(); return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={tone(state)} />; };

const outcomeTone = (o: string) => (o === 'RECOVERED' ? 'success' : o === 'DIED' ? 'danger' : o === 'LOST_TO_FOLLOW_UP' ? 'warning' : 'neutral');
/** A recorded death nobody has reviewed yet, whatever else the record still needs. */
const deathWaiting = (r: MalariaRecord) => r.latestOutcome === 'DIED' && !(r.reconciliations ?? []).some((x) => x.decision.startsWith('DEATH_'));
const nextFor = (r: MalariaRecord) => (!r.stillConfirmed ? 'pgx.doReview' : (r.possibleRecurrences ?? []).length > 0 && !(r.reconciliations ?? []).some((x) => ['RECURRENCE', 'NEW_ILLNESS'].includes(x.decision)) ? 'pgx.malCompare' : deathWaiting(r) ? 'pgx.malDeath' : !(r.evidence ?? []).some((e) => e.kind === 'TREATMENT') && !r.latestOutcome ? 'pgx.malTreat' : !r.latestOutcome ? 'pgx.malOutcome' : 'pgx.nothing') as Key;

/** The last twelve months of confirmed cases and the regions side by side, from the same report as the Reports page. */
function MalariaBoard() {
  const { t, profile } = useSession();
  const months = useMemo(() => lastMonths(36, profile.timezone), [profile.timezone]);
  const { from, to } = period('', '', months);
  const slice = useLoad(() => api<MalariaSlice>('GET', `${M}/report/explore?${writeFilters(SLICE_SPEC, { from, to, area: '' }).toString()}`), [from, to]);
  const x = slice.data;
  if (!x || !Array.isArray(x.trend) || !Array.isArray(x.rows) || !x.measures?.length) return null;
  const name = t(`malx.${x.measures[0]}` as TKey);
  return (
    <div className="pg-cols">
      {x.trend.length > 1 && <Section title={t('dashx.trends')}><Trend name={name} trend={x.trend.map((m) => ({ month: m.month, value: m.cells[0]?.value ?? null, status: m.cells[0]?.status ?? 'NO_DATA' }))} /></Section>}
      {x.rows.length > 0 && <Section title={t('dashx.places')}><Bars label={`${name}, ${t('dashx.places')}`} bars={x.rows.map((r): Bar => ({ name: r.name ?? t('dashx.unplaced'), value: r.cells[0]?.status === 'OK' ? (r.cells[0].value ?? 0) : null, word: t(`dashs.${r.cells[0]?.status ?? 'NO_DATA'}` as TKey) }))} /></Section>}
    </div>
  );
}

export function MalariaWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const link = useAction();
  const key = useRequestKey();
  const [pick, setPick] = useState('');
  const filters = useListFilters(OUTCOMES);
  const day = useDay();
  const records = usePagedList<MalariaRecord>(`${M}/records${filters.query}`, undefined, 200);
  const eligible = useLoad(() => (can('programmes.malaria.link') ? api<Eligible[]>('GET', `${M}/eligible-episodes`) : Promise.resolve([] as Eligible[])));
  const definitions = usePagedList<Definition>(`${M}/definitions`);
  const submit = async () => {
    const chosen = eligible.data?.find((e) => e.episodeId === pick);
    if (!chosen) return;
    const recordId = key.forContent({ pick });
    const v = await link.run(() => api<MalariaRecord>('POST', `${M}/records`, { recordId, episodeId: chosen.episodeId, definitionId: chosen.definitionId }));
    if (v) { key.done(); nav(paths.record('programmesMalaria', v.recordId)); }
  };
  return (
    <Page areaKey="programmesMalaria" kind="workspace" title={t('nav.programmesMalaria')} description={t('desc.programmesMalaria')}>
      <AreaStrip areaKey="programmesMalaria" />
      {can('programmes.malaria.report.read') && <MalariaBoard />}
      <Section title={t('malList')}>
        <div className="pg-filters"><ListFilters filters={filters} statusLabel={t('malOutcome')} statusText={(s) => (s === 'NONE' ? t('malNoOutcome') : label(STATE_LABELS, s, lang))} searchLabel={t('lfSearchPerson')} dateHint={t('lfDateOpened')} /></div>
        <WorkList list={records} caption={t('malList')} filtered={filters.active} emptyTitle={t('pgx.malNone')} emptyText={t('pgx.malNoneSay')}
          head={[t('pgx.case'), t('malStill'), t('pgx.last'), t('malOutcome'), t('pgx.next'), t('actions')]}
          row={(r) => { const e = (r.evidence ?? []).at(-1); return [<span key="c" title={r.patientLink}>{linkText(r.patientLink)}</span>, <StatusBadge key="s" text={r.stillConfirmed ? t('malStillYes') : t('malStillNo')} tone={r.stillConfirmed ? 'info' : 'warning'} />,
            e ? <Two key="e" main={`${label(STATE_LABELS, e.kind, lang)}: ${label(STATE_LABELS, e.resultCode, lang)}`} sub={day(e.occurredOn)} /> : <span key="e" className="muted">{t('pgx.noEntry')}</span>,
            r.latestOutcome ? <StatusBadge key="o" text={label(STATE_LABELS, r.latestOutcome, lang)} tone={outcomeTone(r.latestOutcome)} /> : <span key="o" className="muted">{t('malNoOutcome')}</span>, t(nextFor(r)),
            <Link key={r.recordId} className="btn small" to={paths.record('programmesMalaria', r.recordId)}>{t('openRecord')}</Link>]; }} />
      </Section>
      {can('programmes.malaria.link') && (
        <Entry title={t('malLink')}>
          <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('malNoneEligible')}</p> : (
            <Form busy={link.busy} submitLabel={t('malLink')} onSubmit={submit}>
              <Field label={t('malEpisode')}>{(id) => (
                <select id={id} value={pick} onChange={(e) => setPick(e.target.value)} required>
                  <option value="">—</option>
                  {rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{conditionText(e.conditionCode, lang)} · {linkText(e.patientLink)}</option>)}
                </select>)}</Field>
            </Form>)}</Async>
          {link.status}
        </Entry>
      )}
      <DefinitionSection definitions={definitions} />
    </Page>
  );
}

function DefinitionSection({ definitions }: { definitions: PagedList<Definition> }) {
  const { t, lang, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [policy, setPolicy] = useState('');
  const [approval, setApproval] = useState('');
  const policies = useLoad(() => (can('programmes.malaria.definitions.propose') ? apiAll<PolicyRow>('/surveillance/policies') : Promise.resolve([] as PolicyRow[])));
  const submit = async () => {
    const definitionId = key.forContent({ policy });
    const v = await propose.run(() => api<Definition>('POST', `${M}/definitions`, { definitionId, policyId: policy }));
    if (v) { key.done(); definitions.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Definition>('POST', `${M}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (r) definitions.reload(); };
  return (<>
    <Section title={t('malDefs')}>
      {can('programmes.malaria.definitions.decide') && (definitions.data ?? []).some((d) => d.state === 'PROPOSED') && <div className="pg-reason"><Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field></div>}
      <Async load={definitions}>{(rows) => (
        <Table paged caption={t('malDefs')} head={[t('polCondition'), t('polVersion'), t('status'), t('actions')]}
          rows={rows.map((d) => [conditionText(d.conditionCode, lang), `${d.codeSystem} ${d.codeVersion}`, <Badge key="b" state={d.state} />,
            d.state === 'PROPOSED' && can('programmes.malaria.definitions.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async><Pager list={definitions} count={definitions.data?.length ?? 0} />
      {decide.status}
      <p className="muted pg-note">{t('malDefHelp')}</p>
    </Section>
    {can('programmes.malaria.definitions.propose') && <Entry title={t('malPropose')}>
        <Async load={policies}>{(rows) => (
          <Form busy={propose.busy} submitLabel={t('malPropose')} onSubmit={submit}>
            <Field label={t('malPolicy')}>{(id) => (
              <select id={id} value={policy} onChange={(e) => setPolicy(e.target.value)} required>
                <option value="">—</option>
                {rows.filter((p) => p.state === 'APPROVED').map((p) => <option key={p.policyId} value={p.policyId}>{conditionText(p.diseaseCode, lang)} · {p.codeSystem} {p.codeVersion}</option>)}
              </select>)}</Field>
          </Form>)}</Async>
      {propose.status}
    </Entry>}
  </>);
}

export function MalariaRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rec = useLoad(() => api<MalariaRecord>('GET', `${M}/records/${encodeURIComponent(id ?? '')}`), [id]);
  const add = useAction();
  const review = useAction();
  const addKey = useRequestKey();
  const reviewKey = useRequestKey();
  const [current, setCurrent] = useState<MalariaRecord | null>(null);
  const [f, setF] = useState({ kind: 'TEST', evidenceRef: '', resultCode: 'POSITIVE', occurredOn: '' });
  const [r, setR] = useState({ decision: 'RECURRENCE', relatedRecordId: '', reasonCode: 'SAME_ILLNESS' });
  const v = current ?? rec.data;
  const results = RESULTS[f.kind];
  const setKind = (kind: string) => setF({ ...f, kind, resultCode: RESULTS[kind]?.[0] ?? 'RECORDED' });
  const submitEvidence = async () => {
    const evidenceId = addKey.forContent(f);
    const x = await add.run(() => api<MalariaRecord>('POST', `${M}/records/${encodeURIComponent(id ?? '')}/evidence`, { ...f, evidenceId, occurredOn: new Date(f.occurredOn).toISOString() }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const submitReview = async () => {
    const reconciliationId = reviewKey.forContent(r);
    const x = await review.run(() => api<MalariaRecord>('POST', `${M}/records/${encodeURIComponent(id ?? '')}/reconciliation`, { ...r, reconciliationId, relatedRecordId: r.relatedRecordId || null }));
    if (x) { reviewKey.done(); setCurrent(x); }
  };
  return (
    <Page areaKey="programmesMalaria" kind="record" title={t('recordTitle', { area: t('nav.programmesMalaria') })} recordLabel={v ? linkText(v.patientLink) : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={linkText(v.patientLink)}>
          <Facts items={[[t('malStill'), `${v.stillConfirmed ? t('malStillYes') : t('malStillNo')}${v.caseClassification ? ` · ${label(STATE_LABELS, v.caseClassification, lang)}` : ''}`],
            [t('malOutcome'), v.latestOutcome ? <StatusBadge key="o" text={label(STATE_LABELS, v.latestOutcome, lang)} tone={outcomeTone(v.latestOutcome)} /> : t('malNoOutcome')],
            [t('malEpisode'), can('surveillance.overview.read') ? <Link key="l" to={paths.record('surveillanceOverview', v.episodeId)}>{t('openRecord')}</Link> : <span key="c" title={v.episodeId}>{v.episodeId.slice(0, 8)}</span>],
            [t('malPossible'), (v.possibleRecurrences ?? []).length === 0 ? '—' : <span key="p" className="row-actions">{(v.possibleRecurrences ?? []).map((x) => <Link key={x} to={paths.record('programmesMalaria', x)}>{`${t('pgx.record')} ${x.slice(0, 8)}`}</Link>)}</span>], [t('polVersion'), v.policyVersion]]} />
          <NextStep>{t(nextFor(v))}</NextStep>
        </Section>
        {can('programmes.malaria.link') && <Entry title={t('malAdd')} open={!v.latestOutcome}>
            <Form busy={add.busy} submitLabel={t('malAdd')} onSubmit={submitEvidence}>
              <Field label={t('malKind')}>{(fid) => <select id={fid} value={f.kind} onChange={(e) => setKind(e.target.value)}>{KINDS.map((k) => <option key={k} value={k}>{label(STATE_LABELS, k, lang)}</option>)}</select>}</Field>
              <Field label={t('malRef')}>{(fid) => <input id={fid} value={f.evidenceRef} onChange={(e) => setF({ ...f, evidenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('malResult')}>{(fid) => results
                ? <select id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })}>{results.map((x) => <option key={x} value={x}>{label(STATE_LABELS, x, lang)}</option>)}</select>
                : <input id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('malDate')}>{(fid) => <input id={fid} type="datetime-local" value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
            </Form>
          {add.status}
        </Entry>}
        {can('programmes.malaria.reconcile') && <Entry title={t('malReconcile')} open={deathWaiting(v) || nextFor(v) === 'pgx.malCompare'}>
            <Form busy={review.busy} submitLabel={t('malReconcileDo')} onSubmit={submitReview}>
              <Field label={t('malDecision')}>{(fid) => <select id={fid} value={r.decision} onChange={(e) => setR({ ...r, decision: e.target.value })}>{['RECURRENCE', 'NEW_ILLNESS', 'FOLLOW_UP_DONE', ...(v.latestOutcome === 'DIED' ? ['DEATH_MALARIA', 'DEATH_OTHER'] : [])].map((k) => <option key={k} value={k}>{label(STATE_LABELS, k, lang)}</option>)}</select>}</Field>
              <Field label={t('malRelated')}>{(fid) => <select id={fid} value={r.relatedRecordId} onChange={(e) => setR({ ...r, relatedRecordId: e.target.value })}><option value="">—</option>{(v.possibleRecurrences ?? []).map((x) => <option key={x} value={x}>{`${t('pgx.record')} ${x.slice(0, 8)}`}</option>)}</select>}</Field>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={r.reasonCode} onChange={(e) => setR({ ...r, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>
          {review.status}
        </Entry>}
        <Section title={t('malEvidence')}>
          {(v.evidence ?? []).length === 0 ? <p className="muted">{t('malNoEvidence')}</p> : (
            <Table caption={t('malEvidence')} head={[t('malKind'), t('malRef'), t('malResult'), t('malDate')]}
              rows={[...(v.evidence ?? [])].reverse().map((e) => [label(STATE_LABELS, e.kind, lang), <Clip key="r">{e.evidenceRef}</Clip>, label(STATE_LABELS, e.resultCode, lang), when(e.occurredOn, lang)])} />)}
          <p className="muted pg-note">{t('malNoDose')}</p>
        </Section>
        {(v.reconciliations ?? []).length > 0 && <Section title={t('malReviews')}>
          {(v.reconciliations ?? []).length > 0 && <Table caption={t('malReviews')} head={[t('malDecision'), t('sigReason')]} rows={(v.reconciliations ?? []).map((x) => [label(STATE_LABELS, x.decision, lang), x.reasonCode])} />}
        </Section>}
      </>)}
    </Page>
  );
}

interface RCell { value: number | null; status: string }
interface Incidence { per1000: number | null; status: string; population: number | null; year: number | null; versionId: string | null; source: string | null; kind: string | null }
interface Place { code: string; name: string; level: string }
interface MalariaSlice { from: string; to: string; area: Place | null; path: Place[]; regions: Place[]; rowLevel: string; measures: string[]; total: RCell[]; incidence: Incidence; trend: { month: string; cells: RCell[] }[];
  rows: { kind: string; code: string | null; name: string | null; cells: RCell[]; incidence: Incidence }[]; undated: RCell; ageSexAllowed: boolean; ages: { group: string; cells: RCell[] }[]; sexes: { group: string; cells: RCell[] }[];
  followUpDays: number; completeness: { expected: number; received: number; percent: string | null; facilities: number; reportingFacilities: number }; definitions: { conditionCode: string; codeSystem: string; codeVersion: string; version: number }[];
  sourceWatermark: string | null; freshness: string; smallCellThreshold: number }
type TKey = Parameters<ReturnType<typeof useSession>['t']>[0];
const SLICE_SPEC = { from: isoMonth, to: isoMonth, area: registerCode };

export function MalariaReports() {
  const { t, lang, profile } = useSession();
  const report = useLoad(() => api<MalariaReport>('GET', `${M}/report`));
  const [f, set] = useUrlFilters(SLICE_SPEC);
  const months = useMemo(() => lastMonths(36, profile.timezone), [profile.timezone]);
  const { from, to } = period(f.from, f.to, months);
  const query = writeFilters(SLICE_SPEC, { from, to, area: f.area }).toString();
  const slice = useLoad(() => api<MalariaSlice>('GET', `${M}/report/explore?${query}`), [query]);
  return (
    <Page areaKey="programmesMalaria" kind="reports" title={t('reportsTitle', { area: t('nav.programmesMalaria') })}>
      <ReportExport path={`${M}/report/export?${query}`} filename="malaria-report.csv" />
      <Section title={t('malx.title')}>
        <div className="filter-bar">
          <Field label={t('dashx.from')}>{(id) => <select id={id} value={from} onChange={(e) => set({ from: e.target.value, to: e.target.value > to ? e.target.value : to })}>{months.map((m) => <option key={m} value={m}>{monthName(m, lang, 'long')}</option>)}</select>}</Field>
          <Field label={t('dashx.to')}>{(id) => <select id={id} value={to} onChange={(e) => set({ to: e.target.value, from: e.target.value < from ? e.target.value : from })}>{months.map((m) => <option key={m} value={m}>{monthName(m, lang, 'long')}</option>)}</select>}</Field>
          <Field label={t('dashx.region')}>{(id) => <select id={id} value={slice.data?.path?.[0]?.code ?? ''} disabled={!slice.data?.regions?.length} onChange={(e) => set({ area: e.target.value })}><option value="">{t('dashx.nation')}</option>{(slice.data?.regions ?? []).map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}</select>}</Field>
        </div>
        {(f.from || f.to || f.area) && <p><button type="button" className="btn small" onClick={() => set({ from: '', to: '', area: '' })}>{t('dashx.reset')}</button></p>}
        <Async load={slice}>{(x) => <SliceView x={x} toArea={(code) => ({ search: `?${writeFilters(SLICE_SPEC, { ...f, area: code }).toString()}` })} />}</Async>
      </Section>
      <Async load={report}>{(r) => (
        <Section title={t('malRepTitle')}>
          <p className="muted">{t('malx.allTime')}</p>
          <Table caption={t('malRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.cells ?? []).map((c) => [t(CELL_LABELS[c.indicator as keyof typeof CELL_LABELS] ?? 'what'), c.suppressed ? t('ncdRepWithheld') : String(c.value)]),
            [t('malRepCoverage'), r.interventionCoveragePercent ? decimalText(r.interventionCoveragePercent, lang) : t('repNoData')]]} />
          {(r.cells ?? []).some((c) => c.suppressed) && <p className="muted">{t('moRepSuppressed')}</p>}
        </Section>)}</Async>
    </Page>
  );
}

function SliceView({ x, toArea }: { x: MalariaSlice; toArea: (code: string) => { search: string } }) {
  const { t, lang } = useSession();
  if (!x.total) return null;
  const cell = (c: RCell) => (c.status === 'OK' ? (c.value ?? 0).toLocaleString(loc(lang)) : <span className="muted">{t(`dashs.${c.status}` as TKey)}</span>); // never a zero for something missing or withheld
  const rate = (i: Incidence) => (i.per1000 !== null ? i.per1000.toLocaleString(loc(lang), { minimumFractionDigits: 2, maximumFractionDigits: 2 }) : <span className="muted">{t((i.status === 'NO_DENOMINATOR' || i.status === 'MIXED_VERSIONS' ? `malx.${i.status}` : `dashs.${i.status}`) as TKey)}</span>);
  const names = x.measures.map((m) => t(`malx.${m}` as TKey));
  const numeric = names.map((_, i) => i + 1);
  const place = x.area?.name ?? t('dashx.nation');
  const c = x.completeness;
  const i = x.incidence;
  return (<>
    {x.path.length > 0 && <nav aria-label={t('dashx.path')} className="place-path"><ol>
      <li><Link to={toArea('')}>{t('dashx.nation')}</Link></li>
      {x.path.map((a, n) => <li key={a.code}>{n === x.path.length - 1 ? <span aria-current="location">{a.name}</span> : <Link to={toArea(a.code)}>{a.name}</Link>}</li>)}
    </ol></nav>}
    <dl className="facts">
      <dt>{t('malx.incidence')}</dt><dd>{rate(i)}</dd>
      <dt>{t('malx.population')}</dt><dd>{i.population !== null ? t('malx.populationValue', { n: i.population.toLocaleString(loc(lang)), year: String(i.year), source: i.source ?? '', version: (i.versionId ?? '').slice(0, 8) }) : t('malx.noPopulation')}{i.kind === 'PROJECTION' ? ` ${t('malx.projection')}` : ''}</dd>
      <dt>{t('malx.completeness')}</dt><dd>{c.percent === null ? t('malx.noneExpected') : t('malx.completenessValue', { p: decimalText(c.percent, lang), got: c.received.toLocaleString(loc(lang)), due: c.expected.toLocaleString(loc(lang)) })}</dd>
      <dt>{t('malx.facilities')}</dt><dd>{t('malx.facilitiesValue', { n: c.reportingFacilities.toLocaleString(loc(lang)), all: c.facilities.toLocaleString(loc(lang)) })}</dd>
      {!x.area && <><dt>{t('malx.undated')}</dt><dd>{cell(x.undated)}</dd></>}
      <dt>{t('malx.received')}</dt><dd>{x.sourceWatermark ? when(x.sourceWatermark, lang) : t('repNoData')}{x.freshness === 'STALE' ? ` · ${t('malx.stale')}` : ''}</dd>
      <dt>{t('malx.definitions')}</dt><dd>{x.definitions.length ? x.definitions.map((d) => `${d.conditionCode} · ${d.codeSystem} ${d.codeVersion} · v${d.version}`).join('; ') : t('repNoData')}</dd>
    </dl>
    {x.trend.length > 1 && <><h3>{t('dashx.trends')}</h3><div className="trend-grid">{x.measures.map((m, k) => <Trend key={m} name={names[k]} trend={x.trend.map((p) => ({ month: p.month, value: p.cells[k]?.value ?? null, status: p.cells[k]?.status ?? 'NO_DATA' }))} />)}</div></>}
    <h3>{t('dashx.places')}</h3>
    <div className="place-table"><Table caption={t('dashx.places')} head={[t('dashx.place'), ...names, t('malx.incidence')]} numeric={[...numeric, names.length + 1]} rows={[
      [<strong key="t">{place} · {t('dashx.total')}</strong>, ...x.total.map(cell), rate(i)],
      ...x.rows.map((r) => [r.kind === 'AREA' && r.code ? <Link key={r.code} to={toArea(r.code)} aria-label={t('dashx.openPlace', { name: r.name ?? r.code })}>{r.name}</Link> : (r.name ?? t('dashx.unplaced')), ...r.cells.map(cell), rate(r.incidence)])]} /></div>
    <p className="muted">{t('malx.overdueNote', { n: String(x.followUpDays) })}</p>
    <h3>{t('malx.ageSex')}</h3>
    {!x.ageSexAllowed ? <p className="muted">{t('malx.ageSexOff')}</p> : (<>
      <p className="muted">{t('malx.ageSexNote')}</p>
      {([['malx.age', x.ages], ['malx.sex', x.sexes]] as const).map(([k, groups]) => (
        <div key={k} className="place-table"><Table caption={t(k)} head={[t(k), ...names]} numeric={numeric} rows={groups.map((g) => [t(`malx.g.${g.group}` as TKey), ...g.cells.map(cell)])} /></div>))}
    </>)}
    <details className="trend-numbers"><summary>{t('dashx.numbers')}</summary>
      <div className="place-table"><Table caption={t('dashx.trends')} head={[t('dashx.month'), ...names]} numeric={numeric} rows={x.trend.map((m) => [monthName(m.month, lang), ...m.cells.map(cell)])} /></div>
    </details>
    <Notice kind="info" role="note">{t('dashx.note', { n: String(x.smallCellThreshold) })} {t('malx.noPositivity')}</Notice>
    <p className="muted pg-note">{t('malRepSource')} {t('malx.periodNote')}</p>
  </>);
}
