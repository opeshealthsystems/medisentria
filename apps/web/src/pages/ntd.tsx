import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, FilterBar } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { FacilityPicker } from '../components/FacilityPicker';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';

interface EventRow { eventId: string; kind: string; peopleCount: number; eventRef: string; occurredOn: string; recordedBy: string; review: string | null; reviewer: string | null; reviewReason: string | null }
interface CaseRow { caseId: string; episodeId: string; patientLink: string; classification: string | null; stillConfirmed: boolean; linkedBy: string }
interface Cohort { cohortId: string; kind: string; cohortRef: string; areaCode: string | null; ageBand: string | null; sex: string | null; referenceYear: number | null; registeredBy: string;
  cases: CaseRow[]; events: EventRow[]; approvedDenominator: number | null; denominatorVersionId: string | null; verifiedTreated: number; coveragePercent: string | null }
interface Programme { programmeId: string; packId: string; programmeRef: string; packVersion: string; codeSystem: string; codeVersion: string; conditionCode: string; indicatorVersion: string;
  status: string; activatedBy: string; cohorts: Cohort[] }
interface PackOption { packId: string; programmeRef: string; versionLabel: string; conditionCode: string }
interface Eligible { episodeId: string; conditionCode: string; patientLink: string }
interface Row { programmeId: string; programmeRef: string; packVersion: string; conditionCode: string; indicatorVersion: string; status: string; confirmedCases: number; linkedNoLongerConfirmed: number;
  interventionCohorts: number; cohortsWithoutApprovedDenominator: number; verifiedTreated: number; unverifiedEvents: number; rejectedEvents: number; approvedDenominator: number | null;
  coveragePercent: string | null; coverageAboveDenominator: number }
interface Report { programmes: Row[]; sourceWatermark: number }

const N = '/programmes/neglected-tropical-diseases';
const NS = 'programmes.neglected-tropical-diseases';
const INTERVENTION_EVENTS = ['SCREENED', 'TREATED', 'REFUSED', 'ABSENT'];
const CASE_EVENTS = ['TREATED', 'FOLLOW_UP', 'DISABILITY_CARE'];
const tone = (s: string) => (s === 'ACTIVE' || s === 'VERIFIED' ? 'success' : s === 'REJECTED' || s === 'PACK_NOT_IN_FORCE' ? 'danger' : toneOf(s));
const Badge = ({ state }: { state: string }) => { const { lang } = useSession(); return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={tone(state)} />; };

