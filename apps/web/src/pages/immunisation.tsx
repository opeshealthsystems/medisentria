import { CitizenLink } from './citizenRequests';
import { PersonCertificates } from './vaccinationCertificates';
import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Pager, Field, Form, Notice, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, Two, useAreaReport, useDay, usePlaces, vaccineText, WorkList } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { loc } from '../format';
import type { Key } from '../i18n';
import { ExportCsv } from '../components/ExportCsv';

interface DoseRule { vaccineCode: string; doseNumber: number; minAgeDays: number; minIntervalDays: number | null; dueDays: number; overdueGraceDays: number }
interface Schedule { scheduleId: string; name: string; versionLabel: string; state: string; proposedBy: string; doses: DoseRule[] }
interface Candidate { personId: string; score: number; classification: string; familyName: string; givenName: string; birthDate: string }
interface Registration { personId: string; outcome: 'CREATED' | 'MATCHED'; score: number }
interface Dose { doseId: string; vaccineCode: string; doseNumber: number; administeredAt: string; batchRef: string | null; facilityRef: string; source: string; evidenceRef: string; voided: boolean; recordedBy: string }
interface FollowUp { vaccineCode: string; doseNumber: number; status: string; dueOn: string | null }
interface PersonView { personId: string; familyName: string; givenName: string; birthDate: string; gender: string; scheduleVersion: string | null; doses: Dose[]; unknownHistory: string[]; followUp: FollowUp[] }
interface CoverageRow { vaccineCode: string; doseNumber: number; given: number; registered: number; coveragePercent: string | null }
interface ImReport { scheduleVersion: string | null; people: number; activeDoses: number; voidedDoses: number; duplicateRegistrationsAbsorbed: number; peopleWithOverdueDoses: number; peopleWithUnknownHistory: number;
  coverage: CoverageRow[]; dropoutPercentByVaccine: Record<string, string> }

const I = '/programmes/immunisation';
const tone = (s: string) => (['APPROVED', 'GIVEN'].includes(s) ? 'success' : ['REJECTED', 'OVERDUE'].includes(s) ? 'danger' : ['PROPOSED', 'DUE', 'UNKNOWN_HISTORY'].includes(s) ? 'info' : toneOf(s));
const Badge = ({ state }: { state: string }) => { const { lang } = useSession(); return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={tone(state)} />; };

const FOLLOW_UP = ['OVERDUE', 'DUE', 'NOT_YET_DUE', 'WAITING_PREVIOUS_DOSE', 'UNKNOWN_HISTORY', 'GIVEN'] as const;

/** Vaccines given only on demand carry a date decades away in the schedule: they are not a next step. */
const farAway = (f: FollowUp) => !!f.dueOn && new Date(f.dueOn).getTime() > Date.now() + 20 * 365 * 864e5;
/** The dose that matters now: an overdue one first, then a due one, then the next one in the calendar. */
const nextDose = (p: PersonView): FollowUp | undefined => ['OVERDUE', 'DUE', 'UNKNOWN_HISTORY', 'NOT_YET_DUE'].map((s) => (p.followUp ?? []).filter((f) => f.status === s && !farAway(f)).sort((a, b) => (a.dueOn ?? '').localeCompare(b.dueOn ?? ''))[0]).find(Boolean);
/** Coverage by dose as bars out of 100; a dose whose coverage cannot be computed says so in words. */
function DoseBars({ coverage, word }: { coverage: CoverageRow[]; word?: string }) {
  const { t, lang } = useSession();
  return <Bars label={t('imRepCoverage')} max={100} bars={coverage.map((c) => ({ name: `${vaccineText(c.vaccineCode, lang)}, ${t('imDose').toLowerCase()} ${c.doseNumber}`, value: c.coveragePercent === null ? null : Number(c.coveragePercent), word: word ?? t('imRepNone'),
    text: `${Number(c.coveragePercent).toLocaleString(loc(lang))} % (${c.given.toLocaleString(loc(lang))} / ${c.registered.toLocaleString(loc(lang))})` }))} />;
}
/** The reasons the shared rules accept are codes; the everyday words come from the sex list of the child register. */
const sex = (t: ReturnType<typeof useSession>['t'], g: string) => (['female', 'male', 'other', 'unknown'].includes(g) ? t(`chg.${g}` as Key) : g);

