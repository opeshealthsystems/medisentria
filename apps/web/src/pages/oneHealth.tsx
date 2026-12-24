import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { FilterBar, Async, EmptyState, Field, Form, Notice, Section, StatusBadge, Table, useAction, useRequestKey, uuid, when, Pager } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, drawable, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { codeText, who } from '../names';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
import { refText } from '../format';
import { OneHealthAlerts } from './oneHealthAlerts';

interface Validation { decision: string; confidence: string | null; reasonCode: string; actor: string; at: string }
interface Referral { referralId: string; authority: string; authorityRef: string; actor: string; at: string; dispatch: string | null; dispatchAttempts: number }
interface IncidentLink { incidentId: string; incidentRef: string; actor: string; at: string }
interface Feedback { feedbackId: string; referralId: string; outcome: string; feedbackRef: string; actor: string; at: string }
interface Signal {
  signalId: string; signalRef: string; sector: string; sourceRef: string; signalType: string; areaCode: string; areaName: string; areaLevel: string; observedAt: string; claimedConfidence: string;
  evidenceRef: string; labResultId: string | null; status: string; humanCaseAttribution: string; validation: Validation | null; referrals: Referral[]; incidents: IncidentLink[]; feedback: Feedback[];
  capturedBy: string; createdAt: string;
}
interface Figure { key: string; value: number | null; status: string }
interface Rep { definitionVersion: string; sourceWatermark: string | null; freshness: string; figures: Figure[]; bySectorAndStatus: { sector: string; status: string; signals: number | null; suppressed: boolean }[] }

const V = '/surveillance/one-health';
const AREA = 'surveillanceOneHealth';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const SECTORS = ['HUMAN', 'ANIMAL', 'PLANT', 'ENVIRONMENT'];
const CONF = ['LOW', 'MEDIUM', 'HIGH'];
const STATUSES = ['CAPTURED', 'VALIDATED', 'REJECTED', 'REFERRED', 'LINKED', 'FEEDBACK_RECEIVED'];
const AUTHORITIES = ['ANIMAL_HEALTH', 'ENVIRONMENT', 'AGRICULTURE', 'WILDLIFE', 'HUMAN_HEALTH', 'WATER'];
const FEEDBACK = ['CONFIRMED', 'NOT_CONFIRMED', 'ACTION_TAKEN', 'NO_ACTION_NEEDED'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'FEEDBACK_RECEIVED' || s === 'LINKED' ? 'success' : s === 'CAPTURED' ? 'warning' : s === 'REJECTED' ? 'danger' : 'info') as 'success' | 'warning' | 'info' | 'danger';
const STEP: Record<string, string> = { CAPTURED: 'VALIDATE', VALIDATED: 'REFER', REFERRED: 'ANSWER' };
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`ohs.${s}` as Key)} tone={tone(s)} />; }

function CaptureForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ signalRef: '', sector: 'ANIMAL', sourceRef: '', signalType: '', areaCode: '', observedAt: '', confidence: 'LOW', evidenceRef: '', labResultId: '' });
  const go = async () => {
    const signalId = key.forContent(f);
    const body = { ...f, signalId, observedAt: new Date(f.observedAt).toISOString(), labResultId: f.labResultId || null };
    const v = await act.run(() => api<Signal>('POST', `${V}/signals`, body));
    if (v) { key.done(); onDone(v.signalId); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('ohCaptureDo')} onSubmit={go}>
      <Field label={t('ohRef')}>{(id) => <input id={id} value={f.signalRef} onChange={(e) => setF({ ...f, signalRef: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('ohSector')}>{(id) => (
        <select id={id} value={f.sector} onChange={(e) => setF({ ...f, sector: e.target.value })}>{SECTORS.map((s) => <option key={s} value={s}>{t(`ohsec.${s}` as Key)}</option>)}</select>)}</Field>
      <Field label={t('ohSource')}>{(id) => <input id={id} value={f.sourceRef} onChange={(e) => setF({ ...f, sourceRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('ohType')}>{(id) => <input id={id} value={f.signalType} onChange={(e) => setF({ ...f, signalType: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('ohArea')}>{(id) => <input id={id} value={f.areaCode} onChange={(e) => setF({ ...f, areaCode: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('ohObserved')}>{(id) => <input id={id} type="datetime-local" value={f.observedAt} onChange={(e) => setF({ ...f, observedAt: e.target.value })} required />}</Field>
      <Field label={t('ohConfidence')}>{(id) => (
        <select id={id} value={f.confidence} onChange={(e) => setF({ ...f, confidence: e.target.value })}>{CONF.map((c) => <option key={c} value={c}>{t(`ohc.${c}` as Key)}</option>)}</select>)}</Field>
      <Field label={t('ohEvidence')}>{(id) => <input id={id} value={f.evidenceRef} onChange={(e) => setF({ ...f, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('ohLab')}>{(id) => <input id={id} value={f.labResultId} onChange={(e) => setF({ ...f, labResultId: e.target.value })} pattern="[0-9a-fA-F\-]{36}" />}</Field>
    </Form>
  );
}

export function OneHealthWorkspace() {
  const { t, can, lang } = useSession();
  const nav = useNavigate();
  const [flt, setFlt] = useState({ status: '', areaCode: '', from: '', to: '' });
  const [q, setQ] = useState(flt);
  const qs = new URLSearchParams();
  if (q.status) qs.set('status', q.status);
  if (q.areaCode) qs.set('areaCode', q.areaCode);
  if (q.from) qs.set('from', new Date(q.from).toISOString());
  if (q.to) qs.set('to', new Date(q.to).toISOString());
  const query = qs.toString();
  const list = usePagedList<Signal>(`${V}/signals${query ? `?${query}` : ''}`, 15);
  return (
    <Page areaKey={AREA} kind="workspace" title={t('nav.surveillanceOneHealth')} description={t('desc.surveillanceOneHealth')}>
      <ReportTop<Rep> areaKey={AREA} charts={(r) => ohCharts(r, t)} />
      {can('surveillance.one-health.alerts.read') && <OneHealthAlerts />}
      <Section title={t('ohSignals')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setQ(flt); }}>
          <Field label={t('ohStatus')}>{(id) => (
            <select id={id} value={flt.status} onChange={(e) => setFlt({ ...flt, status: e.target.value })}><option value="">{t('ohAny')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`ohs.${s}` as Key)}</option>)}</select>)}</Field>
          <Field label={t('ohArea')}>{(id) => <input id={id} value={flt.areaCode} onChange={(e) => setFlt({ ...flt, areaCode: e.target.value })} pattern={CODE} />}</Field>
          <Field label={t('ohFrom')}>{(id) => <input id={id} type="date" value={flt.from} onChange={(e) => setFlt({ ...flt, from: e.target.value })} />}</Field>
          <Field label={t('ohTo')}>{(id) => <input id={id} type="date" value={flt.to} onChange={(e) => setFlt({ ...flt, to: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn small">{t('ohFilterDo')}</button></div>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? (query ? <p className="muted">{t('filterNoMatch')}</p> : <EmptyState title={t('sv.emptyOh')}>{t('sv.emptyOhText')}</EmptyState>) : (
          <Table paged caption={t('ohSignals')} head={[t('ohRef'), t('ohSector'), t('ohType'), t('sv.place'), t('ohObserved'), t('ohStatus'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [<Clip key="r">{x.signalRef}</Clip>, t(`ohsec.${x.sector}` as Key), codeText(x.signalType, lang), <span key="p" title={x.areaCode}>{x.areaName}</span>, <When key="w17" at={x.observedAt} />, <Stage key="s" s={x.status} />, <Step key="n" of={STEP[x.status]} />,
              <Link key={x.signalId} className="btn small" to={paths.record(AREA, x.signalId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('surveillance.one-health.capture') && <Entry title={t('ohCaptureTitle')}><CaptureForm onDone={(id) => nav(paths.record(AREA, id))} /></Entry>}
      <Foot>{t('ohNote')}</Foot>
    </Page>
  );
}

/** Signals by sector and by stage. When any part of a total is withheld the total is a word, never a smaller number. */
const ohCharts = (r: Rep, t: ReturnType<typeof useSession>['t']): Chart[] => {
  const by = (key: 'sector' | 'status', of: string) => { const cells = (r.bySectorAndStatus ?? []).filter((b) => b[key] === of); const hidden = cells.some((b) => b.suppressed); return { value: hidden ? null : cells.reduce((a, b) => a + (b.signals ?? 0), 0), text: hidden ? t('ohfs.SUPPRESSED') : undefined }; };
  if ((r.bySectorAndStatus ?? []).length === 0) return [];
  return [
    { title: t('sv.sectors'), bars: SECTORS.map((s) => ({ label: t(`ohsec.${s}` as Key), ...by('sector', s) })) },
    { title: t('sv.ohStates'), bars: STATUSES.map((s) => ({ label: t(`ohs.${s}` as Key), ...by('status', s), tone: s === 'CAPTURED' ? 'wait' as const : undefined })) },
  ];
};

export function OneHealthRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const sid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Signal>('GET', `${V}/signals/${sid}`), [id]);
  const step = useAction();
  const refKey = useRequestKey();
  const fbKey = useRequestKey();
  const [cur, setCur] = useState<Signal | null>(null);
  const [val, setVal] = useState({ decision: 'VALIDATED', confidence: 'MEDIUM', reasonCode: '' });
  const [ref, setRef] = useState({ authority: 'ANIMAL_HEALTH', authorityRef: '' });
  const [incident, setIncident] = useState('');
  const [fb, setFb] = useState({ referralId: '', outcome: 'CONFIRMED', feedbackRef: '' });
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<Signal>('POST', `${V}/signals/${sid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  const validated = v?.validation?.decision === 'VALIDATED';
  return (
    <Page areaKey={AREA} kind="record" title={t('recordTitle', { area: t('nav.surveillanceOneHealth') })} recordLabel={v ? `${v.signalRef} · ${codeText(v.signalType, lang)}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.signalRef} · ${codeText(v.signalType, lang)}`}>
          <dl className="facts sb-facts">
            <div><dt>{t('ohStatus')}</dt><dd><Stage s={v.status} /></dd></div>
            <div><dt>{t('ohSector')}</dt><dd>{t(`ohsec.${v.sector}` as Key)}</dd></div>
            <div><dt>{t('ohSource')}</dt><dd><Clip>{refText(v.sourceRef)}</Clip></dd></div>
            <div><dt>{t('ohArea')}</dt><dd>{v.areaName} ({v.areaCode}) · {t(`ohlvl.${v.areaLevel}` as Key)}</dd></div>
            <div><dt>{t('ohObserved')}</dt><dd>{when(v.observedAt, lang)}</dd></div>
            <div><dt>{t('ohClaimed')}</dt><dd>{t(`ohc.${v.claimedConfidence}` as Key)}</dd></div>
            <div><dt>{t('ohEvidence')}</dt><dd><Clip>{refText(v.evidenceRef)}</Clip></dd></div>
            <div><dt>{t('ohLab')}</dt><dd>{v.labResultId && can('surveillance.laboratory.read') ? <Link to={paths.record('surveillanceLaboratory', v.labResultId)}>{t('sv.openResult')}</Link> : <Clip>{v.labResultId}</Clip>}</dd></div>
            <div><dt>{t('ohValidated')}</dt><dd>{v.validation ? `${t(`ohs.${v.validation?.decision}` as Key)}${v.validation?.confidence ? ` · ${t(`ohc.${v.validation?.confidence}` as Key)}` : ''} · ${who(v.validation?.actor)}` : '—'}</dd></div>
            <div><dt>{t('ohAttribution')}</dt><dd>{t('ohAttributionNone')}</dd></div>
            <div><dt>{t('ohCapturedBy')}</dt><dd>{who(v.capturedBy)}</dd></div>
          </dl>
          {step.status}
        </Section>
        {can('surveillance.one-health.validate') && !v.validation && subject !== v.capturedBy && (
          <Section title={t('ohValidate')}>
            <Form busy={step.busy} submitLabel={t('ohValidateDo')} onSubmit={() => send('validation', { decision: val.decision, confidence: val.decision === 'VALIDATED' ? val.confidence : null, reasonCode: val.reasonCode })}>
              <Field label={t('ohDecision')}>{(fid) => (
                <select id={fid} value={val.decision} onChange={(e) => setVal({ ...val, decision: e.target.value })}><option value="VALIDATED">{t('ohs.VALIDATED')}</option><option value="REJECTED">{t('ohs.REJECTED')}</option></select>)}</Field>
              {val.decision === 'VALIDATED' && <Field label={t('ohConfidence')}>{(fid) => (
                <select id={fid} value={val.confidence} onChange={(e) => setVal({ ...val, confidence: e.target.value })}>{CONF.map((c) => <option key={c} value={c}>{t(`ohc.${c}` as Key)}</option>)}</select>)}</Field>}
              <Field label={t('ohReason')}>{(fid) => <input id={fid} value={val.reasonCode} onChange={(e) => setVal({ ...val, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          </Section>)}
        {!v.validation && subject === v.capturedBy && <Notice kind="info">{t('ohOwnSignal')}</Notice>}
        <Section title={t('ohReferrals')}>
          {(v.referrals ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ohReferrals')} head={[t('ohAuthority'), t('ohAuthorityRef'), t('ohBy'), t('ohAt'), t('ohDispatch'), t('actions')]}
              rows={(v.referrals ?? []).map((r) => [t(`oha.${r.authority}` as Key), r.authorityRef, who(r.actor), <When key="w18" at={r.at} />,
                r.dispatch ? `${t(`ohd.${r.dispatch}` as Key)} (${r.dispatchAttempts})` : t('ohNotSent'),
                can('surveillance.one-health.refer') && r.dispatch !== 'ACCEPTED'
                  ? <button key="d" className="btn small" disabled={step.busy} onClick={() => send(`referrals/${encodeURIComponent(r.referralId)}/dispatch`, { attemptId: uuid() })}>{r.dispatch ? t('ohDispatchRetry') : t('ohDispatchDo')}</button> : ''])} />)}
          {can('surveillance.one-health.refer') && validated && (
            <Form busy={step.busy} submitLabel={t('ohReferDo')} onSubmit={() => send('referrals', { referralId: refKey.forContent(ref), ...ref }, () => { refKey.done(); setRef({ authority: 'ANIMAL_HEALTH', authorityRef: '' }); })}>
              <Field label={t('ohAuthority')}>{(fid) => (
                <select id={fid} value={ref.authority} onChange={(e) => setRef({ ...ref, authority: e.target.value })}>{AUTHORITIES.map((a) => <option key={a} value={a}>{t(`oha.${a}` as Key)}</option>)}</select>)}</Field>
              <Field label={t('ohAuthorityRef')}>{(fid) => <input id={fid} value={ref.authorityRef} onChange={(e) => setRef({ ...ref, authorityRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>)}
        </Section>
        <Section title={t('ohIncidents')}>
          {(v.incidents ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ohIncidents')} head={[t('ohIncident'), t('ohBy'), t('ohAt')]} rows={(v.incidents ?? []).map((l) => [l.incidentRef, who(l.actor), <When key="w19" at={l.at} />])} />)}
          {can('surveillance.one-health.link') && validated && (
            <Entry title={t('sv.linkIncident')}><Form busy={step.busy} submitLabel={t('ohLinkDo')} onSubmit={() => send('incidents', { incidentId: incident }, () => setIncident(''))}>
              <Field label={t('ohIncidentId')}>{(fid) => <input id={fid} value={incident} onChange={(e) => setIncident(e.target.value)} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
            </Form></Entry>)}
        </Section>
        <Section title={t('ohFeedback')}>
          {(v.feedback ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('ohFeedback')} head={[t('ohAuthority'), t('ohOutcome'), t('ohFeedbackRef'), t('ohAt')]}
              rows={(v.feedback ?? []).map((f) => [t(`oha.${(v.referrals ?? []).find((r) => r.referralId === f.referralId)?.authority ?? 'HUMAN_HEALTH'}` as Key), t(`ohf.${f.outcome}` as Key), f.feedbackRef, <When key="w20" at={f.at} />])} />)}
          {can('surveillance.one-health.refer') && (v.referrals ?? []).length > 0 && (
            <Form busy={step.busy} submitLabel={t('ohFeedbackDo')} onSubmit={() => send('feedback', { feedbackId: fbKey.forContent(fb), referralId: fb.referralId || v.referrals?.[0].referralId, outcome: fb.outcome, feedbackRef: fb.feedbackRef }, () => { fbKey.done(); setFb({ referralId: '', outcome: 'CONFIRMED', feedbackRef: '' }); })}>
              <Field label={t('ohAuthority')}>{(fid) => (
                <select id={fid} value={fb.referralId || v.referrals?.[0].referralId} onChange={(e) => setFb({ ...fb, referralId: e.target.value })}>{(v.referrals ?? []).map((r) => <option key={r.referralId} value={r.referralId}>{t(`oha.${r.authority}` as Key)}</option>)}</select>)}</Field>
              <Field label={t('ohOutcome')}>{(fid) => (
                <select id={fid} value={fb.outcome} onChange={(e) => setFb({ ...fb, outcome: e.target.value })}>{FEEDBACK.map((o) => <option key={o} value={o}>{t(`ohf.${o}` as Key)}</option>)}</select>)}</Field>
              <Field label={t('ohFeedbackRef')}>{(fid) => <input id={fid} value={fb.feedbackRef} onChange={(e) => setFb({ ...fb, feedbackRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>)}
        </Section>
      </>)}
    </Page>
  );
}

export function OneHealthReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${V}/report`));
  return (
    <Page areaKey={AREA} kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceOneHealth') })}>
      <Async load={r}>{(x) => (<>
        <Side>{ohCharts(x, t).filter(drawable).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Side><Section title={t('ohRepSummary')}>
          <p className="muted">{t('ohRepFresh', { fresh: t(`ohfr.${x.freshness}` as Key), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' })} · {x.definitionVersion}</p>
          <Table caption={t('ohRepSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={(x.figures ?? []).map((f) => [t(`ohfig.${f.key}` as Key), f.status === 'OK' ? String(f.value) : t(`ohfs.${f.status}` as Key)])} />
        </Section>
        <Section title={t('ohRepBySector')}>
          {(x.bySectorAndStatus ?? []).length === 0 ? <p className="muted">{t('ohNone')}</p> : (
            <Table caption={t('ohRepBySector')} head={[t('ohSector'), t('ohStatus'), t('sumCount')]} numeric={[2]}
              rows={(x.bySectorAndStatus ?? []).map((b) => [t(`ohsec.${b.sector}` as Key), t(`ohs.${b.status}` as Key), b.suppressed ? t('ohfs.SUPPRESSED') : String(b.signals)])} />)}
        </Section></Side>
        {(x.figures ?? []).some((f) => f.status === 'SUPPRESSED') && <Notice kind="info">{t('ohRepSuppressed')}</Notice>}
      </>)}</Async>
      <Entry title={t('sv.export')}><ExportCsv path={`${V}/report/export`} filename="one-health-report.csv" /></Entry>
    </Page>
  );
}
