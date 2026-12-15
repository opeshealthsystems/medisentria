import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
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
          {['female', 'male', 'other', 'unknown'].map((g) => <option key={g} value={g}>{g}</option>)}</select>}</Field>
        <Field label={t('mnPhone')}>{(id) => <input id={id} value={p.phone} onChange={(e) => setP({ ...p, phone: e.target.value })} pattern="[0-9+ ]{6,20}" />}</Field>
      </Form>
      {reg.status}
      {matched && <p role="status">{t('mnMatched')}</p>}
      {matches && (
        <div aria-live="polite">
          <h3>{t('mnMatches')}</h3>
          {matches.length === 0 ? <p className="muted">{t('mnNoMatches')}</p> : (
            <Table caption={t('mnMatches')} head={[t('mnFamily'), t('mnGiven'), t('mnBirth'), t('mnScore'), t('actions')]}
              rows={matches.map((m) => [m.familyName, m.givenName, m.birthDate, m.score.toFixed(2),
                reviewer ? <button key={m.personId} type="button" className="btn small" disabled={reg.busy || !reason} onClick={() => submit({ type: 'SAME', targetPersonId: m.personId, reasonCode: reason })}>{t('mnSame')}</button> : ''])} />)}
          {reviewer ? <>
            <Field label={t('mnReason')}>{(id) => <input id={id} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
            <button type="button" className="btn small" disabled={reg.busy || !reason} onClick={() => submit({ type: 'DIFFERENT', targetPersonId: null, reasonCode: reason })}>{t('mnDifferent')}</button></>
            : <p className="muted">{t('mnNeedsReviewer')}</p>}
        </div>)}
    </>
  );
}

