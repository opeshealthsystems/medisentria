import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { KpiCard, Async, EmptyState, Pager, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { dayOf, who } from '../names';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { EvidencePanel, EvidenceReviewSection, LaboratoryLinkSection, SuggestionSection } from './caseEvidence';
import { OneHealthAlerts, OneHealthRules } from './oneHealthAlerts';
import { ReportExport } from '../components/ReportExport';
import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { CaseMessageSection, FollowUpPanel } from './caseMessages';
import { CorrectionPanel, CorrectionSection } from './notificationCorrections';
import { reasonText } from '../codes';
import { NotificationIntake } from './notificationIntake';
import { conditionText, loc, refText, today } from '../format';
import { Trend, type TrendPoint } from '../components/Trend';

interface Signal { signalId: string; evidenceRef: string; sourceVersion: string; patientLink: string; codeSystem: string; codeVersion: string; conditionCode: string; eventTime: string;
  state: string; classification: string | null; reasonCode: string | null; ingestedBy: string; ingestedAt: string; notificationId: string | null; notificationState: string | null; episodeId: string | null }
interface Episode { episodeId: string; patientLink: string; codeSystem?: string; codeVersion?: string; conditionCode: string; signalIds: string[]; derivedClassification: string | null; correctedClassification: string | null; correctionReason: string | null; effectiveClassification: string | null; episodeStart?: string | null; ruleVersions?: number[] }
interface PersonCheck { status: string; writtenDifferently: { signalId: string; conditionCode: string; eventTime: string; episodeId: string | null }[]; sameEpisodeAdvised: boolean }
interface EpisodeReport { episodesByEffectiveClassification: Record<string, number>; episodesWithoutActiveSignals: number; corrected: number }
interface Policy { policyId: string; episodeWindowDays: number; codeSystem: string; codeVersion: string; diseaseCode: string; notifyWithinHours: number; legalBasis: string; proposedBy: string; state: string; definitionVersion: number; criteria: string | null; effective: boolean }
interface Notification { notificationId: string; signalId: string; recipientRef: string; legalBasis: string; deadline: string; version: number; state: string; route: string | null; receiptRef: string | null; overdue: boolean; facilityEligible?: boolean; sendingConfigured?: boolean; delivery?: Delivery | null }
interface Delivery { state: string; attempts: number; maxAttempts: number; nextAttemptAt: string | null; reason: string | null; authorityReason: string | null }
interface RunResult { attempted: number; delivered: number; held: number; refused: number; unanswered: number; stillWaiting: number }
interface Report { signalsPendingClassification: number; quarantined: number; classified: number; averageIngestionLatencyMinutes: number | null;
  notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }

const S = '/surveillance';
const SIGNAL_STATES = ['CANDIDATE', 'QUARANTINED', 'CLASSIFIED', 'SUSPECTED', 'PROBABLE', 'CONFIRMED', 'RETRACTED'] as const;
const NOTICE_STATES = ['DRAFT', 'SENT', 'ACKNOWLEDGED', 'ESCALATED', 'WITHDRAWN', 'OVERDUE'] as const;
const DELIVERY_FILTERS = ['WAITING_TO_SEND', 'NOT_DELIVERED'];
const ALL_NOTICE_FILTERS = [...NOTICE_STATES, ...DELIVERY_FILTERS];
const EPISODE_CLASSES = ['SUSPECTED', 'PROBABLE', 'CONFIRMED', 'NONE'] as const;
const CLASSES = ['SUSPECTED', 'PROBABLE', 'CONFIRMED'];
const stateTone = (s: string) => (['CLASSIFIED', 'ACKNOWLEDGED', 'APPROVED'].includes(s) ? 'success' : ['QUARANTINED', 'ESCALATED', 'REJECTED', 'RETRACTED', 'WITHDRAWN'].includes(s) ? 'danger' : ['SENT', 'CANDIDATE', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));

function Badge({ state }: { state: string }) {
  const { lang } = useSession();
  return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={stateTone(state)} />;
}

// ---------------------------------------------------------------- case signals
/** What a case signal waits for, from its stored state. */
const caseStep = (s: Signal) => (s.state === 'CANDIDATE' ? 'CLASSIFY' : s.state === 'QUARANTINED' ? 'RULE' : s.state === 'CLASSIFIED' && !s.notificationId ? 'PREPARE' : null);
type T = ReturnType<typeof useSession>['t'];
const caseCharts = (r: Report, t: T): Chart[] => [
  { title: t('sv.caseStates'), bars: [{ label: t('repClassified'), value: r.classified, tone: 'ok' }, { label: t('repPending'), value: r.signalsPendingClassification, tone: 'wait' }, { label: t('repQuarantined'), value: r.quarantined, tone: 'act' }] },
  { title: t('sv.noticeStates'), bars: noticeBars(r, t) },
];
const noticeBars = (r: Report, t: T): Chart['bars'] => [{ label: t('repOnTime'), value: r.notificationsAcknowledgedOnTime, tone: 'ok' }, { label: t('repAwaiting'), value: r.notificationsAwaitingReceipt, tone: 'wait' }, { label: t('repOverdue'), value: r.notificationsOverdue, tone: 'act' }, { label: t('repEscalated'), value: r.notificationsEscalated, tone: 'act' }];

export function CasesWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const ingest = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ evidenceRef: '', sourceVersion: 'v1', patientLink: '', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: '', eventTime: '', onsetDate: '' });
  const filters = useListFilters(SIGNAL_STATES);
  const signals = usePagedList<Signal>(`${S}/signals${filters.query}`, 15);
  const policies = usePagedList<Policy>(`${S}/policies`, 25);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const signalId = key.forContent(f);
    const v = await ingest.run(() => api<Signal>('POST', `${S}/signals`, { ...f, signalId, eventTime: new Date(f.eventTime).toISOString(), onsetDate: f.onsetDate || null }));
    if (v) { key.done(); nav(paths.record('surveillanceCases', v.signalId)); }
  };
  return (
    <Page areaKey="surveillanceCases" kind="workspace" title={t('nav.surveillanceCases')} description={t('desc.surveillanceCases')}>
      <ReportTop<Report> areaKey="surveillanceCases" charts={(r) => caseCharts(r, t)} />
      <Section title={t('sigList')}>
        <ListFilters filters={filters} statusLabel={t('sigFilter')} statusText={(s) => (s === 'RETRACTED' ? t('sigDiscarded') : label(STATE_LABELS, s, lang))} searchLabel={t('lfSearchSignals')} dateHint={t('lfDateEvent')} />
        <Async load={signals}>{(rows) => rows.length === 0 ? (filters.active ? <p className="muted">{t('filterNoMatch')}</p> : <EmptyState title={t('sv.emptyCases')}>{t('sv.emptyCasesText')}</EmptyState>) : (
          <Table caption={t('sigList')} head={[t('sigCondition'), t('status'), t('sigEventTime'), t('sigIngested'), t('sv.next'), t('actions')]}
            rows={rows.map((s) => [conditionText(s.conditionCode, lang), <span key="b"><Badge state={s.state} />{s.classification && <> {label(STATE_LABELS, s.classification, lang)}</>}</span>, <When key="w1" at={s.eventTime} />, <When key="w2" at={s.ingestedAt} />, <Step key="n" of={caseStep(s)} />,
              <Link key={s.signalId} className="btn small" to={paths.record('surveillanceCases', s.signalId)}>{t('openRecord')}</Link>])} paged />
        )}</Async>
        <Pager list={signals} count={signals.data?.length ?? 0} />
      </Section>
      {can('surveillance.cases.ingest') && (
        <Entry title={t('sv.newCase')}>
          <Form busy={ingest.busy} submitLabel={t('sigReport')} onSubmit={submit}>
            <Field label={t('sigEvidence')}>{(id) => <input id={id} value={f.evidenceRef} onChange={set('evidenceRef')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('sigSourceVersion')}>{(id) => <input id={id} value={f.sourceVersion} onChange={set('sourceVersion')} required />}</Field>
            <Field label={t('sigPatientLink')}>{(id) => <input id={id} value={f.patientLink} onChange={set('patientLink')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('sigCodeSystem')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
            <Field label={t('sigCodeVersion')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
            <Field label={t('sigCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required />}</Field>
            <Field label={t('sigEventTime')}>{(id) => <input id={id} type="datetime-local" value={f.eventTime} onChange={set('eventTime')} required />}</Field>
            <Field label={t('sigOnset')}>{(id) => <input id={id} type="date" max={today()} value={f.onsetDate} onChange={set('onsetDate')} />}</Field>
          </Form>
          {ingest.status}
        </Entry>
      )}
      {can('surveillance.cases.read') && <><CaseMessageSection /><SuggestionSection /><EvidenceReviewSection /></>}
      {can('surveillance.one-health.alerts.read') && <OneHealthAlerts />}
      <PolicySection policies={policies} />
      <LaboratoryLinkSection />
      <OneHealthRules />
    </Page>
  );
}

function PolicySection({ policies }: { policies: PagedList<Policy> }) {
  const { t, lang, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: '', notifyWithinHours: '24', legalBasis: '', episodeWindowDays: '21', criteria: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const policyId = key.forContent(f);
    const v = await propose.run(() => api<Policy>('POST', `${S}/policies`, { ...f, policyId, notifyWithinHours: Number(f.notifyWithinHours), episodeWindowDays: Number(f.episodeWindowDays) }));
    if (v) { key.done(); policies.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Policy>('POST', `${S}/policies/${id}/decision`, { decision, approvalRef: approval })); if (r) policies.reload(); };
  return (
    <>
    <Section title={t('polTitle')}>
      {can('surveillance.cases.policies.decide') && (policies.data ?? []).some((p) => p.state === 'PROPOSED') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={policies}>{(rows) => (
        <Table paged caption={t('polTitle')} head={[t('polCondition'), t('polVersion'), t('polRuleVersion'), t('polCriteria'), t('polHours'), t('polLegal'), t('status'), ...(can('surveillance.cases.policies.decide') ? [t('actions')] : [])]}
          rows={rows.map((p) => [conditionText(p.diseaseCode, lang), `${p.codeSystem} ${p.codeVersion}`,
            <span key="v">{`v${p.definitionVersion}`}{p.effective ? <> <strong>{t('polInForce')}</strong></> : p.state === 'APPROVED' ? <span className="muted"> {t('polSuperseded')}</span> : null}</span>,
            p.criteria ?? '', String(p.notifyWithinHours), <Clip key="l">{refText(p.legalBasis)}</Clip>, <Badge key="b" state={p.state} />,
            p.state === 'PROPOSED' && can('surveillance.cases.policies.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.policyId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.policyId, 'REJECT')}>{t('reject')}</button></span> : ''].slice(0, can('surveillance.cases.policies.decide') ? undefined : -1))} />
      )}</Async><Pager list={policies} count={policies.data?.length ?? 0} />
      {decide.status}
      <p className="muted">{t('polHelp')}</p>
    </Section>
    {can('surveillance.cases.policies.propose') && <Entry title={t('sv.newRule')}><Form busy={propose.busy} submitLabel={t('polPropose')} onSubmit={submit}>
          <Field label={t('polSystem')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
          <Field label={t('polVersion')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
          <Field label={t('polCondition')}>{(id) => <input id={id} value={f.diseaseCode} onChange={set('diseaseCode')} required />}</Field>
          <Field label={t('polHours')}>{(id) => <input id={id} type="number" min={1} max={720} value={f.notifyWithinHours} onChange={set('notifyWithinHours')} required />}</Field>
          <Field label={t('polLegal')}>{(id) => <input id={id} value={f.legalBasis} onChange={set('legalBasis')} required />}</Field>
          <Field label={t('polWindow')}>{(id) => <input id={id} type="number" min={1} max={365} value={f.episodeWindowDays} onChange={set('episodeWindowDays')} required />}</Field>
          <Field label={t('polCriteria')}>{(id) => <textarea id={id} maxLength={2000} rows={3} value={f.criteria} onChange={set('criteria')} required />}</Field>
        </Form>{propose.status}</Entry>}
    </>
  );
}

/** Episodes have their own register and detail under the surveillance overview: /surveillance/overview/records/<episode id>. */
export const episodePath = (episodeId: string) => paths.record('surveillanceOverview', episodeId);

export function CasesRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const sig = useLoad(() => api<Signal>('GET', `${S}/signals/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const key = useRequestKey();
  const [current, setCurrent] = useState<Signal | null>(null);
  const [cls, setCls] = useState('PROBABLE');
  const [reason, setReason] = useState('SOURCE_RETRACTED');
  const [recipient, setRecipient] = useState('');
  const v = current ?? sig.data;
  const person = useLoad(() => api<PersonCheck>('GET', `${S}/signals/${encodeURIComponent(id ?? '')}/person`), [id]);
  const run = async (path: string, body?: unknown) => { const r = await step.run(() => api<Signal>('POST', `${S}/signals/${encodeURIComponent(id ?? '')}/${path}`, body ?? {})); if (r) setCurrent(r); };
  const prepare = async () => {
    const notificationId = key.forContent({ id, recipient });
    const r = await step.run(() => api<Notification>('POST', `${S}/notifications`, { notificationId, signalId: id, recipientRef: recipient }));
    if (r) { key.done(); nav(paths.record('surveillanceNotifications', r.notificationId)); }
  };
  return (
    <Page areaKey="surveillanceCases" kind="record" title={t('recordTitle', { area: t('nav.surveillanceCases') })} recordLabel={v ? conditionText(v.conditionCode, lang) : undefined}>
      <Async load={sig}>{() => null}</Async>
      {v && (
        <Section title={conditionText(v.conditionCode, lang)}>
          <dl className="facts sb-facts">
            <div><dt>{t('status')}</dt><dd><Badge state={v.state} /></dd></div>
            <div><dt>{t('sigClassification')}</dt><dd>{v.classification ? label(STATE_LABELS, v.classification, lang) : '—'}</dd></div>
            <div><dt>{t('sigCodeSystem')}</dt><dd>{v.codeSystem} {v.codeVersion}</dd></div>
            <div><dt>{t('sigEventTime')}</dt><dd>{when(v.eventTime, lang)}</dd></div><div><dt>{t('sigIngested')}</dt><dd>{when(v.ingestedAt, lang)} · {who(v.ingestedBy)}</dd></div>
            <div><dt>{t('sigEvidence')}</dt><dd><Clip>{`${v.evidenceRef} (${v.sourceVersion})`}</Clip></dd></div>
            <div><dt>{t('sigPatientLink')}</dt><dd><Clip>{v.patientLink}</Clip></dd></div>
            <div><dt>{t('perCheck')}</dt><dd>{person.data ? t(`per.${person.data.status}` as Parameters<typeof t>[0]) : person.error ? t('perUnknown') : '…'}</dd></div>
          </dl>
          {(person.data?.writtenDifferently ?? []).length > 0 && (
            <Notice kind={person.data?.sameEpisodeAdvised ? 'warning' : 'info'} role="status">{t(person.data?.sameEpisodeAdvised ? 'perSameEpisode' : 'perOther')}{' '}
              {(person.data?.writtenDifferently ?? []).map((r) => <Link key={r.signalId} className="btn small" to={paths.record('surveillanceCases', r.signalId)}>{conditionText(r.conditionCode, lang)} · {when(r.eventTime, lang)}</Link>)}</Notice>)}
          {v.state === 'QUARANTINED' && <Notice kind="info" role="status">{t('sigQuarantineNote')}</Notice>}
          <div className="row-actions" aria-live="polite">
            {v.state === 'QUARANTINED' && can('surveillance.cases.ingest') && <button className="btn small" disabled={step.busy} onClick={() => run('reevaluation')}>{t('sigReevaluate')}</button>}
            {v.state === 'CANDIDATE' && can('surveillance.cases.review') && <>
              <Field label={t('sigClassification')}>{(fid) => <select id={fid} value={cls} onChange={(e) => setCls(e.target.value)}>{CLASSES.map((c) => <option key={c} value={c}>{label(STATE_LABELS, c, lang)}</option>)}</select>}</Field>
              <button className="btn small" disabled={step.busy} onClick={() => run('classification', { classification: cls })}>{t('sigClassify')}</button></>}
          </div>
          {v.state === 'CLASSIFIED' && !v.notificationId && can('surveillance.notifications.send') && (
            <Form busy={step.busy} submitLabel={t('notPrepare')} onSubmit={prepare}>
              <Field label={t('notRecipient')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>)}
          {v.notificationId && <p><Link className="btn small" to={paths.record('surveillanceNotifications', v.notificationId)}>{t('notOpen')}</Link> <Badge state={v.notificationState ?? 'DRAFT'} /></p>}
          {step.status}
          {v.state !== 'RETRACTED' && can('surveillance.cases.review') && <Entry title={t('sv.discard')}><div className="row-actions">
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <button className="btn small" disabled={step.busy || !reason} onClick={() => run('retraction', { reasonCode: reason })}>{t('sigRetract')}</button></div></Entry>}
        </Section>
      )}
      {v && <>
        <EpisodePanel signal={v} onChange={setCurrent} />
        <EvidencePanel key={`${v.signalId}-${v.state}-${v.classification}`} signalId={v.signalId} closed={v.state === 'RETRACTED'} />
        <FollowUpPanel key={`${v.signalId}-${v.state}-${v.classification}-messages`} signalId={v.signalId} closed={v.state === 'RETRACTED'} />
      </>}
    </Page>
  );
}

function EpisodePanel({ signal, onChange }: { signal: Signal; onChange: (s: Signal) => void }) {
  const { t, lang, can } = useSession();
  const act = useAction();
  const key = useRequestKey();
  const ep = useLoad<Episode | null>(() => (signal.episodeId ? api<Episode>('GET', `${S}/episodes/${signal.episodeId}`) : Promise.resolve(null)), [signal.episodeId]);
  const [choices, setChoices] = useState<string[]>([]);
  const [target, setTarget] = useState('');
  const [relation, setRelation] = useState('');
  const [reason, setReason] = useState('LAB_REVIEW');
  const [cls, setCls] = useState('PROBABLE');
  const refresh = async () => { const s = await api<Signal>('GET', `${S}/signals/${signal.signalId}`); onChange(s); ep.reload(); };
  const link = async () => {
    const episodeId = key.forContent({ s: signal.signalId, target, relation });
    const r = await act.run(async () => { try { return await api<Episode>('POST', `${S}/episodes`, { episodeId, signalId: signal.signalId, targetEpisodeId: target || null, ...(relation ? { relation } : {}) }); }
      catch (e) { if (e instanceof ApiError && e.reason === 'AMBIGUOUS_EPISODES') setChoices(await api<string[]>('GET', `${S}/signals/${signal.signalId}/episode-candidates`)); throw e; } });
    if (r) { key.done(); setChoices([]); await refresh(); }
  };
  const split = async () => { const r = await act.run(() => api<Episode>('POST', `${S}/signals/${signal.signalId}/split`, { episodeId: key.forContent({ split: signal.signalId }), reasonCode: reason })); if (r) { key.done(); await refresh(); } };
  const correct = async () => { const r = await act.run(() => api<Episode>('POST', `${S}/episodes/${signal.episodeId}/correction`, { classification: cls, reasonCode: reason })); if (r) ep.reload(); };
  if (signal.state !== 'CLASSIFIED' && !signal.episodeId) return null;
  return (
    <Section title={t('epTitle')}>
      {!signal.episodeId ? <p className="muted">{t('epNone')}</p> : <Async load={ep}>{(e) => !e.signalIds ? <p className="muted">…</p> : (
        <dl className="facts sb-facts">
          <div><dt>{t('epSignals')}</dt><dd>{(e.signalIds ?? []).length}</dd></div>
          <div><dt>{t('epStart')}</dt><dd>{e.episodeStart ? dayOf(e.episodeStart, lang) : t('repNoData')}</dd></div>
          <div><dt>{t('epRuleVersions')}</dt><dd>{e.ruleVersions?.length ? e.ruleVersions.join(', ') : t('repNoData')}</dd></div>
          <div><dt>{t('epDerived')}</dt><dd>{e.derivedClassification ? label(STATE_LABELS, e.derivedClassification, lang) : '—'}</dd></div>
          <div><dt>{t('epEffective')}</dt><dd>{e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData')}{e.correctedClassification ? ` (${t('epCorrected')})` : ''}</dd></div>
        </dl>)}</Async>}
      {can('surveillance.cases.review') && <div className="row-actions" aria-live="polite">
        {!signal.episodeId && signal.state === 'CLASSIFIED' && <>
          {choices.length > 0 && <Field label={t('epChoose')}>{(fid) => <select id={fid} value={target} onChange={(e) => setTarget(e.target.value)}><option value="">—</option>{choices.map((c, i) => <option key={c} value={c}>{t('epCandidate', { n: String(i + 1), ref: c.slice(0, 8) })}</option>)}</select>}</Field>}
          <Field label={t('epRelation')}>{(fid) => <select id={fid} value={relation} onChange={(e) => setRelation(e.target.value)}><option value="">{t('epRelationNone')}</option>{['TRANSFER', 'SAME_CASE'].map((r) => <option key={r} value={r}>{reasonText(r, lang)}</option>)}</select>}</Field>
          <button className="btn small" disabled={act.busy} onClick={link}>{t('epLink')}</button></>}
        {signal.episodeId && <>
          <Field label={t('sigReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
          <button className="btn small" disabled={act.busy || !reason} onClick={split}>{t('epSplit')}</button>
          <Field label={t('epCorrectTo')}>{(fid) => <select id={fid} value={cls} onChange={(e) => setCls(e.target.value)}>{CLASSES.map((c) => <option key={c} value={c}>{label(STATE_LABELS, c, lang)}</option>)}</select>}</Field>
          <button className="btn small" disabled={act.busy || !reason} onClick={correct}>{t('epCorrect')}</button></>}
      </div>}
      {act.status}
    </Section>
  );
}

/** Each counts table is named after its section, so no two tables on a page share one region name. */
function Counts({ keys, title }: { keys: { label: string; value: number | string }[]; title: string }) {
  const { t } = useSession();
  return <Table caption={`${title}: ${t('reportCounts')}`} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={keys.map((k) => [k.label, String(k.value)])} />;
}

export function CasesReports() {
  const { t, lang } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `${S}/report${period.query}`), [period.query]);
  const episodes = useLoad(() => api<EpisodeReport>('GET', `${S}/episode-report${period.query}`), [period.query]);
  return (
    <Page areaKey="surveillanceCases" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceCases') })}>
      <PeriodBar period={period} />
      <Async load={report}>{(r) => (<>
        <Side>{caseCharts(r, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('repSignals')}>
          <Counts title={t('repSignals')} keys={[
            { label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined }, { label: t('repClassified'), value: r.classified },
            { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }]} />
        </Section></>)}</Async>
      <Async load={episodes}>{(r) => (
        <Section title={t('epReport')}>
          <Counts title={t('epReport')} keys={[...Object.entries(r.episodesByEffectiveClassification ?? {}).map(([k, v]) => ({ label: label(STATE_LABELS, k, lang), value: v })),
            { label: t('epNoActive'), value: r.episodesWithoutActiveSignals }, { label: t('epCorrected'), value: r.corrected }]} />
        </Section>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${S}/report/export${period.query}`} filename="surveillance-report.csv" /><ReportExport path={`${S}/episode-report/export${period.query}`} filename="surveillance-episode-report.csv" label="epExportCsv" /></Entry>
      <Foot>{t('sourceNote')}</Foot>
    </Page>
  );
}

// ---------------------------------------------------------------- notifications
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
function DeliveryBadge({ state }: { state: string }) {
  const { t } = useSession();
  return <StatusBadge text={t(`ntd.${state}` as Key)} tone={state === 'DELIVERED' ? 'success' : ['REFUSED', 'FAILED'].includes(state) ? 'danger' : state === 'RETRY' ? 'warning' : 'info'} />;
}

/** Sends what is queued and due, for someone who does not want to wait for the background sender. */
function SendWaiting({ onDone }: { onDone: () => void }) {
  const { t } = useSession();
  const act = useAction();
  const [r, setR] = useState<RunResult | null>(null);
  const go = async () => { const x = await act.run(() => api<RunResult>('POST', `${S}/notification-deliveries`, {})); if (x) { setR(x); onDone(); } };
  return (<><div className="row-actions"><button type="button" className="btn small" disabled={act.busy} onClick={go}>{t('notDirectRun')}</button></div>
    {r && <p role="status">{t('notRunResult', { n: String(r.attempted), ok: String(r.delivered), held: String(r.held), refused: String(r.refused), open: String(r.unanswered), waiting: String(r.stillWaiting) })}</p>}{act.status}</>);
}

export function NotificationsWorkspace() {
  const { t, lang, can } = useSession();
  const filters = useListFilters(ALL_NOTICE_FILTERS);
  const list = usePagedList<Notification>(`${S}/notifications${filters.query}`, 15);
  // Where sending is not set up, the page is exactly the manual one.
  const configured = DELIVERY_FILTERS.includes(filters.v.status) || (list.data ?? []).some((n) => n.sendingConfigured);
  return (
    <Page areaKey="surveillanceNotifications" kind="workspace" title={t('nav.surveillanceNotifications')} description={t(configured ? 'notDirectDescription' : 'desc.surveillanceNotifications')}>
      <ReportTop<Report> areaKey="surveillanceNotifications" charts={(r) => [{ title: t('sv.noticeStates'), bars: noticeBars(r, t) }]} />
      <Section title={t('notList')}>
        {configured && can('surveillance.notifications.send') && <SendWaiting onDone={list.reload} />}
        <ListFilters filters={configured ? filters : { ...filters, statuses: NOTICE_STATES }} statusText={(s) => (s === 'OVERDUE' ? t('notOverdue') : DELIVERY_FILTERS.includes(s) ? t(`ntd.${s}` as Key) : label(STATE_LABELS, s, lang))} searchLabel={t('notRecipient')} dateHint={t('lfDatePrepared')} />
        <Async load={list}>{(rows) => rows.length === 0 ? (filters.active ? <p className="muted">{t('filterNoMatch')}</p> : <EmptyState title={t('sv.emptyNotices')}>{t('sv.emptyNoticesText')}</EmptyState>) : (
          <Table caption={t('notList')} head={[t('notRecipient'), t('status'), t('notDeadline'), t('notReceipt'), t('sv.next'), t('actions')]}
            rows={rows.map((n) => [<Clip key="r">{refText(n.recipientRef)}</Clip>, <span key="s" className="row-actions"><Badge state={n.state} /> {n.overdue && <StatusBadge text={t('notOverdue')} tone="danger" />} {n.delivery && <DeliveryBadge state={n.delivery.state} />}</span>, <When key="w3" at={n.deadline} />, <Clip key="p">{refText(n.receiptRef)}</Clip>, <Step key="n" of={n.state === 'DRAFT' ? 'SEND' : ['SENT', 'ESCALATED'].includes(n.state) && !n.receiptRef ? 'RECEIPT' : null} />,
              <Link key={n.notificationId} className="btn small" to={paths.record('surveillanceNotifications', n.notificationId)}>{t('openRecord')}</Link>])} paged />
        )}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      <CorrectionSection />
      {can('surveillance.notifications.intake') && <NotificationIntake />}
    </Page>
  );
}

export function NotificationsRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const n = useLoad(() => api<Notification>('GET', `${S}/notifications/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [current, setCurrent] = useState<Notification | null>(null);
  const [route, setRoute] = useState('FACILITY');
  const [receipt, setReceipt] = useState('');
  const [reason, setReason] = useState('NO_RECEIPT');
  const v = current ?? n.data;
  const d = v?.delivery ?? null;
  const direct = Boolean(v?.sendingConfigured);
  const openToSend = v?.state === 'DRAFT' && d?.state !== 'SENDING';
  const sendable = v !== null && v !== undefined && direct && ((v.state === 'DRAFT' && !d) || (d !== null && ['REFUSED', 'FAILED'].includes(d.state) && (v.state === 'DRAFT' || (v.route === 'DIRECT' && ['SENT', 'ESCALATED'].includes(v.state)))));
  const signalId = v?.signalId;
  const signal = useLoad(() => (signalId ? api<Signal>('GET', `${S}/signals/${encodeURIComponent(signalId)}`) : Promise.resolve(null)), [signalId]);
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Notification>('POST', `${S}/notifications/${encodeURIComponent(id ?? '')}/${path}`, body)); if (r) setCurrent(r); };
  return (
    <Page areaKey="surveillanceNotifications" kind="record" title={t('recordTitle', { area: t('nav.surveillanceNotifications') })} recordLabel={v ? refText(v.recipientRef) : undefined}>
      <Async load={n}>{() => null}</Async>
      {v?.facilityEligible === false && <Notice kind="warning">{t('notFacilityUnverified')}</Notice>}
      {v && (
        <Section title={refText(v.recipientRef)}>
          <dl className="facts sb-facts">
            <div><dt>{t('status')}</dt><dd><Badge state={v.state} /> {v.overdue && <StatusBadge text={t('notOverdue')} tone="danger" />}</dd></div>
            <div><dt>{t('sigCondition')}</dt><dd>{signal.data ? <span title={`${signal.data.codeSystem} ${signal.data.codeVersion}`}>{conditionText(signal.data.conditionCode, lang)}</span> : '—'}</dd></div><div><dt>{t('notVersion')}</dt><dd>{v.version}</dd></div>
            <div><dt>{t('notDeadline')}</dt><dd>{when(v.deadline, lang)}</dd></div><div><dt>{t('polLegal')}</dt><dd>{refText(v.legalBasis)}</dd></div>
            <div><dt>{t('notRoute')}</dt><dd>{v.route ? label(STATE_LABELS, v.route, lang) : '—'}</dd></div>
            <div><dt>{t('notReceipt')}</dt><dd>{v.receiptRef ? <Clip>{refText(v.receiptRef)}</Clip> : t('notNoReceipt')}</dd></div>
          </dl>
          {!v.receiptRef && ['DRAFT', 'SENT', 'ESCALATED'].includes(v.state) && <Notice kind={direct ? 'info' : 'warning'}>{t(direct ? 'notDirectHelp' : 'notNotTransmitted')}</Notice>}
          {v.state === 'SENT' && !v.receiptRef && <Notice kind="info" role="status">{t('notSentNotDone')}</Notice>}
          {d && <><h3>{t('notDeliveryTitle')}</h3><dl className="facts sb-facts">
            <div><dt>{t('status')}</dt><dd><DeliveryBadge state={d.state} /></dd></div>
            <div><dt>{t('notAttempts')}</dt><dd>{t('notAttemptsOf', { n: String(d.attempts), max: String(d.maxAttempts) })}</dd></div>
            {d.nextAttemptAt && <><div><dt>{t(d.state === 'HELD' ? 'notHeldCheck' : 'notNextAttempt')}</dt><dd>{when(d.nextAttemptAt, lang)}</dd></div></>}
            {d.reason && <><div><dt>{t('notWhy')}</dt><dd>{reasonText(d.reason, lang)}</dd></div></>}
            {d.authorityReason && <><div><dt>{t('notAuthorityReason')}</dt><dd>{reasonText(d.authorityReason, lang)}</dd></div></>}
          </dl></>}
          {can('surveillance.notifications.send') && sendable && <div className="row-actions"><button className="btn small primary" disabled={step.busy} onClick={() => run('dispatch', { route: 'DIRECT' })}>{t(d ? 'notDirectAgain' : 'notDirectSend')}</button></div>}
          {can('surveillance.notifications.send') && direct && d && ['QUEUED', 'RETRY', 'HELD'].includes(d.state) && <SendWaiting onDone={() => { setCurrent(null); n.reload(); }} />}
          {can('surveillance.notifications.send') && direct && openToSend && <p className="muted">{t('notByHand')}</p>}
          <div className="row-actions" aria-live="polite">
            {openToSend && can('surveillance.notifications.send') && <>
              <Field label={t('notRoute')}>{(fid) => <select id={fid} value={route} onChange={(e) => setRoute(e.target.value)}>{['FACILITY', 'OHN'].map((r) => <option key={r} value={r}>{label(STATE_LABELS, r, lang)}</option>)}</select>}</Field>
              <button className="btn small" disabled={step.busy} onClick={() => run('dispatch', { route })}>{t('notSend')}</button></>}
            {['SENT', 'ESCALATED'].includes(v.state) && can('surveillance.notifications.receipt') && <>
              <Field label={t('notReceipt')}>{(fid) => <input id={fid} value={receipt} onChange={(e) => setReceipt(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <button className="btn small" disabled={step.busy || !receipt} onClick={() => run('receipt', { receiptRef: receipt })}>{t('notRecordReceipt')}</button></>}
            {v.state === 'SENT' && v.overdue && can('surveillance.notifications.receipt') && <>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <button className="btn small" disabled={step.busy || !reason} onClick={() => run('escalation', { reasonCode: reason })}>{t('notEscalate')}</button></>}
          </div>
          {step.status}
        </Section>
      )}
      {v && <p><Link className="btn small" to={paths.record('surveillanceCases', v.signalId)}>{t('sigOpen')}</Link></p>}
      {v && <CorrectionPanel notificationId={v.notificationId} />}
    </Page>
  );
}

export function NotificationsReports() {
  const { t } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `${S}/report${period.query}`), [period.query]);
  return (
    <Page areaKey="surveillanceNotifications" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceNotifications') })}>
      <PeriodBar period={period} />
      <Async load={report}>{(r) => (<>
        <Side><BarChart chart={{ title: t('sv.noticeStates'), bars: noticeBars(r, t) }} />
        <Section title={t('repNotifications')}>
          <Counts title={t('repNotifications')} keys={[
            { label: t('repOnTime'), value: r.notificationsAcknowledgedOnTime }, { label: t('repAwaiting'), value: r.notificationsAwaitingReceipt },
            { label: t('repOverdue'), value: r.notificationsOverdue }, { label: t('repEscalated'), value: r.notificationsEscalated }]} />
        </Section></Side></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${S}/report/export${period.query}`} filename="surveillance-report.csv" /></Entry>
      <Foot>{t('sourceNote')}</Foot>
    </Page>
  );
}

// ---------------------------------------------------------------- episode register and detail
/** Episode views need a tenant-wide surveillance grant. A facility-scoped reader is refused (403): hide the section rather than show an error. */
const DENIED = 'DENIED' as const;
const tenantWideOnly = <T,>(p: Promise<T>): Promise<T | typeof DENIED> => p.catch((e) => { if (e instanceof ApiError && e.status === 403) return DENIED; throw e; });
function EpisodeRegister() {
  const { t, lang } = useSession();
  const filters = useListFilters(EPISODE_CLASSES);
  const list = usePagedList<Episode>(`${S}/episodes${filters.query}`, 10);
  if (list.denied) return null; // facility-scoped readers do not see the tenant-wide register
  return (
    <Section title={t('epRegister')}>
      <ListFilters filters={filters} statusLabel={t('epFilterClass')} statusText={(s) => (s === 'NONE' ? t('repNoData') : label(STATE_LABELS, s, lang))} searchLabel={t('epFilterSearch')} dateHint={t('lfDateOpened')} />
      <Async load={list}>{(shown) => {
        return shown.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'none')}</p> : (
          <Table paged caption={t('epRegister')} head={[t('epCondition'), t('epPatient'), t('epSignals'), t('epEffective'), t('actions')]} numeric={[2]}
            rows={shown.map((e) => [conditionText(e.conditionCode, lang), <Clip key="p">{e.patientLink}</Clip>, String((e.signalIds ?? []).length),
              <span key="c">{e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData')}{e.correctedClassification ? ` (${t('epCorrected')})` : ''}</span>,
              <Link key={e.episodeId} className="btn small" to={episodePath(e.episodeId)}>{t('epOpen')}</Link>])} />);
      }}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}

function EpisodeDetail({ id }: { id: string }) {
  const { t, lang } = useSession();
  const ep = useLoad(() => api<Episode>('GET', `${S}/episodes/${encodeURIComponent(id)}`).catch((e) => {
    if (e instanceof ApiError && (e.status === 403 || e.status === 404)) return DENIED; throw e; }), [id]);
  return (
    <Async load={ep}>{(e) => e === DENIED ? null : (
      <Section title={`${t('epTitle')} · ${conditionText(e.conditionCode, lang)}`}>
        <dl className="facts sb-facts">
          <div><dt>{t('epCondition')}</dt><dd title={`${e.codeSystem ?? ''} ${e.codeVersion ?? ''}`.trim() || undefined}>{conditionText(e.conditionCode, lang)}</dd></div>
          <div><dt>{t('epPatient')}</dt><dd><Clip>{e.patientLink}</Clip></dd></div>
          <div><dt>{t('epDerived')}</dt><dd>{e.derivedClassification ? label(STATE_LABELS, e.derivedClassification, lang) : '—'}</dd></div>
          <div><dt>{t('epEffective')}</dt><dd>{e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData')}{e.correctedClassification ? ` (${t('epCorrected')})` : ''}</dd></div>
          <div><dt>{t('epStart')}</dt><dd>{e.episodeStart ? dayOf(e.episodeStart, lang) : t('repNoData')}</dd></div>
          <div><dt>{t('epRuleVersions')}</dt><dd>{e.ruleVersions?.length ? e.ruleVersions.join(', ') : t('repNoData')}</dd></div>
          {e.correctionReason && <><div><dt>{t('epCorrectionReason')}</dt><dd>{e.correctionReason}</dd></div></>}
        </dl>
        {(e.signalIds ?? []).length > 0 && <Table caption={t('epSignalList')} head={[t('epSignalList'), t('actions')]}
          rows={(e.signalIds ?? []).map((s, i) => [`${i + 1}`, <Link key={s} className="btn small" to={paths.record('surveillanceCases', s)}>{t('sigOpen')}</Link>])} />}
      </Section>)}</Async>
  );
}

// ---------------------------------------------------------------- recorded evidence (facility-scoped evidence chain)
interface EvidenceRow { episodeId: string; command: { eventId: string; revision: number; codeSystem: string; codeVersion: string; diseaseCode: string; recordedClassification: string; evidenceRef: string; retracted: boolean }; actor: string }
interface EvidenceSnapshot { counts: { codeSystem: string; codeVersion: string; diseaseCode: string; recordedCases: number; recordedConfirmedClassifications: number }[]; evidenceStatus: string }

function EvidenceHistory({ episodeId }: { episodeId: string }) {
  const { t, lang } = useSession();
  const hist = useLoad(() => api<EvidenceRow[]>('GET', `/episodes/${encodeURIComponent(episodeId)}`).catch((e) => {
    if (e instanceof ApiError && e.status === 404) return [] as EvidenceRow[]; throw e; }), [episodeId]);
  return (
    <Section title={t('evTitle')}>
      <Async load={hist}>{(raw) => { const rows = Array.isArray(raw) ? raw : []; return rows.length === 0 ? <p className="muted">{t('evNone')}</p> : (
        <Table caption={t('evTitle')} head={[t('evRevision'), t('epCondition'), t('evClassification'), t('evRetracted'), t('evActor')]} numeric={[0]}
          rows={rows.map((r) => [String(r.command.revision), conditionText(r.command.diseaseCode, lang),
            label(STATE_LABELS, r.command.recordedClassification, lang), r.command.retracted ? t('evRetracted') : '—', who(r.actor)])} />); }}</Async>
      <p className="muted">{t('evHelp')}</p>
    </Section>
  );
}

function EvidenceSnapshotSection() {
  const { t, lang } = useSession();
  const snap = useLoad(() => api<EvidenceSnapshot>('GET', '/snapshot'));
  return (
    <Section title={t('evSnapshot')}>
      <Async load={snap}>{(s) => (<>
        <p>{t('evStatus')}: <StatusBadge text={s.evidenceStatus === 'RECORDED_ROWS_ONLY_LAB_AND_ALERTS_UNVERIFIED' ? t('evRecordedOnly') : s.evidenceStatus} tone={s.evidenceStatus === 'VALID' ? 'success' : 'warning'} /></p>
        <Table caption={t('evSnapshot')} head={[t('epCondition'), t('evCases'), t('evConfirmed')]} numeric={[1, 2]}
          rows={(s.counts ?? []).map((c) => [conditionText(c.diseaseCode, lang), String(c.recordedCases), String(c.recordedConfirmedClassifications)])} />
      </>)}</Async>
      <p className="muted">{t('evHelp')}</p>
    </Section>
  );
}

// ---------------------------------------------------------------- overview
interface WorkItem { kind: 'NOTIFICATION' | 'FACILITY_REPORT'; id: string; facilityRef: string; officialCode: string | null; facilityName?: string | null; recipientRef: string | null; period: string | null; deadline: string; overdue: boolean }
interface Sources { asOf: string; activeFacilities: number; neverSent: number; withReportsOverdue: number; withGaps: number; gaps: { facilityRef: string; officialCode: string | null; facilityName?: string | null; lastSignalAt: string | null; reportsOverdue: number }[] }

/** Open notifications and owed facility reports, nearest deadline first; each opens its own record where the person may read it. */
function DeadlineSection() {
  const { t, lang, can } = useSession();
  const list = usePagedList<WorkItem>(`${S}/work`, 10);
  const open = (w: WorkItem) => {
    if (w.kind === 'NOTIFICATION') return can('surveillance.notifications.read') ? paths.record('surveillanceNotifications', w.id) : null;
    return can('reports.facility-performance.read') ? paths.record('reportsFacilityPerformance', w.id) : null;
  };
  return (
    <Section title={t('ovDeadlines')}>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('ovNoDeadlines')}</p> : (
        <Table caption={t('ovDeadlines')} head={[t('ovWork'), t('ovFacility'), t('notDeadline'), t('actions')]}
          rows={rows.map((w) => { const to = open(w); return [w.kind === 'NOTIFICATION' ? `${t('ovNotification')}: ${refText(w.recipientRef)}` : `${t('ovReport')}: ${w.period ?? ''}`, w.facilityName ?? w.officialCode ?? '—',
            <span key="d">{when(w.deadline, lang)} {w.overdue && <StatusBadge text={t('notOverdue')} tone="danger" />}</span>, to ? <Link key={w.id} className="btn small" to={to}>{t('openRecord')}</Link> : '—']; })} paged />
      )}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}

/** Facilities whose data is missing. No data is said in words, never as zero cases. */
function SourceSection() {
  const { t, lang } = useSession();
  const load = useLoad(() => api<Sources>('GET', `${S}/sources`), []);
  const [more, setMore] = useState(false);
  return (
    <Section title={t('ovSources')}>
      <Async load={load}>{(r) => !Array.isArray(r.gaps) ? <p className="muted">{t('repNoData')}</p> : (<>
        {r.activeFacilities === 0 ? <p className="muted">{t('ovNoFacilities')}</p> : r.withGaps === 0 ? <p className="muted">{t('ovNoGaps')}</p> : <>
          <p><strong>{t('sv.sourcesLine', { n: r.withGaps, all: r.activeFacilities, never: r.neverSent, late: r.withReportsOverdue })}</strong> {t('ovMissingNote')}</p>
          <Table caption={t('ovSources')} head={[t('ovFacility'), t('ovLastSignal'), t('ovReportsLate')]}
            rows={r.gaps.slice(0, more ? undefined : 8).map((g) => [g.facilityName ?? g.officialCode ?? '—', g.lastSignalAt ? when(g.lastSignalAt, lang) : <StatusBadge key="n" text={t('ovNothing')} tone="warning" />, g.reportsOverdue])} />
          {!more && r.gaps.length > 8 && <button type="button" className="btn small" onClick={() => setMore(true)}>{t('cmdMore')}</button>}
          {r.withGaps > r.gaps.length && <p className="muted">{t('ovMoreGaps')} {r.withGaps - r.gaps.length}</p>}
        </>}
        <p className="muted">{t('ovAsOf')} {when(r.asOf, lang)}</p>
      </>)}</Async>
    </Section>
  );
}

/** Case signals by month for the country, for people who may read the national dashboard; small months are withheld there and stay withheld here. */
function SignalsByMonth() {
  const { t, can } = useSession();
  const ask = can('dashboard.read');
  const load = useLoad(() => (ask ? api<{ measures?: { key: string; trend: TrendPoint[] }[] }>('GET', '/dashboard/explore?programme=SURVEILLANCE') : Promise.resolve(null)), [ask]);
  const m = (load.data?.measures ?? []).find((x) => x.key === 'SURVEILLANCE_SIGNALS_CLASSIFIED');
  if (!m || !(m.trend ?? []).some((p) => p.status === 'OK' && (p.value ?? 0) > 0)) return null;
  return <Trend trend={m.trend} name={t('sv.signalsMonth')} />;
}

export function OverviewWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `${S}/report${period.query}`), [period.query]);
  const episodes = useLoad(() => tenantWideOnly(api<EpisodeReport>('GET', `${S}/episode-report${period.query}`)), [period.query]);
  const [ref, setRef] = useState('');
  const valid = /^[0-9a-fA-F-]{36}$/.test(ref.trim());
  return (
    <Page areaKey="surveillanceOverview" kind="workspace" title={t('nav.surveillanceOverview')} description={t('desc.surveillanceOverview')}>
      <Async load={report}>{(r) => (
        <ul className="dash-headline sb-four" aria-label={t('dashHeadline')}>
          {[{ label: t('repPending'), n: r.signalsPendingClassification, tone: 'warning' as const }, { label: t('repQuarantined'), n: r.quarantined, tone: 'warning' as const }, { label: t('repClassified'), n: r.classified, tone: 'info' as const }, { label: t('repLatency'), n: r.averageIngestionLatencyMinutes, tone: 'info' as const },
            { label: t('repOnTime'), n: r.notificationsAcknowledgedOnTime, tone: 'info' as const }, { label: t('repAwaiting'), n: r.notificationsAwaitingReceipt, tone: 'warning' as const }, { label: t('repOverdue'), n: r.notificationsOverdue, tone: 'danger' as const }, { label: t('repEscalated'), n: r.notificationsEscalated, tone: 'danger' as const }]
            .map((x) => <li key={x.label}><KpiCard label={x.label} value={x.n === null || x.n === undefined ? '' : x.n.toLocaleString(loc(lang))} unavailable={x.n === null || x.n === undefined ? t('repNoData') : undefined} tone={x.n === null || x.n === undefined ? 'neutral' : x.tone !== 'info' && x.n === 0 ? 'success' : x.tone} /></li>)}
        </ul>)}</Async>
      <Entry title={t('sv.period')}><PeriodBar period={period} /></Entry>
      <Side>
        <SignalsByMonth />
        {report.data && <BarChart chart={caseCharts(report.data, t)[0]} />}
        {episodes.data && episodes.data !== DENIED && <BarChart chart={{ title: t('ovEpisodes'), bars: [...Object.entries(episodes.data.episodesByEffectiveClassification ?? {}).map(([k, v]) => ({ label: label(STATE_LABELS, k, lang), value: v })), { label: t('epNoActive'), value: episodes.data.episodesWithoutActiveSignals }, { label: t('sv.corrected'), value: episodes.data.corrected }] }} />}
      </Side>
      {episodes.error && <Async load={episodes}>{() => null}</Async>}
      <nav className="row-actions sb-go" aria-label={t('nav.surveillanceOverview')}>
        {can('surveillance.cases.read') && <Link className="btn" to={paths.area('surveillanceCases')}>{t('ovGoCases')}</Link>}
        {can('surveillance.notifications.read') && <Link className="btn" to={paths.area('surveillanceNotifications')}>{t('ovGoNotifications')}</Link>}
      </nav>
      <DeadlineSection />
      <SourceSection />
      <EpisodeRegister />
      <Entry title={t('evLookup')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); if (valid) nav(paths.record('surveillanceOverview', ref.trim().toLowerCase())); }}>
          <Field label={t('evEpisodeId')}>{(id) => <input id={id} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[0-9a-fA-F\-]{36}" />}</Field>
          <button className="btn small" type="submit" disabled={!valid}>{t('evOpen')}</button>
        </FilterBar>
      </Entry>
      <Foot>{t('sourceNote')}</Foot>
    </Page>
  );
}

export function OverviewRecord({ id }: { id?: string }) {
  const { t } = useSession();
  return (
    <Page areaKey="surveillanceOverview" kind="record" title={t('recordTitle', { area: t('nav.surveillanceOverview') })} recordLabel={t('epTitle')}>
      <EpisodeDetail id={id ?? ''} />
      <EvidenceHistory episodeId={id ?? ''} />
    </Page>
  );
}

export function OverviewReports() {
  const { t } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `${S}/report${period.query}`), [period.query]);
  return (
    <Page areaKey="surveillanceOverview" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceOverview') })}>
      <PeriodBar period={period} />
      <Async load={report}>{(r) => (
        <Section title={t('repSignals')}>
          <Counts title={t('repSignals')} keys={[{ label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined },
            { label: t('repClassified'), value: r.classified }, { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }]} />
        </Section>)}</Async>
      <EvidenceSnapshotSection />
      <Entry title={t('sv.export')}><ReportExport path={`${S}/report/export${period.query}`} filename="surveillance-report.csv" /></Entry>
      <Foot>{t('sourceNote')}</Foot>
    </Page>
  );
}