export function ImmunisationWorkspace() {
  const { t, lang, can } = useSession();
  const reg = useAction();
  const check = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ familyName: '', givenName: '', birthDate: '', gender: 'female', phone: '' });
  const [reason, setReason] = useState('REVIEWED');
  const [matches, setMatches] = useState<Candidate[] | null>(null);
  const [result, setResult] = useState<Registration | null>(null);
  const filters = useListFilters(FOLLOW_UP);
  // A filter may hold a name: it is sent in the body of a search, never in the address.
  const people = usePagedList<PersonView>(filters.active ? `${I}/people/search` : `${I}/people`, 25, undefined, undefined,
    filters.active ? JSON.stringify({ from: filters.v.from || null, to: filters.v.to || null, status: filters.v.status || null, search: filters.search.trim() || null }) : undefined);
  const schedules = usePagedList<Schedule>(`${I}/schedules`);
  const report = useAreaReport<ImReport>('programmesImmunisation');
  const day = useDay();
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const body = (decision?: unknown) => ({ ...f, phone: f.phone || null, requestId: key.forContent({ f, decision }), decision: decision ?? null });
  const lookup = async () => { const r = await check.run(() => api<Candidate[]>('POST', `${I}/person-matches`, body())); if (r) setMatches(r); };
  const submit = async (decision?: unknown) => {
    setResult(null);
    const r = await reg.run(async () => {
      try { return await api<Registration>('POST', `${I}/people`, body(decision)); }
      catch (e) { if (e instanceof ApiError && ['POSSIBLE_DUPLICATE_PERSON', 'AMBIGUOUS_PERSON'].includes(e.reason ?? '')) setMatches(await api<Candidate[]>('POST', `${I}/person-matches`, body())); throw e; }
    });
    if (r) { key.done(); setResult(r); setMatches(null); people.reload(); }
  };
  return (
    <Page areaKey="programmesImmunisation" kind="workspace" title={t('nav.programmesImmunisation')} description={t('desc.programmesImmunisation')}>
      <AreaStrip areaKey="programmesImmunisation" />
      {report && (report.coverage ?? []).length > 0 && <Section title={t('imRepCoverage')}><DoseBars coverage={report.coverage} /></Section>}
      <Section title={t('imList')}>
        <div className="pg-filters"><ListFilters filters={filters} statusLabel={t('imFollowFilter')} statusText={(s) => label(STATE_LABELS, s, lang)} searchLabel={t('lfSearchPeople')} dateHint={t('lfDateRegistered')} /></div>
        <WorkList list={people} caption={t('imList')} filtered={filters.active} emptyTitle={t('pgx.imNone')} emptyText={t('pgx.imNoneSay')}
          head={[t('piName'), t('imBirth'), t('pgx.dosesGiven'), t('imFollow'), t('pgx.next'), t('actions')]}
          row={(p) => { const f = nextDose(p); return [<strong key="n">{`${p.givenName} ${p.familyName}`}</strong>, day(p.birthDate), String((p.doses ?? []).filter((d) => !d.voided).length),
            f ? <Badge key="s" state={f.status} /> : <StatusBadge key="s" text={t('pgx.allGiven')} tone="success" />, f ? `${vaccineText(f.vaccineCode, lang)}, ${t('imDose').toLowerCase()} ${f.doseNumber}${f.dueOn ? ` · ${day(f.dueOn)}` : ''}` : t('pgx.nothing'),
            <Link key={p.personId} className="btn small" to={paths.record('programmesImmunisation', p.personId)}>{t('openRecord')}</Link>]; }} />
      </Section>
      {can('programmes.immunisation.register') && (
        <Entry title={t('imRegister')}>
          <Form busy={reg.busy} submitLabel={t('imRegisterDo')} onSubmit={() => submit()}>
            <Field label={t('imFamily')}>{(id) => <input id={id} value={f.familyName} onChange={set('familyName')} required maxLength={120} />}</Field>
            <Field label={t('imGiven')}>{(id) => <input id={id} value={f.givenName} onChange={set('givenName')} required maxLength={120} />}</Field>
            <Field label={t('imBirth')}>{(id) => <input id={id} type="date" value={f.birthDate} onChange={set('birthDate')} required />}</Field>
            <Field label={t('imGender')}>{(id) => <select id={id} value={f.gender} onChange={set('gender')}>{['female', 'male', 'other', 'unknown'].map((g) => <option key={g} value={g}>{sex(t, g)}</option>)}</select>}</Field>
            <Field label={t('imPhone')}>{(id) => <input id={id} value={f.phone} onChange={set('phone')} pattern="[0-9+ ]{6,20}" />}</Field>
          </Form>
          <p><button className="btn small" type="button" disabled={check.busy || !f.familyName || !f.givenName || !f.birthDate} onClick={lookup}>{t('imCheck')}</button></p>
          {reg.status}{check.status}
          {result && <Notice kind="success">{result.outcome === 'MATCHED' ? t('imMatched') : t('imCreated')} <Link to={paths.record('programmesImmunisation', result.personId)}>{t('openRecord')}</Link></Notice>}
          {matches && (
            <div aria-live="polite">
              <h3>{t('imMatches')}</h3>
              {matches.length === 0 ? <p className="muted">{t('imNoMatches')}</p> : (
                <Table caption={t('imMatches')} head={[t('imFamily'), t('imGiven'), t('imBirth'), t('imScore'), t('actions')]}
                  rows={matches.map((m) => [m.familyName, m.givenName, day(m.birthDate), `${m.score.toFixed(2)} · ${m.classification === 'AUTO_MATCH' ? '≥ 0.88' : '≥ 0.68'}`,
                    can('programmes.immunisation.review') ? <button key={m.personId} className="btn small" disabled={reg.busy} onClick={() => submit({ type: 'SAME', targetPersonId: m.personId, reasonCode: reason })}>{t('imSame')}</button> : ''])} />)}
              {can('programmes.immunisation.review') && <>
                <Field label={t('imReason')}>{(id) => <input id={id} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
                <button className="btn small" disabled={reg.busy || !reason} onClick={() => submit({ type: 'DIFFERENT', targetPersonId: null, reasonCode: reason })}>{t('imDifferent')}</button></>}
            </div>)}
        </Entry>
      )}
      <ScheduleSection schedules={schedules} />
    </Page>
  );
}