export function MaternalWorkspace() {
  const { t, can } = useSession();
  const code = useCode();
  const nav = useNavigate();
  const open = useAction();
  const key = useRequestKey();
  const [registered, setRegistered] = useState<string | null>(null);
  const [e, setE] = useState({ motherId: '', episodeRef: '', expectedDelivery: '', expectedDeliveryBasis: '', facilityRef: '' });
  const records = usePagedList<Episode>(`${M}/records`);
  const submit = async () => {
    const episodeId = key.forContent(e);
    const body = { episodeId, motherId: e.motherId, episodeRef: e.episodeRef, expectedDelivery: e.expectedDelivery || null, expectedDeliveryBasis: e.expectedDelivery ? e.expectedDeliveryBasis : null, facilityRef: e.facilityRef || null };
    const v = await open.run(() => api<Episode>('POST', `${M}/records`, body));
    if (v) { key.done(); nav(paths.record('programmesMaternal', v.episodeId)); }
  };
  return (
    <Page areaKey="programmesMaternal" kind="workspace" title={t('nav.programmesMaternal')} description={t('desc.programmesMaternal')}>
      {can('programmes.maternal-health.register') && (
        <Section title={t('mnRegister')}>
          <PersonForm title={t('mnRegister')} gender="female" onDone={(r) => { setRegistered(r.personId); setE((x) => ({ ...x, motherId: r.personId })); }} />
          {registered && <p role="status">{t('mnRegistered', { id: registered })}</p>}
        </Section>
      )}
      {can('programmes.maternal-health.record') && (
        <Section title={t('mnOpen')}>
          <p className="muted">{t('mnNoDates')}</p>
          <Form busy={open.busy} submitLabel={t('mnOpen')} onSubmit={submit}>
            <Field label={t('mnMother')}>{(id) => <input id={id} value={e.motherId} onChange={(x) => setE({ ...e, motherId: x.target?.value })} required pattern={UUID_RE} />}</Field>
            <Field label={t('mnEpisodeRef')}>{(id) => <input id={id} value={e.episodeRef} onChange={(x) => setE({ ...e, episodeRef: x.target?.value })} required pattern={REF} />}</Field>
            <Field label={t('mnEdd')}>{(id) => <input id={id} type="date" value={e.expectedDelivery} onChange={(x) => setE({ ...e, expectedDelivery: x.target?.value })} />}</Field>
            <Field label={t('mnEddBasis')}>{(id) => <select id={id} value={e.expectedDeliveryBasis} onChange={(x) => setE({ ...e, expectedDeliveryBasis: x.target?.value })} required={!!e.expectedDelivery}>
              <option value="">—</option>{BASES.map((b) => <option key={b} value={b}>{code(b)}</option>)}</select>}</Field>
            <Field label={t('mnFacility')} hint={t('mnFacilityHint')}>{(id) => <input id={id} value={e.facilityRef} onChange={(x) => setE({ ...e, facilityRef: x.target?.value })} pattern="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" />}</Field>
          </Form>
          {open.status}
        </Section>
      )}
      <Section title={t('mnList')}>
        <Async load={records}>{(rows) => (
          <Table paged caption={t('mnList')} head={[t('mnEpisodeRef'), t('mnState'), t('mnExceptions'), t('actions')]}
            rows={rows.map((r) => [r.episodeRef, <StatusBadge key="s" text={code(r.state)} tone={toneOf(r.state)} />,
              (r.exceptions ?? []).length === 0 ? t('mnNoExceptions') : (r.exceptions ?? []).map(code).join(', '),
              <Link key={r.episodeId} className="btn small" to={paths.record('programmesMaternal', r.episodeId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={records} count={records.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function MaternalRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const code = useCode();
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
          <dl className="facts">
            <dt>{t('mnState')}</dt><dd><StatusBadge text={code(v.state)} tone={toneOf(v.state)} /></dd>
            <dt>{t('mnMother')}</dt><dd>{v.motherName}</dd>
            <dt>{t('mnEdd')}</dt><dd>{v.expectedDelivery ? `${v.expectedDelivery} (${code(v.expectedDeliveryBasis)})` : t('mnEddUnknown')}</dd>
            <dt>{t('mnDefinition')}</dt><dd>{v.definitionVersion}</dd>
            <dt>{t('mnProposedBy')}</dt><dd>{v.proposedBy}</dd>
            <dt>{t('mnExceptions')}</dt><dd>{(v.exceptions ?? []).length === 0 ? t('mnNoExceptions') : (v.exceptions ?? []).map(code).join(', ')}</dd>
          </dl>
          {review_ && <Field label={t('mnReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>}
          {review_ && v.state === 'PROPOSED' && (
            <span className="row-actions">
              <button className="btn" disabled={decide.busy} onClick={() => post(decide, '/decision', { decision: 'APPROVED', reasonCode: reason })}>{t('mnApprove')}</button>
              <button className="btn" disabled={decide.busy} onClick={() => post(decide, '/decision', { decision: 'REJECTED', reasonCode: reason })}>{t('mnRejectEpisode')}</button>
            </span>)}
          {review_ && v.state === 'APPROVED' && <ConfirmButton className="btn" label={t('mnClose')} disabled={decide.busy} onConfirm={() => post(decide, '/decision', { decision: 'CLOSED', reasonCode: reason })} />}
          {decide.status}
        </Section>
        <Section title={t('mnNewborns')}>
          <p className="muted">{t('mnNewbornNote')}</p>
          {(v.newbornLinks ?? []).length === 0 ? <p className="muted">{t('mnNoNewborns')}</p> : (
            <Table caption={t('mnNewborns')} head={[t('mnNewborn'), t('mnBirth'), t('mnEvidence'), t('mnReview')]}
              rows={(v.newbornLinks ?? []).map((x) => [x.newbornName, x.newbornBirthDate, x.evidenceRef,
                x.review ? <StatusBadge key="s" text={code(x.review)} tone={x.review === 'VERIFIED' ? 'success' : 'danger'} />
                  : review_ ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'VERIFIED', reasonCode: reason })}>{t('mnVerify')}</button>
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/newborn-links/${encodeURIComponent(x.linkId)}/review`, { decision: 'REJECTED', reasonCode: reason })}>{t('mnReject')}</button></span>
                    : <StatusBadge key="p" text={t('mnPending')} tone={toneOf('PENDING')} />])} />)}
          {review.status}
          {record_ && v.state === 'APPROVED' && (<>
            <PersonForm title={t('mnRegisterNewborn')} gender="unknown" onDone={(x) => setL((y) => ({ ...y, newbornId: x.personId }))} />
            <Form busy={link.busy} submitLabel={t('mnLink')} onSubmit={submitLink}>
              <Field label={t('mnNewborn')}>{(fid) => <input id={fid} value={l.newbornId} onChange={(e) => setL({ ...l, newbornId: e.target.value })} required pattern={UUID_RE} />}</Field>
              <Field label={t('mnEvidence')}>{(fid) => <input id={fid} value={l.evidenceRef} onChange={(e) => setL({ ...l, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
            {link.status}
          </>)}
        </Section>
        <Section title={t('mnEvents')}>
          {(v.events ?? []).length === 0 ? <p className="muted">{t('mnNoEvents')}</p> : (
            <Table caption={t('mnEvents')} head={[t('mnService'), t('mnVisit'), t('mnOutcome'), t('mnTime'), t('mnReview')]}
              rows={(v.events ?? []).map((x) => [code(x.serviceCode), x.visitRef, code(x.outcome), when(x.eventTime, lang),
                x.verification ? <StatusBadge key="s" text={code(x.verification)} tone={x.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : review_ ? <span key="a" className="row-actions">
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'VERIFIED', reasonCode: reason })}>{t('mnVerify')}</button>
                    <button className="btn small" disabled={review.busy} onClick={() => post(review, `/events/${encodeURIComponent(x.eventId)}/verification`, { decision: 'REJECTED', reasonCode: reason })}>{t('mnReject')}</button></span>
                    : <StatusBadge key="p" text={t('mnPending')} tone={toneOf('PENDING')} />])} />)}
          {record_ && v.state === 'APPROVED' && (
            <Form busy={add.busy} submitLabel={t('mnRecord')} onSubmit={submitEvent}>
              <Field label={t('mnService')}>{(fid) => <select id={fid} value={f.serviceCode} onChange={(e) => setF({ ...f, serviceCode: e.target.value, outcome: OUTCOMES[e.target.value][0] })}>
                {Object.keys(OUTCOMES).map((k) => <option key={k} value={k}>{code(k)}</option>)}</select>}</Field>
              {f.serviceCode === 'POSTNATAL_NEWBORN' && <Field label={t('mnNewborn')}>{(fid) => <select id={fid} value={f.newbornId} onChange={(e) => setF({ ...f, newbornId: e.target.value })} required>
                <option value="">—</option>{verifiedNewborns.map((x) => <option key={x.newbornId} value={x.newbornId}>{x.newbornName}</option>)}</select>}</Field>}
              <Field label={t('mnVisit')}>{(fid) => <input id={fid} value={f.visitRef} onChange={(e) => setF({ ...f, visitRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('mnOutcome')}>{(fid) => <select id={fid} value={f.outcome} onChange={(e) => setF({ ...f, outcome: e.target.value })}>
                {OUTCOMES[f.serviceCode].map((x) => <option key={x} value={x}>{code(x)}</option>)}</select>}</Field>
              <Field label={t('mnTime')}>{(fid) => <input id={fid} type="datetime-local" value={f.eventTime} onChange={(e) => setF({ ...f, eventTime: e.target.value })} required />}</Field>
            </Form>)}
          {add.status}
        </Section>
        <Section title={t('mnReferrals')}>
          {(v.referrals ?? []).length === 0 ? <p className="muted">{t('mnNoReferrals')}</p> : (
            <Table caption={t('mnReferrals')} head={[t('mnReason'), t('mnDestination'), t('mnTime')]}
              rows={(v.referrals ?? []).map((x) => [x.reasonCode, x.destinationRef, when(x.occurredAt, lang)])} />)}
          {v.state === 'APPROVED' && (
            <Form busy={refer.busy} submitLabel={t('mnRefer')} onSubmit={submitReferral}>
              <Field label={t('mnReason')}>{(fid) => <input id={fid} value={r.reasonCode} onChange={(e) => setR({ ...r, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
              <Field label={t('mnDestination')}>{(fid) => <input id={fid} value={r.destinationRef} onChange={(e) => setR({ ...r, destinationRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>)}
          {refer.status}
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
      <p className="muted">{t('mnRepHelp')}</p>
      <ExportCsv path={`${M}/report/export`} filename="maternal-health-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('mnRepTitle')}>
          <Table caption={t('mnRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.indicators ?? []).map((c) => [t(`mni.${c.indicator}` as Key), c.suppressed ? t('mnRepWithheld') : String(c.value)]),
            [t('mnRepUnverified'), String(r.unverifiedEvents)], [t('mnRepLinks'), String(r.unverifiedNewbornLinks)], [t('mnRepReferrals'), String(r.referrals)],
            [t('mnRepEddUnknown'), String(r.expectedDeliveryUnknown)],
            [t('mnRepVersion'), r.definitionVersion ?? t('repNoData')], [t('mnRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
        </Section>)}</Async>
    </Page>
  );
}
