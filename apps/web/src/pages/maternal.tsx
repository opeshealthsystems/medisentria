import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, cellBars, Clip, Facts, NextStep, Person, Two, useAreaReport, useDay, usePlaces, useRemote, WorkList } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { ExportCsv } from '../components/ExportCsv';

interface LinkView { linkId: string; newbornId: string; newbornName: string; newbornBirthDate: string; evidenceRef: string; proposedBy: string; review: string | null; reviewedBy: string | null }
interface EventView { eventId: string; serviceCode: string; visitRef: string; newbornId: string | null; outcome: string; eventTime: string; actor: string; verification: string | null; verifiedBy: string | null }
interface ReferralView { referralId: string; reasonCode: string; destinationRef: string; actor: string; occurredAt: string }
interface Episode { episodeId: string; episodeRef: string; motherId: string; motherName: string; programmeRef: string; packId: string; definitionVersion: string; state: string;
  expectedDelivery: string | null; expectedDeliveryBasis: string | null; proposedBy: string; decidedBy: string | null; newbornLinks: LinkView[]; events: EventView[]; referrals: ReferralView[]; exceptions: string[]; facilityRef?: string | null }
interface Registration { personId: string; outcome: string; score: number }
interface Candidate { personId: string; score: number; classification: string; familyName: string; givenName: string; birthDate: string }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface MnReport { programmeRef: string; definitionVersion: string | null; suppressionThreshold: number; indicators: Cell[]; unverifiedEvents: number; unverifiedNewbornLinks: number;
  referrals: number; expectedDeliveryUnknown: number; sourceWatermark: string | null }

const M = '/programmes/maternal-health';
const OUTCOMES: Record<string, string[]> = {
  ANC_VISIT: ['ATTENDED'], DELIVERY: ['LIVE_BIRTH', 'STILLBIRTH'], POSTNATAL_MOTHER: ['SEEN', 'MATERNAL_DEATH'], POSTNATAL_NEWBORN: ['SEEN', 'NEONATAL_DEATH'],
};
const BASES = ['ULTRASOUND', 'LMP_REPORTED', 'CLINICAL_ESTIMATE'];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUID_RE = '[0-9a-fA-F-]{36}';

function useCode() {
  const { t } = useSession();
  return (c: string | null | undefined) => (c ? t(`mns.${c}` as Key) : '—');
}

type Decision = { type: 'SAME' | 'DIFFERENT'; targetPersonId: string | null; reasonCode: string };

