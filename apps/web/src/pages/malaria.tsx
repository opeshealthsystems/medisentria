import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';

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

export function MalariaWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const link = useAction();
  const key = useRequestKey();
  const [pick, setPick] = useState('');
  const filters = useListFilters(OUTCOMES);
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
      {can('programmes.malaria.link') && (
        <Section title={t('malLink')}>
          <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('malNoneEligible')}</p> : (
            <Form busy={link.busy} submitLabel={t('malLink')} onSubmit={submit}>
              <Field label={t('malEpisode')}>{(id) => (
                <select id={id} value={pick} onChange={(e) => setPick(e.target.value)} required>
                  <option value="">—</option>
                  {rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{e.conditionCode} · {e.patientLink}</option>)}
                </select>)}</Field>
            </Form>)}</Async>
          {link.status}
        </Section>
      )}
      <Section title={t('malList')}>
        <ListFilters filters={filters} statusLabel={t('malOutcome')} statusText={(s) => (s === 'NONE' ? t('malNoOutcome') : label(STATE_LABELS, s, lang))} searchLabel={t('lfSearchPerson')} dateHint={t('lfDateOpened')} />
        <Async load={records}>{(rows) => rows.length === 0 && filters.active ? <p className="muted">{t('filterNoMatch')}</p> : (
          <Table paged caption={t('malList')} head={[t('sigCondition'), t('malStill'), t('malOutcome'), t('actions')]}
            rows={rows.map((r) => [r.patientLink, r.stillConfirmed ? t('malStillYes') : t('malStillNo'), r.latestOutcome ? label(STATE_LABELS, r.latestOutcome, lang) : t('malNoOutcome'),
              <Link key={r.recordId} className="btn small" to={paths.record('programmesMalaria', r.recordId)}>{t('openRecord')}</Link>])} />
        )}</Async>
        <Pager list={records} count={records.data?.length ?? 0} />
      </Section>
      <DefinitionSection definitions={definitions} />
    </Page>
  );
}