const FILTERS = { status: oneOf(['ACTIVE', 'PACK_NOT_IN_FORCE']) };
export function NtdWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const act = useAction();
  const key = useRequestKey();
  const [pack, setPack] = useState('');
  const [indicator, setIndicator] = useState('');
  const [{ status }, setFilters] = useUrlFilters(FILTERS);
  const setStatus = (v: string) => setFilters({ status: v });
  const [search, setSearch] = useState('');
  const list = usePagedList<Programme>(`${N}/records`, undefined, 200);
  const options = useLoad(() => (can(`${NS}.activate`) ? api<PackOption[]>('GET', `${N}/packages`) : Promise.resolve([] as PackOption[])));
  const submit = async () => {
    const programmeId = key.forContent({ pack, indicator });
    const v = await act.run(() => api<Programme>('POST', `${N}/records`, { programmeId, packId: pack, indicatorVersion: indicator }));
    if (v) { key.done(); nav(paths.record('programmesNtd', v.programmeId)); }
  };
  return (
    <Page areaKey="programmesNtd" kind="workspace" title={t('nav.programmesNtd')} description={t('desc.programmesNtd')}>
      {can(`${NS}.activate`) && (
        <Section title={t('ntdActivate')}>
          <p className="muted">{t('ntdActivateHelp')}</p>
          <Async load={options}>{(rows) => rows.length === 0 ? <p className="muted">{t('ntdNoPackages')}</p> : (
            <Form busy={act.busy} submitLabel={t('ntdActivate')} onSubmit={submit}>
              <Field label={t('ntdPackage')}>{(id) => (
                <select id={id} value={pack} onChange={(e) => setPack(e.target.value)} required>
                  <option value="">—</option>
                  {rows.map((o) => <option key={o.packId} value={o.packId}>{o.programmeRef} · {o.versionLabel} · {o.conditionCode}</option>)}
                </select>)}</Field>
              <Field label={t('ntdIndicator')}>{(id) => <input id={id} value={indicator} onChange={(e) => setIndicator(e.target.value)} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>)}</Async>
          {act.status}
        </Section>
      )}
      <Section title={t('ntdList')}>
        <FilterBar>
          <Field label={t('status')}>{(id) => (
            <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="">—</option>
              {['ACTIVE', 'PACK_NOT_IN_FORCE'].map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}
            </select>)}</Field>
          <Field label={t('ntdSearch')}>{(id) => <input id={id} value={search} onChange={(e) => setSearch(e.target.value)} />}</Field>
        </FilterBar>
        <Async load={list}>{(rows) => {
          const shown = rows.filter((r) => (!status || r.status === status) && (!search || `${r.programmeRef} ${r.conditionCode}`.toLowerCase().includes(search.toLowerCase())));
          return shown.length === 0 ? <p className="muted">{t('ntdNone')}</p> : (
            <Table paged caption={t('ntdList')} head={[t('ntdProgramme'), t('ntdCondition'), t('ntdIndicator'), t('status'), t('actions')]}
              rows={shown.map((r) => [`${r.programmeRef} · ${r.packVersion}`, r.conditionCode, r.indicatorVersion, <Badge key="b" state={r.status} />,
                <Link key={r.programmeId} className="btn small" to={paths.record('programmesNtd', r.programmeId)}>{t('openRecord')}</Link>])} />);
        }}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function NtdRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Programme>('GET', `${N}/records/${rid}`), [id]);
  const eligible = useLoad(() => (can(`${NS}.register`) ? api<Eligible[]>('GET', `${N}/records/${rid}/eligible-episodes`) : Promise.resolve([] as Eligible[])), [id]);
  const [current, setCurrent] = useState<Programme | null>(null);
  const cohortAct = useAction(); const caseAct = useAction(); const eventAct = useAction(); const reviewAct = useAction();
  const cohortKey = useRequestKey(); const caseKey = useRequestKey(); const eventKey = useRequestKey(); const reviewKey = useRequestKey();
  const [c, setC] = useState({ kind: 'INTERVENTION', cohortRef: '', areaCode: '', ageBand: 'all', sex: 'all', referenceYear: String(new Date().getFullYear() - 1), facilityRef: '' });
  const [k, setK] = useState({ cohortId: '', episodeId: '' });
  const [e, setE] = useState({ cohortId: '', kind: 'TREATED', peopleCount: '', eventRef: '', occurredOn: '' });
  const [reason, setReason] = useState('TALLY_CHECKED');
  const v = current ?? rec.data;
  const done = (x: Programme | undefined | null) => { if (x) { setCurrent(x); eligible.reload(); } return !!x; };
  const submitCohort = async () => {
    const cohortId = cohortKey.forContent(c);
    const facilityRef = c.facilityRef || null;
    const body = c.kind === 'CASE' ? { cohortId, kind: c.kind, cohortRef: c.cohortRef, facilityRef } : { cohortId, ...c, referenceYear: Number(c.referenceYear), facilityRef };
    if (done(await cohortAct.run(() => api<Programme>('POST', `${N}/records/${rid}/cohorts`, body)))) cohortKey.done();
  };
  const submitCase = async () => {
    const caseId = caseKey.forContent(k);
    if (done(await caseAct.run(() => api<Programme>('POST', `${N}/records/${rid}/cohorts/${encodeURIComponent(k.cohortId)}/cases`, { caseId, episodeId: k.episodeId })))) caseKey.done();
  };
  const submitEvent = async () => {
    const eventId = eventKey.forContent(e);
    if (done(await eventAct.run(() => api<Programme>('POST', `${N}/records/${rid}/cohorts/${encodeURIComponent(e.cohortId)}/events`,
      { eventId, kind: e.kind, peopleCount: Number(e.peopleCount), eventRef: e.eventRef, occurredOn: e.occurredOn })))) eventKey.done();
  };
  const review = async (eventId: string, decision: 'VERIFY' | 'REJECT') => {
    const reviewId = reviewKey.forContent({ eventId, decision, reason });
    if (done(await reviewAct.run(() => api<Programme>('POST', `${N}/records/${rid}/events/${encodeURIComponent(eventId)}/review`, { reviewId, decision, reasonCode: reason })))) reviewKey.done();
  };
  const caseCohorts = (v?.cohorts ?? []).filter((x) => x.kind === 'CASE') ?? [];
  const chosen = (v?.cohorts ?? []).find((x) => x.cohortId === e.cohortId);
  const kinds = chosen?.kind === 'CASE' ? CASE_EVENTS : INTERVENTION_EVENTS;
  return (
    <Page areaKey="programmesNtd" kind="record" title={t('recordTitle', { area: t('nav.programmesNtd') })} recordLabel={v ? `${v.programmeRef} · ${v.packVersion}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.programmeRef} · ${v.packVersion}`}>
          <dl className="facts">
            <dt>{t('status')}</dt><dd><Badge state={v.status} /></dd>
            <dt>{t('ntdCondition')}</dt><dd>{v.conditionCode} · {v.codeSystem} {v.codeVersion}</dd>
            <dt>{t('ntdIndicator')}</dt><dd>{v.indicatorVersion}</dd>
            <dt>{t('ntdActivatedBy')}</dt><dd>{v.activatedBy}</dd>
          </dl>
          <p className="muted">{t('ntdSeparate')}</p>
        </Section>
        <Section title={t('ntdCohorts')}>
          {(v.cohorts ?? []).length === 0 ? <p className="muted">{t('ntdNoCohorts')}</p> : (
            <Table caption={t('ntdCohorts')} head={[t('ntdCohortRef'), t('ntdCohortKind'), t('ntdCases'), t('ntdTreated'), t('ntdDenominator'), t('ntdCoverage')]}
              rows={(v.cohorts ?? []).map((x) => [x.cohortRef, label(STATE_LABELS, x.kind, lang), x.kind === 'CASE' ? String((x.cases ?? []).filter((y) => y.stillConfirmed).length) : '—',
                x.kind === 'INTERVENTION' ? String(x.verifiedTreated) : '—', x.kind === 'INTERVENTION' ? (x.approvedDenominator == null ? t('ntdNoDenominator') : String(x.approvedDenominator)) : '—',
                x.kind === 'INTERVENTION' ? (x.coveragePercent ?? t('repNoData')) : '—'])} />)}
          {can(`${NS}.register`) && v.status === 'ACTIVE' && (
            <Form busy={cohortAct.busy} submitLabel={t('ntdRegisterCohort')} onSubmit={submitCohort}>
              <Field label={t('ntdCohortKind')}>{(fid) => <select id={fid} value={c.kind} onChange={(x) => setC({ ...c, kind: x.target?.value })}>{['INTERVENTION', 'CASE'].map((y) => <option key={y} value={y}>{label(STATE_LABELS, y, lang)}</option>)}</select>}</Field>
              <Field label={t('ntdCohortRef')}>{(fid) => <input id={fid} value={c.cohortRef} onChange={(x) => setC({ ...c, cohortRef: x.target?.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              {c.kind === 'INTERVENTION' && (<>
                <Field label={t('ntdArea')}>{(fid) => <input id={fid} value={c.areaCode} onChange={(x) => setC({ ...c, areaCode: x.target?.value })} required />}</Field>
                <Field label={t('ntdAgeBand')}>{(fid) => <input id={fid} value={c.ageBand} onChange={(x) => setC({ ...c, ageBand: x.target?.value })} required />}</Field>
                <Field label={t('ntdSex')}>{(fid) => <select id={fid} value={c.sex} onChange={(x) => setC({ ...c, sex: x.target?.value })}>{(['all', 'female', 'male'] as const).map((y) => <option key={y} value={y}>{t(`ntdSex.${y}`)}</option>)}</select>}</Field>
                <Field label={t('ntdYear')}>{(fid) => <input id={fid} type="number" value={c.referenceYear} onChange={(x) => setC({ ...c, referenceYear: x.target?.value })} required />}</Field>
              </>)}
              <FacilityPicker base={N} value={c.facilityRef} onChange={(f) => setC({ ...c, facilityRef: f })} />
            </Form>)}
          {cohortAct.status}
        </Section>
        {can(`${NS}.register`) && v.status === 'ACTIVE' && caseCohorts.length > 0 && (
          <Section title={t('ntdRegisterCase')}>
            <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('ntdNoneEligible')}</p> : (
              <Form busy={caseAct.busy} submitLabel={t('ntdRegisterCase')} onSubmit={submitCase}>
                <Field label={t('ntdCohort')}>{(fid) => <select id={fid} value={k.cohortId} onChange={(x) => setK({ ...k, cohortId: x.target?.value })} required><option value="">—</option>{caseCohorts.map((x) => <option key={x.cohortId} value={x.cohortId}>{x.cohortRef}</option>)}</select>}</Field>
                <Field label={t('ntdEpisode')}>{(fid) => <select id={fid} value={k.episodeId} onChange={(x) => setK({ ...k, episodeId: x.target?.value })} required><option value="">—</option>{rows.map((x) => <option key={x.episodeId} value={x.episodeId}>{x.conditionCode} · {x.patientLink}</option>)}</select>}</Field>
              </Form>)}</Async>
            {caseAct.status}
          </Section>)}
        <Section title={t('ntdEvents')}>
          <p className="muted">{t('ntdAggregate')}</p>
          {can(`${NS}.verify`) && <Field label={t('ntdReason')}>{(fid) => <input id={fid} value={reason} onChange={(x) => setReason(x.target?.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
          {(v.cohorts ?? []).flatMap((x) => x.events).length === 0 ? <p className="muted">{t('ntdNoEvents')}</p> : (
            <Table caption={t('ntdEvents')} head={[t('ntdCohort'), t('ntdEventKind'), t('ntdPeople'), t('ntdEventRef'), t('ntdDate'), t('ntdReview'), t('actions')]}
              rows={(v.cohorts ?? []).flatMap((x) => (x.events ?? []).map((y) => [x.cohortRef, label(STATE_LABELS, y.kind, lang), String(y.peopleCount), y.eventRef, y.occurredOn,
                y.review ? <Badge key="r" state={y.review} /> : t('ntdAwaiting'),
                !y.review && can(`${NS}.verify`) ? <span key="a" className="row-actions">
                  <button className="btn small" disabled={reviewAct.busy || !reason} onClick={() => review(y.eventId, 'VERIFY')}>{t('ntdVerify')}</button>
                  <button className="btn small" disabled={reviewAct.busy || !reason} onClick={() => review(y.eventId, 'REJECT')}>{t('reject')}</button></span> : '']))} />)}
          {reviewAct.status}
          {can(`${NS}.record`) && v.status === 'ACTIVE' && (v.cohorts ?? []).length > 0 && (
            <Form busy={eventAct.busy} submitLabel={t('ntdRecordEvent')} onSubmit={submitEvent}>
              <Field label={t('ntdCohort')}>{(fid) => <select id={fid} value={e.cohortId} onChange={(x) => setE({ ...e, cohortId: x.target?.value, kind: 'TREATED' })} required><option value="">—</option>{(v.cohorts ?? []).map((x) => <option key={x.cohortId} value={x.cohortId}>{x.cohortRef}</option>)}</select>}</Field>
              <Field label={t('ntdEventKind')}>{(fid) => <select id={fid} value={e.kind} onChange={(x) => setE({ ...e, kind: x.target?.value })}>{kinds.map((y) => <option key={y} value={y}>{label(STATE_LABELS, y, lang)}</option>)}</select>}</Field>
              <Field label={t('ntdPeople')}>{(fid) => <input id={fid} type="number" min={0} value={e.peopleCount} onChange={(x) => setE({ ...e, peopleCount: x.target?.value })} required />}</Field>
              <Field label={t('ntdEventRef')}>{(fid) => <input id={fid} value={e.eventRef} onChange={(x) => setE({ ...e, eventRef: x.target?.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('ntdDate')}>{(fid) => <input id={fid} type="date" value={e.occurredOn} onChange={(x) => setE({ ...e, occurredOn: x.target?.value })} required />}</Field>
            </Form>)}
          {eventAct.status}
        </Section>
      </>)}
    </Page>
  );
}

export function NtdReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', `${N}/report`));
  return (
    <Page areaKey="programmesNtd" kind="reports" title={t('reportsTitle', { area: t('nav.programmesNtd') })}>
      <p className="muted">{t('ntdRepSource')}</p>
      <ReportExport path={`${N}/report/export`} filename="tropical-diseases-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('ntdRepTitle')}>
          {(r.programmes ?? []).length === 0 ? <p className="muted">{t('ntdNone')}</p> : (
            <Table caption={t('ntdRepTitle')} head={[t('ntdProgramme'), t('status'), t('ntdRepConfirmed'), t('ntdRepTreated'), t('ntdDenominator'), t('ntdCoverage'), t('ntdRepUnverified'), t('ntdRepNoDen')]}
              rows={(r.programmes ?? []).map((x) => [`${x.programmeRef} · ${x.packVersion} · ${x.indicatorVersion}`, label(STATE_LABELS, x.status, lang), String(x.confirmedCases), String(x.verifiedTreated),
                x.approvedDenominator == null ? t('ntdNoDenominator') : String(x.approvedDenominator), x.coveragePercent ?? t('repNoData'), String(x.unverifiedEvents), String(x.cohortsWithoutApprovedDenominator)])} />)}
          <p className="muted">{t('ntdWatermark', { n: String(r.sourceWatermark) })}</p>
        </Section>)}</Async>
    </Page>
  );
}