function ScheduleSection({ schedules }: { schedules: PagedList<Schedule> }) {
  const { t, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ name: '', versionLabel: '', lines: '' });
  const [approval, setApproval] = useState('');
  const submit = async () => {
    const doses = parseLines(f.lines).map(([vaccineCode, n, minAge, minInt, due, grace]) => ({ vaccineCode, doseNumber: Number(n), minAgeDays: Number(minAge), minIntervalDays: minInt ? Number(minInt) : null, dueDays: Number(due), overdueGraceDays: Number(grace) }));
    const scheduleId = key.forContent(f);
    const v = await propose.run(() => api<Schedule>('POST', `${I}/schedules`, { scheduleId, name: f.name, versionLabel: f.versionLabel, doses }));
    if (v) { key.done(); schedules.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Schedule>('POST', `${I}/schedules/${id}/decision`, { decision, approvalRef: approval })); if (r) schedules.reload(); };
  return (<>
    <Section title={t('imSchedule')}>
      {schedules.data && !schedules.hasMore && !(schedules.data ?? []).some((s) => s.state === 'APPROVED') && <Notice kind="info" role="status">{t('imNoSchedule')}</Notice>}
      {can('programmes.immunisation.schedules.decide') && (schedules.data ?? []).some((s) => s.state === 'PROPOSED') && <div className="pg-reason"><Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field></div>}
      <Async load={schedules}>{(rows) => (
        <Table paged caption={t('imSchedule')} head={[t('imScheduleName'), t('imScheduleVersion'), t('imScheduleLines'), t('status'), t('actions')]}
          rows={rows.map((s) => [s.name, s.versionLabel, String((s.doses ?? []).length), <Badge key="b" state={s.state} />,
            s.state === 'PROPOSED' && can('programmes.immunisation.schedules.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(s.scheduleId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(s.scheduleId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async>
        <Pager list={schedules} count={schedules.data?.length ?? 0} />
      {decide.status}
      <p className="muted pg-note">{t('imScheduleHelp')}</p>
    </Section>
    {can('programmes.immunisation.schedules.propose') && <Entry title={t('imPropose')}>
        <Form busy={propose.busy} submitLabel={t('imPropose')} onSubmit={submit}>
          <Field label={t('imScheduleName')}>{(id) => <input id={id} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} required maxLength={200} />}</Field>
          <Field label={t('imScheduleVersion')}>{(id) => <input id={id} value={f.versionLabel} onChange={(e) => setF({ ...f, versionLabel: e.target.value })} required maxLength={80} />}</Field>
          <Field label={t('imScheduleLines')}>{(id) => <textarea id={id} rows={4} value={f.lines} onChange={(e) => setF({ ...f, lines: e.target.value })} required />}</Field>
        </Form>
      {propose.status}
    </Entry>}
  </>);
}

export function ImmunisationRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rec = useLoad(() => api<PersonView>('GET', `${I}/people/${encodeURIComponent(id ?? '')}`), [id]);
  const add = useAction();
  const voidAct = useAction();
  const unk = useAction();
  const addKey = useRequestKey();
  const unkKey = useRequestKey();
  const [current, setCurrent] = useState<PersonView | null>(null);
  const [f, setF] = useState({ vaccineCode: '', doseNumber: '1', administeredAt: '', batchRef: '', facilityRef: '', source: 'ADMINISTERED', evidenceRef: '' });
  const [voidReason, setVoidReason] = useState('WRONG_DOSE');
  const [u, setU] = useState({ vaccineCode: '', reasonCode: 'CARD_LOST' });
  const v = current ?? rec.data;
  const day = useDay(), place = usePlaces();
  const due = v ? nextDose(v) : undefined;
  const submit = async () => {
    const doseId = addKey.forContent(f);
    const x = await add.run(() => api<PersonView>('POST', `${I}/people/${encodeURIComponent(id ?? '')}/doses`, { ...f, doseId, doseNumber: Number(f.doseNumber), batchRef: f.batchRef || null, administeredAt: new Date(f.administeredAt).toISOString() }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const withdraw = async (doseId: string) => { const x = await voidAct.run(() => api<PersonView>('POST', `${I}/doses/${doseId}/void`, { reasonCode: voidReason })); if (x) setCurrent(x); };
  const declare = async () => {
    const eventId = unkKey.forContent(u);
    const x = await unk.run(() => api<PersonView>('POST', `${I}/people/${encodeURIComponent(id ?? '')}/unknown-history`, { ...u, eventId }));
    if (x) { unkKey.done(); setCurrent(x); }
  };
  return (
    <Page areaKey="programmesImmunisation" kind="record" title={t('recordTitle', { area: t('nav.programmesImmunisation') })} recordLabel={v ? `${v.givenName} ${v.familyName}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.givenName} ${v.familyName}`}>
          <Facts items={[[t('imBirth'), day(v.birthDate)], [t('imGender'), sex(t, v.gender)], [t('pgx.dosesGiven'), String((v.doses ?? []).filter((d) => !d.voided).length)], [t('imInForce'), v.scheduleVersion ?? t('imNoSchedule')]]} />
          {(v.unknownHistory ?? []).length > 0 && <Notice kind="info" role="status">{t('imUnknownNote')} ({(v.unknownHistory ?? []).join(', ')})</Notice>}
          <NextStep>{due ? <><Badge state={due.status} /> {vaccineText(due.vaccineCode, lang)}, {t('imDose').toLowerCase()} {due.doseNumber}{due.dueOn ? ` · ${day(due.dueOn)}` : ''}</> : t((v.followUp ?? []).length > 0 ? 'pgx.allGiven' : 'pgx.nothing')}</NextStep>
        </Section>
        {can('programmes.immunisation.record') && <Entry title={t('imRecord')} open>
            <Form busy={add.busy} submitLabel={t('imRecord')} onSubmit={submit}>
              <Field label={t('imVaccine')}>{(fid) => <input id={fid} value={f.vaccineCode} onChange={(e) => setF({ ...f, vaccineCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('imDose')}>{(fid) => <input id={fid} type="number" min={1} max={20} value={f.doseNumber} onChange={(e) => setF({ ...f, doseNumber: e.target.value })} required />}</Field>
              <Field label={t('imWhen')}>{(fid) => <input id={fid} type="datetime-local" value={f.administeredAt} onChange={(e) => setF({ ...f, administeredAt: e.target.value })} required />}</Field>
              <Field label={t('imBatch')}>{(fid) => <input id={fid} value={f.batchRef} onChange={(e) => setF({ ...f, batchRef: e.target.value })} pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
              <Field label={t('imFacility')}>{(fid) => <input id={fid} value={f.facilityRef} onChange={(e) => setF({ ...f, facilityRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
              <Field label={t('imSource')}>{(fid) => <select id={fid} value={f.source} onChange={(e) => setF({ ...f, source: e.target.value })}>{['ADMINISTERED', 'SOURCE_EVIDENCE'].map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}</select>}</Field>
              <Field label={t('imEvidence')}>{(fid) => <input id={fid} value={f.evidenceRef} onChange={(e) => setF({ ...f, evidenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>
          {add.status}
        </Entry>}
        <Section title={t('imFollow')}>
          <Table caption={t('imFollow')} head={[t('imVaccine'), t('imDose'), t('status'), t('imDue')]}
            rows={(v.followUp ?? []).map((x) => [vaccineText(x.vaccineCode, lang), String(x.doseNumber), <Badge key="b" state={x.status} />, day(x.dueOn)])} />
        </Section>
        <Section title={t('imDoses')}>
          {(v.doses ?? []).length === 0 ? <p className="muted">{t('imNoDoses')}</p> : <>
            <Table caption={t('imDoses')} head={[t('imVaccine'), t('imDose'), t('imWhen'), `${t('imFacilityShown')} · ${t('imBatchShown')}`, `${t('imSource')} · ${t('imEvidence')}`, t('actions')]}
              rows={(v.doses ?? []).map((d) => [vaccineText(d.vaccineCode, lang), String(d.doseNumber), when(d.administeredAt, lang), <Two key="b" main={place(d.facilityRef)} sub={d.batchRef && <Clip>{d.batchRef}</Clip>} />, <Two key="e" main={label(STATE_LABELS, d.source, lang)} sub={<Clip>{d.evidenceRef}</Clip>} />,
                d.voided ? <StatusBadge key="v" text={t('imVoided')} tone="neutral" />
                  : can('programmes.immunisation.review') ? <ConfirmButton key={d.doseId} label={t('imVoid')} disabled={voidAct.busy || !voidReason} onConfirm={() => withdraw(d.doseId)} /> : ''])} />
            {can('programmes.immunisation.review') && (v.doses ?? []).some((d) => !d.voided) && <div className="pg-reason"><Field label={t('imReason')}>{(fid) => <input id={fid} value={voidReason} onChange={(e) => setVoidReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field></div>}
            {voidAct.status}</>}
        </Section>
        <CitizenLink personId={v.personId} />
        <PersonCertificates personId={v.personId} doses={v.doses ?? []} />
        {can('programmes.immunisation.register') && (
          <Entry title={t('imUnknown')}>
            <Form busy={unk.busy} submitLabel={t('imUnknown')} onSubmit={declare}>
              <Field label={t('imVaccine')}>{(fid) => <input id={fid} value={u.vaccineCode} onChange={(e) => setU({ ...u, vaccineCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('imReason')}>{(fid) => <input id={fid} value={u.reasonCode} onChange={(e) => setU({ ...u, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>
            {unk.status}
          </Entry>)}
      </>)}
    </Page>
  );
}

export function ImmunisationReports() {
  const { t, lang } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<ImReport>('GET', `${I}/report${period.query}`), [period.query]);
  return (
    <Page areaKey="programmesImmunisation" kind="reports" title={t('reportsTitle', { area: t('nav.programmesImmunisation') })}>
      <PeriodBar period={period} hint="repHintDoses" />
      <ExportCsv path={`${I}/report/export${period.query}`} filename="immunisation-report.csv" />
      <Async load={report}>{(r) => (<>
        <Section title={t('imRepTitle')}>
          <p className="muted pg-note">{r.scheduleVersion ? `${t('imInForce')}: ${r.scheduleVersion}` : t('imNoSchedule')}</p>
          <Table caption={t('imRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('imRepPeople'), String(r.people)], [t('imRepDoses'), String(r.activeDoses)], [t('imRepVoided'), String(r.voidedDoses)], [t('imRepAbsorbed'), String(r.duplicateRegistrationsAbsorbed)],
            [t('imRepOverdue'), String(r.peopleWithOverdueDoses)], [t('imRepUnknown'), String(r.peopleWithUnknownHistory)]]} />
        </Section>
        <Section title={t('imRepCoverage')}>
          <div className="pg-report-chart"><DoseBars coverage={r.coverage ?? []} word={t(period.chosen ? 'repAllDatesOnly' : 'imRepNone')} /></div>
          <Table caption={t('imRepCoverage')} head={[t('imVaccine'), t('imDose'), t('imRepGiven'), t('imRepOf'), t('imRepPct')]}
            rows={(r.coverage ?? []).map((c) => [vaccineText(c.vaccineCode, lang), String(c.doseNumber), String(c.given), String(c.registered), c.coveragePercent ?? t(period.chosen ? 'repAllDatesOnly' : 'imRepNone')])} />
          <Table caption={t('imRepDropout')} head={[t('imVaccine'), t('imRepDropout')]} rows={Object.entries(r.dropoutPercentByVaccine ?? {}).map(([k, v]) => [vaccineText(k, lang), v === '' ? t(period.chosen ? 'repAllDatesOnly' : 'imRepNone') : v])} />
        </Section></>)}</Async>
    </Page>
  );
}