function DefinitionSection({ definitions }: { definitions: PagedList<Definition> }) {
  const { t, can } = useSession();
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
  return (
    <Section title={t('malDefs')}>
      <p className="muted">{t('malDefHelp')}</p>
      {can('programmes.malaria.definitions.propose') && (
        <Async load={policies}>{(rows) => (
          <Form busy={propose.busy} submitLabel={t('malPropose')} onSubmit={submit}>
            <Field label={t('malPolicy')}>{(id) => (
              <select id={id} value={policy} onChange={(e) => setPolicy(e.target.value)} required>
                <option value="">—</option>
                {rows.filter((p) => p.state === 'APPROVED').map((p) => <option key={p.policyId} value={p.policyId}>{p.diseaseCode} · {p.codeSystem} {p.codeVersion}</option>)}
              </select>)}</Field>
          </Form>)}</Async>
      )}
      {propose.status}
      {can('programmes.malaria.definitions.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={definitions}>{(rows) => (
        <Table paged caption={t('malDefs')} head={[t('polCondition'), t('polVersion'), t('status'), t('actions')]}
          rows={rows.map((d) => [d.conditionCode, `${d.codeSystem} ${d.codeVersion}`, <Badge key="b" state={d.state} />,
            d.state === 'PROPOSED' && can('programmes.malaria.definitions.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async><Pager list={definitions} count={definitions.data?.length ?? 0} />
      {decide.status}
    </Section>
  );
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
    <Page areaKey="programmesMalaria" kind="record" title={t('recordTitle', { area: t('nav.programmesMalaria') })} recordLabel={v?.patientLink}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.patientLink}>
          <dl className="facts">
            <dt>{t('malStill')}</dt><dd>{v.stillConfirmed ? t('malStillYes') : t('malStillNo')}{v.caseClassification ? ` · ${label(STATE_LABELS, v.caseClassification, lang)}` : ''}</dd>
            <dt>{t('polVersion')}</dt><dd>{v.policyVersion}</dd>
            <dt>{t('malEpisode')}</dt><dd>{can('surveillance.overview.read') ? <Link to={paths.record('surveillanceOverview', v.episodeId)}>{v.episodeId}</Link> : v.episodeId}</dd>
            <dt>{t('malOutcome')}</dt><dd>{v.latestOutcome ? label(STATE_LABELS, v.latestOutcome, lang) : t('malNoOutcome')}</dd>
            <dt>{t('malPossible')}</dt><dd>{(v.possibleRecurrences ?? []).length === 0 ? '—' : (v.possibleRecurrences ?? []).map((x) => <Link key={x} to={paths.record('programmesMalaria', x)}>{x.slice(0, 8)} </Link>)}</dd>
          </dl>
        </Section>
        <Section title={t('malEvidence')}>
          <p className="muted">{t('malNoDose')}</p>
          {(v.evidence ?? []).length === 0 ? <p className="muted">{t('malNoEvidence')}</p> : (
            <Table caption={t('malEvidence')} head={[t('malKind'), t('malRef'), t('malResult'), t('malDate')]}
              rows={(v.evidence ?? []).map((e) => [label(STATE_LABELS, e.kind, lang), e.evidenceRef, label(STATE_LABELS, e.resultCode, lang), when(e.occurredOn, lang)])} />)}
          {can('programmes.malaria.link') && (
            <Form busy={add.busy} submitLabel={t('malAdd')} onSubmit={submitEvidence}>
              <Field label={t('malKind')}>{(fid) => <select id={fid} value={f.kind} onChange={(e) => setKind(e.target.value)}>{KINDS.map((k) => <option key={k} value={k}>{label(STATE_LABELS, k, lang)}</option>)}</select>}</Field>
              <Field label={t('malRef')}>{(fid) => <input id={fid} value={f.evidenceRef} onChange={(e) => setF({ ...f, evidenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('malResult')}>{(fid) => results
                ? <select id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })}>{results.map((x) => <option key={x} value={x}>{label(STATE_LABELS, x, lang)}</option>)}</select>
                : <input id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('malDate')}>{(fid) => <input id={fid} type="datetime-local" value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
            </Form>)}
          {add.status}
        </Section>
        <Section title={t('malReviews')}>
          {(v.reconciliations ?? []).length > 0 && <Table caption={t('malReviews')} head={[t('malDecision'), t('sigReason')]} rows={(v.reconciliations ?? []).map((x) => [label(STATE_LABELS, x.decision, lang), x.reasonCode])} />}
          {can('programmes.malaria.reconcile') && (
            <Form busy={review.busy} submitLabel={t('malReconcileDo')} onSubmit={submitReview}>
              <Field label={t('malDecision')}>{(fid) => <select id={fid} value={r.decision} onChange={(e) => setR({ ...r, decision: e.target.value })}>{['RECURRENCE', 'NEW_ILLNESS', 'FOLLOW_UP_DONE'].map((k) => <option key={k} value={k}>{label(STATE_LABELS, k, lang)}</option>)}</select>}</Field>
              <Field label={t('malRelated')}>{(fid) => <select id={fid} value={r.relatedRecordId} onChange={(e) => setR({ ...r, relatedRecordId: e.target.value })}><option value="">—</option>{(v.possibleRecurrences ?? []).map((x) => <option key={x} value={x}>{x.slice(0, 8)}</option>)}</select>}</Field>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={r.reasonCode} onChange={(e) => setR({ ...r, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>)}
          {review.status}
        </Section>
      </>)}
    </Page>
  );
}

export function MalariaReports() {
  const { t } = useSession();
  const report = useLoad(() => api<MalariaReport>('GET', `${M}/report`));
  return (
    <Page areaKey="programmesMalaria" kind="reports" title={t('reportsTitle', { area: t('nav.programmesMalaria') })}>
      <p className="muted">{t('malRepSource')}</p>
      <ReportExport path={`${M}/report/export`} filename="malaria-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('malRepTitle')}>
          <Table caption={t('malRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.cells ?? []).map((c) => [t(CELL_LABELS[c.indicator as keyof typeof CELL_LABELS] ?? 'what'), c.suppressed ? t('ncdRepWithheld') : String(c.value)]),
            [t('malRepCoverage'), r.interventionCoveragePercent ?? t('repNoData')]]} />
          {(r.cells ?? []).some((c) => c.suppressed) && <p className="muted">{t('moRepSuppressed')}</p>}
        </Section>)}</Async>
    </Page>
  );
}