function PersonForm({ title, gender, onDone }: { title: string; gender: string; onDone: (r: Registration) => void }) {
  const { t, can } = useSession();
  const reg = useAction();
  const day = useDay();
  const key = useRequestKey();
  const [p, setP] = useState({ familyName: '', givenName: '', birthDate: '', gender, phone: '' });
  const [reason, setReason] = useState('REVIEWED');
  const [matches, setMatches] = useState<Candidate[] | null>(null);
  const [matched, setMatched] = useState(false);
  const reviewer = can('programmes.maternal-health.review');
  // A possible duplicate is never silently created or merged: the candidates are shown and an authorised reviewer decides.
  const submit = async (decision?: Decision) => {
    setMatched(false);
    const requestId = key.forContent({ p, decision: decision ?? null });
    const person = { ...p, requestId, phone: p.phone || null };
    const r = await reg.run(async () => {
      try { return await api<Registration>('POST', `${M}/people`, { person, decision: decision ?? null }); }
      catch (e) {
        if (e instanceof ApiError && ['POSSIBLE_DUPLICATE_PERSON', 'AMBIGUOUS_PERSON'].includes(e.reason ?? '')) setMatches(await api<Candidate[]>('POST', `${M}/people/candidates`, person));
        throw e;
      }
    });
    if (r) { key.done(); setMatches(null); setMatched(r.outcome === 'MATCHED'); onDone(r); }
  };
  return (
    <>
      <Form busy={reg.busy} submitLabel={title} onSubmit={() => submit()}>
        <Field label={t('mnFamily')}>{(id) => <input id={id} value={p.familyName} onChange={(e) => setP({ ...p, familyName: e.target.value })} required maxLength={120} />}</Field>
        <Field label={t('mnGiven')}>{(id) => <input id={id} value={p.givenName} onChange={(e) => setP({ ...p, givenName: e.target.value })} required maxLength={120} />}</Field>
        <Field label={t('mnBirth')}>{(id) => <input id={id} type="date" value={p.birthDate} onChange={(e) => setP({ ...p, birthDate: e.target.value })} required />}</Field>
        <Field label={t('mnGender')}>{(id) => <select id={id} value={p.gender} onChange={(e) => setP({ ...p, gender: e.target.value })}>
          {['female', 'male', 'other', 'unknown'].map((g) => <option key={g} value={g}>{t(`chg.${g}` as Key)}</option>)}</select>}</Field>
        <Field label={t('mnPhone')}>{(id) => <input id={id} value={p.phone} onChange={(e) => setP({ ...p, phone: e.target.value })} pattern="[0-9+ ]{6,20}" />}</Field>
      </Form>
      {reg.status}
      {matched && <p role="status">{t('mnMatched')}</p>}
      {matches && (
        <div aria-live="polite">
          <h3>{t('mnMatches')}</h3>
          {matches.length === 0 ? <p className="muted">{t('mnNoMatches')}</p> : (
            <Table caption={t('mnMatches')} head={[t('mnFamily'), t('mnGiven'), t('mnBirth'), t('mnScore'), t('actions')]}
              rows={matches.map((m) => [m.familyName, m.givenName, day(m.birthDate), m.score.toFixed(2),
                reviewer ? <button key={m.personId} type="button" className="btn small" disabled={reg.busy || !reason} onClick={() => submit({ type: 'SAME', targetPersonId: m.personId, reasonCode: reason })}>{t('mnSame')}</button> : ''])} />)}
          {reviewer ? <>
            <Field label={t('mnReason')}>{(id) => <input id={id} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
            <button type="button" className="btn small" disabled={reg.busy || !reason} onClick={() => submit({ type: 'DIFFERENT', targetPersonId: null, reasonCode: reason })}>{t('mnDifferent')}</button></>
            : <p className="muted">{t('mnNeedsReviewer')}</p>}
        </div>)}
    </>
  );
}

const mnTone = (s: string) => (s === 'APPROVED' ? 'success' : s === 'PROPOSED' ? 'warning' : s === 'REJECTED' ? 'danger' : 'neutral');
/** The next allowed step of an episode, the most urgent first. */
const mnNext = (r: Episode): Key => (r.state === 'PROPOSED' ? 'pgx.mnDecide' : ['CLOSED', 'REJECTED'].includes(r.state) ? 'pgx.doNothing' : (r.events ?? []).some((e) => !e.verification) ? 'pgx.mnCheck' : (r.newbornLinks ?? []).some((l) => !l.review) ? 'pgx.mnLink' : (r.events ?? []).some((e) => e.serviceCode === 'DELIVERY') ? 'pgx.mnAfter' : 'pgx.mnVisit');

export function MaternalWorkspace() {
  const { t, can } = useSession();
  const code = useCode();
  const nav = useNavigate();
  const open = useAction();
  const key = useRequestKey();
  const [registered, setRegistered] = useState<string | null>(null);
  const [e, setE] = useState({ motherId: '', episodeRef: '', expectedDelivery: '', expectedDeliveryBasis: '', facilityRef: '' });
  const remote = useRemote(`${M}/records`);
  const records = usePagedList<Episode>(remote.path);
  const report = useAreaReport<MnReport>('programmesMaternal');
  const day = useDay();
  const submit = async () => {
    const episodeId = key.forContent(e);
    const body = { episodeId, motherId: e.motherId, episodeRef: e.episodeRef, expectedDelivery: e.expectedDelivery || null, expectedDeliveryBasis: e.expectedDelivery ? e.expectedDeliveryBasis : null, facilityRef: e.facilityRef || null };
    const v = await open.run(() => api<Episode>('POST', `${M}/records`, body));
    if (v) { key.done(); nav(paths.record('programmesMaternal', v.episodeId)); }
  };
  return (
    <Page areaKey="programmesMaternal" kind="workspace" title={t('nav.programmesMaternal')} description={t('desc.programmesMaternal')}>
      <AreaStrip areaKey="programmesMaternal" />
      {report && (report.indicators ?? []).length > 0 && <Section title={t('mnRepTitle')}><Bars label={t('mnRepTitle')} bars={cellBars(report.indicators, (c) => t(`mni.${c}` as Key), t('mnRepWithheld'), ['STILLBIRTHS', 'MATERNAL_DEATHS', 'NEONATAL_DEATHS'])} /></Section>}
      <Section title={t('mnList')}>
        <WorkList list={records} remote={remote} caption={t('mnList')} text={(r) => r.episodeRef} emptyTitle={t('pgx.mnNone')} emptyText={t('pgx.mnNoneSay')}
          chips={[{ value: 'DECIDE', label: code('PROPOSED'), test: (r) => r.state === 'PROPOSED' }, { value: 'CHECK', label: t('pgx.toCheck'), test: (r) => (r.events ?? []).some((e) => !e.verification) || (r.newbornLinks ?? []).some((l) => !l.review) }, { value: 'IN', label: t('pgx.inCare'), test: (r) => r.state === 'APPROVED' }, { value: 'END', label: t('pgx.ended'), test: (r) => ['CLOSED', 'REJECTED'].includes(r.state) }]}
          head={[t('mnEpisodeRef'), t('pgx.mother'), t('pgx.expected'), t('mnState'), t('pgx.last'), t('pgx.next'), t('actions')]}
          row={(r) => { const e = [...(r.events ?? [])].sort((x, y) => (x.eventTime ?? '').localeCompare(y.eventTime ?? '')).at(-1); return [<strong key="r">{r.episodeRef}</strong>, r.motherName ?? '—', r.expectedDelivery ? day(r.expectedDelivery) : t('mnEddUnknown'), <StatusBadge key="s" text={code(r.state)} tone={mnTone(r.state)} />,
            e ? <Two key="e" main={`${code(e.serviceCode)}: ${code(e.outcome)}`} sub={day(e.eventTime)} /> : <span key="e" className="muted">{t('pgx.noEntry')}</span>, t(mnNext(r)),
            <Link key={r.episodeId} className="btn small" to={paths.record('programmesMaternal', r.episodeId)}>{t('openRecord')}</Link>]; }} />
      </Section>
      {can('programmes.maternal-health.register') && (
        <Entry title={t('mnRegister')}>
          <PersonForm title={t('mnRegister')} gender="female" onDone={(r) => { setRegistered(r.personId); setE((x) => ({ ...x, motherId: r.personId })); }} />
          {registered && <p role="status">{t('mnRegistered', { id: registered })}</p>}
        </Entry>
      )}
      {can('programmes.maternal-health.record') && (
        <Entry title={t('mnOpen')}>
          <Form busy={open.busy} submitLabel={t('mnOpen')} onSubmit={submit}>
            <Field label={t('mnMother')}>{(id) => <input id={id} value={e.motherId} onChange={(x) => setE({ ...e, motherId: x.target?.value })} required pattern={UUID_RE} />}</Field>
            <Field label={t('mnEpisodeRef')}>{(id) => <input id={id} value={e.episodeRef} onChange={(x) => setE({ ...e, episodeRef: x.target?.value })} required pattern={REF} />}</Field>
            <Field label={t('mnEdd')}>{(id) => <input id={id} type="date" value={e.expectedDelivery} onChange={(x) => setE({ ...e, expectedDelivery: x.target?.value })} />}</Field>
            <Field label={t('mnEddBasis')}>{(id) => <select id={id} value={e.expectedDeliveryBasis} onChange={(x) => setE({ ...e, expectedDeliveryBasis: x.target?.value })} required={!!e.expectedDelivery}>
              <option value="">—</option>{BASES.map((b) => <option key={b} value={b}>{code(b)}</option>)}</select>}</Field>
            <Field label={t('mnFacility')} hint={t('mnFacilityHint')}>{(id) => <input id={id} value={e.facilityRef} onChange={(x) => setE({ ...e, facilityRef: x.target?.value })} pattern="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" />}</Field>
          </Form>
          {open.status}
          <p className="muted pg-note">{t('mnNoDates')}</p>
        </Entry>
      )}
    </Page>
  );
}

export function MaternalRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const code = useCode();
  const day = useDay(), place = usePlaces();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Episode>('GET', `${M}/records/${rid}`), [id]);
  const decide = useAction();
  const review = useAction();
  const link = useAction();
  const add = useAction();
  const refer = useAction();
  const linkKey = useRequestKey();
  const addKey = useRequestKey();
  const referKey = useRequestKey();
  const [current, setCurrent] = useState<Episode | null>(null);
  const [reason, setReason] = useState('SOURCE_CHECKED');
  const [l, setL] = useState({ newbornId: '', evidenceRef: '' });
  const [f, setF] = useState({ serviceCode: 'ANC_VISIT', visitRef: '', newbornId: '', outcome: 'ATTENDED', eventTime: '' });
  const [r, setR] = useState({ reasonCode: 'DANGER_SIGN', destinationRef: '' });
  const v = current ?? rec.data;
  const review_ = can('programmes.maternal-health.review');
  const record_ = can('programmes.maternal-health.record');
  const post = async (act: ReturnType<typeof useAction>, path: string, body: unknown) => {
    const x = await act.run(() => api<Episode>('POST', `${M}/records/${rid}${path}`, body));
    if (x) setCurrent(x);
    return x;
  };
  const submitLink = async () => { if (await post(link, '/newborn-links', { ...l, linkId: linkKey.forContent(l) })) linkKey.done(); };
  const submitEvent = async () => {
    const body = { ...f, eventId: addKey.forContent(f), newbornId: f.serviceCode === 'POSTNATAL_NEWBORN' ? f.newbornId : null, eventTime: new Date(f.eventTime).toISOString() };
    if (await post(add, '/events', body)) addKey.done();
  };
  const submitReferral = async () => { if (await post(refer, '/referrals', { ...r, referralId: referKey.forContent(r) })) referKey.done(); };
  const verifiedNewborns = v ? (v.newbornLinks ?? []).filter((x) => x.review === 'VERIFIED') : [];
  return (
    <Page areaKey="programmesMaternal" kind="record" title={t('recordTitle', { area: t('nav.programmesMaternal') })} recordLabel={v?.episodeRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.episodeRef}>
          <Facts items={[[t('mnState'), <StatusBadge key="s" text={code(v.state)} tone={mnTone(v.state)} />], [t('pgx.mother'), v.motherName], [t('pgx.expected'), v.expectedDelivery ? `${day(v.expectedDelivery)} (${code(v.expectedDeliveryBasis)})` : t('mnEddUnknown')],
            !!v.facilityRef && [t('mnFacility'), place(v.facilityRef)], [t('mnExceptions'), (v.exceptions ?? []).length === 0 ? t('mnNoExceptions') : (v.exceptions ?? []).map(code).join(', ')], [t('mnProposedBy'), <Person key="p">{v.proposedBy}</Person>], [t('mnDefinition'), <Clip key="d">{v.definitionVersion}</Clip>]]} />
          <NextStep>{t(mnNext(v))}</NextStep>
          {review_ && !['CLOSED', 'REJECTED'].includes(v.state) && <div className="pg-reason pg-first"><Field label={t('mnReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field></div>}
          {review_ && v.state === 'PROPOSED' && (
            <span className="row-actions">
              <button className="btn" disabled={decide.busy} onClick={() => post(decide, '/decision', { decision: 'APPROVED', reasonCode: reason })}>{t('mnApprove')}</button>
              <button className="btn" disabled={decide.busy} onClick={() => post(decide, '/decision', { decision: 'REJECTED', reasonCode: reason })}>{t('mnRejectEpisode')}</button>
            </span>)}
          {review_ && v.state === 'APPROVED' && <ConfirmButton className="btn" label={t('mnClose')} disabled={decide.busy} onConfirm={() => post(decide, '/decision', { decision: 'CLOSED', reasonCode: reason })} />}
          {decide.status}
        </Section>
        {record_ && v.state === 'APPROVED' && <Entry title={t('mnRecord')} open={!(v.events ?? []).some((e) => !e.verification)}>
            <Form busy={add.busy} submitLabel={t('mnRecord')} onSubmit={submitEvent}>
              <Field label={t('mnService')}>{(fid) => <select id={fid} value={f.serviceCode} onChange={(e) => setF({ ...f, serviceCode: e.target.value, outcome: OUTCOMES[e.target.value][0] })}>
                {Object.keys(OUTCOMES).map((k) => <option key={k} value={k}>{code(k)}</option>)}</select>}</Field>
              {f.serviceCode === 'POSTNATAL_NEWBORN' && <Field label={t('mnNewborn')}>{(fid) => <select id={fid} value={f.newbornId} onChange={(e) => setF({ ...f, newbornId: e.target.value })} required>
                <option value="">—</option>{verifiedNewborns.map((x) => <option key={x.newbornId} value={x.newbornId}>{x.newbornName}</option>)}</select>}</Field>}
              <Field label={t('mnVisit')}>{(fid) => <input id={fid} value={f.visitRef} onChange={(e) => setF({ ...f, visitRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('mnOutcome')}>{(fid) => <select id={fid} value={f.outcome} onChange={(e) => setF({ ...f, outcome: e.target.value })}>
                {OUTCOMES[f.serviceCode].map((x) => <option key={x} value={x}>{code(x)}</option>)}</select>}</Field>
              <Field label={t('mnTime')}>{(fid) => <input id={fid} type="datetime-local" value={f.eventTime} onChange={(e) => setF({ ...f, eventTime: e.target.value })} required />}</Field>
            </Form>
        </Entry>}
        {add.status}
        {record_ && v.state === 'APPROVED' && <Entry title={t('pgx.mnNewborn')}>
            <PersonForm title={t('mnRegisterNewborn')} gender="unknown" onDone={(x) => setL((y) => ({ ...y, newbornId: x.personId }))} />
            <Form busy={link.busy} submitLabel={t('mnLink')} onSubmit={submitLink}>
              <Field label={t('mnNewborn')}>{(fid) => <input id={fid} value={l.newbornId} onChange={(e) => setL({ ...l, newbornId: e.target.value })} required pattern={UUID_RE} />}</Field>
              <Field label={t('mnEvidence')}>{(fid) => <input id={fid} value={l.evidenceRef} onChange={(e) => setL({ ...l, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
            {link.status}
          <p className="muted pg-note">{t('mnNewbornNote')}</p>
        </Entry>}
        {v.state === 'APPROVED' && <Entry title={t('mnRefer')}>
            <Form busy={refer.busy} submitLabel={t('mnRefer')} onSubmit={submitReferral}>
              <Field label={t('mnReason')}>{(fid) => <input id={fid} value={r.reasonCode} onChange={(e) => setR({ ...r, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
              <Field label={t('mnDestination')}>{(fid) => <input id={fid} value={r.destinationRef} onChange={(e) => setR({ ...r, destinationRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
        </Entry>}
        {refer.status}
        <Section title={t('mnEvents')}>
          {(v.events ?? []).length === 0 ? <p className="muted">{t('mnNoEvents')}</p> : (
            <Table caption={t('mnEvents')} head={[t('mnService'), t('mnVisit'), t('mnOutcome'), t('mnTime'), t('mnReview')]}
              rows={[...(v.events ?? [])].sort((x, y) => Number(!!x.verification) - Number(!!y.verification) || (y.eventTime ?? '').localeCompare(x.eventTime ?? '')).map((x) => [code(x.serviceCode), <Clip key="v">{x.visitRef}</Clip>, code(x.outcome), when(x.eventTime, lang),
                x.verification ? <StatusBadge key="s" text={code(x.verification)} tone={x.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : review_ ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'VERIFIED', reasonCode: reason })}>{t('mnVerify')}</button>
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'REJECTED', reasonCode: reason })}>{t('mnReject')}</button></span>
                    : <StatusBadge key="p" text={t('mnPending')} tone={toneOf('PENDING')} />])} />)}
        </Section>
        <Section title={t('mnNewborns')}>
          {(v.newbornLinks ?? []).length === 0 ? <p className="muted">{t('mnNoNewborns')}</p> : (
            <Table caption={t('mnNewborns')} head={[t('mnNewborn'), t('mnBirth'), t('mnEvidence'), t('mnReview')]}
              rows={(v.newbornLinks ?? []).map((x) => [x.newbornName, day(x.newbornBirthDate), <Clip key="e">{x.evidenceRef}</Clip>,
                x.review ? <StatusBadge key="s" text={code(x.review)} tone={x.review === 'VERIFIED' ? 'success' : 'danger'} />
                  : review_ ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'VERIFIED', reasonCode: reason })}>{t('mnVerify')}</button>
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'REJECTED', reasonCode: reason })}>{t('mnReject')}</button></span>
                    : <StatusBadge key="p" text={t('mnPending')} tone={toneOf('PENDING')} />])} />)}
          {review.status}
        </Section>
        <Section title={t('mnReferrals')}>
          {(v.referrals ?? []).length === 0 ? <p className="muted">{t('mnNoReferrals')}</p> : (
            <Table caption={t('mnReferrals')} head={[t('mnReason'), t('mnDestination'), t('mnTime')]}
              rows={(v.referrals ?? []).map((x) => [label(STATE_LABELS, x.reasonCode, lang), place(x.destinationRef), when(x.occurredAt, lang)])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function MaternalReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<MnReport>('GET', `${M}/report`));
  return (
    <Page areaKey="programmesMaternal" kind="reports" title={t('reportsTitle', { area: t('nav.programmesMaternal') })}>
      <ExportCsv path={`${M}/report/export`} filename="maternal-health-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('mnRepTitle')}>
          <div className="pg-report-chart"><Bars label={t('mnRepTitle')} bars={cellBars(r.indicators, (c) => t(`mni.${c}` as Key), t('mnRepWithheld'), ['STILLBIRTHS', 'MATERNAL_DEATHS', 'NEONATAL_DEATHS'])} /></div>
          <Table caption={t('mnRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.indicators ?? []).map((c) => [t(`mni.${c.indicator}` as Key), c.suppressed ? t('mnRepWithheld') : String(c.value)]),
            [t('mnRepUnverified'), String(r.unverifiedEvents)], [t('mnRepLinks'), String(r.unverifiedNewbornLinks)], [t('mnRepReferrals'), String(r.referrals)],
            [t('mnRepEddUnknown'), String(r.expectedDeliveryUnknown)],
            [t('mnRepVersion'), r.definitionVersion ?? t('repNoData')], [t('mnRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
          <p className="muted pg-note">{t('mnRepHelp')}</p>
        </Section>)}</Async>
    </Page>
  );
}
