import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Notice, Section, StatusBadge, Table, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
import { conditionText } from '../format';

interface OutcomeView { outcomeId: string; outcome: string; eventTime: string; evidenceKind: string; evidenceRef: string; sourceVersion: number; supersedes: string | null; reasonCode: string | null; actor: string; at: string }
interface LineView { section: string; lineNo: number; text: string; intervalValue: number | null; intervalUnit: string | null }
interface CertView { certificateId: string; certifier: string | null; certifierRef: string | null; manner: string | null; pregnancy: string | null; autopsy: string | null; lines: LineView[]; supersedes: string | null; reasonCode: string | null; certifiedAt: string; current: boolean }
interface CodingView { codingId: string; certificateId: string; releaseId: string; systemUri: string; codeVersion: string; edition: string; underlyingCauseCode: string | null; causeDisplay: string | null; contributing: string[]; coder: string | null; supersedes: string | null; reasonCode: string | null; codedAt: string; current: boolean }
interface RecordView {
  recordId: string; recordRef: string; episodeId: string; patientLink: string; conditionCode: string | null; status: string; outcome: string; eventTime: string; causeRestricted: boolean;
  outcomes: OutcomeView[]; certificates: CertView[]; codings: CodingView[]; discrepancies: string[]; latestReview: { finding: string; reviewRef: string; actor: string; at: string } | null; recordedBy: string; createdAt: string;
}
interface Summary { recordId: string; recordRef: string; outcome: string; eventTime: string; status: string; discrepancies: string[]; createdAt: string }
interface Figure { key: string; value: number | null; status: string }
interface Rep { definitionVersion: string; sourceWatermark: string | null; freshness: string; figures: Figure[]; outcomeCompletenessPercent: number | null; openDiscrepancies: number; byCause: { systemUri: string; codeVersion: string; category: string; deaths: number | null; suppressed: boolean }[] }

const V = '/surveillance/mortality';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const OUTCOMES = ['DISCHARGED_ALIVE', 'TRANSFERRED', 'DIED', 'LOST_TO_FOLLOW_UP'];
const KINDS = ['FACILITY_DISCHARGE_RECORD', 'FACILITY_DEATH_RECORD', 'MEDICAL_CERTIFICATE', 'CIVIL_REGISTRATION_RECEIPT', 'FOLLOW_UP_ATTEMPT_LOG'];
const tone = (s: string) => (s === 'REVIEWED' ? 'success' : s === 'CODED' ? 'info' : s === 'OUTCOME_RECORDED' ? 'neutral' : 'warning') as 'success' | 'info' | 'neutral' | 'warning';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`mos.${s}` as Key)} tone={tone(s)} />; }

function OutcomeFields({ f, set }: { f: { outcome: string; eventTime: string; evidenceKind: string; evidenceRef: string; sourceVersion: string }; set: (n: typeof f) => void }) {
  const { t } = useSession();
  return (<>
    <Field label={t('moOutcome')}>{(id) => <select id={id} value={f.outcome} onChange={(e) => set({ ...f, outcome: e.target.value })}>{OUTCOMES.map((o) => <option key={o} value={o}>{t(`moo.${o}` as Key)}</option>)}</select>}</Field>
    <Field label={t('moEventTime')}>{(id) => <input id={id} type="datetime-local" value={f.eventTime} onChange={(e) => set({ ...f, eventTime: e.target.value })} required />}</Field>
    <Field label={t('moEvidenceKind')}>{(id) => <select id={id} value={f.evidenceKind} onChange={(e) => set({ ...f, evidenceKind: e.target.value })}>{KINDS.map((o) => <option key={o} value={o}>{t(`mok.${o}` as Key)}</option>)}</select>}</Field>
    <Field label={t('moEvidenceRef')}>{(id) => <input id={id} value={f.evidenceRef} onChange={(e) => set({ ...f, evidenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
    <Field label={t('moSourceVersion')}>{(id) => <input id={id} type="number" min={1} value={f.sourceVersion} onChange={(e) => set({ ...f, sourceVersion: e.target.value })} required />}</Field>
  </>);
}
const blankOutcome = { outcome: 'DIED', eventTime: '', evidenceKind: 'FACILITY_DEATH_RECORD', evidenceRef: '', sourceVersion: '1' };

function ReceiveForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey(); const go = useAction();
  const [f, setF] = useState({ recordRef: '', episodeId: '' });
  const [o, setO] = useState(blankOutcome);
  const submit = async () => {
    const content = { ...f, ...o };
    const recordId = key.forContent(content);
    const body = { recordId, recordRef: f.recordRef, episodeId: f.episodeId, outcomeId: recordId, outcome: o.outcome, eventTime: new Date(o.eventTime).toISOString(), evidenceKind: o.evidenceKind, evidenceRef: o.evidenceRef, sourceVersion: Number(o.sourceVersion) };
    const v = await go.run(() => api<RecordView>('POST', `${V}/records`, body));
    if (v) { key.done(); onDone(v.recordId); }
  };
  return (
    <Form busy={go.busy} submitLabel={t('moReceiveDo')} onSubmit={submit}>
      <Field label={t('moRef')}>{(id) => <input id={id} value={f.recordRef} onChange={(e) => setF({ ...f, recordRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('moEpisode')}>{(id) => <input id={id} value={f.episodeId} onChange={(e) => setF({ ...f, episodeId: e.target.value })} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
      <OutcomeFields f={o} set={setO} />
      {go.status}
    </Form>
  );
}

export function MortalityWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const [status, setStatus] = useState('');
  const list = usePagedList<Summary>(`${V}/records${status ? `?status=${status}` : ''}`);
  return (
    <Page areaKey="surveillanceMortality" kind="workspace" title={t('nav.surveillanceMortality')} description={t('desc.surveillanceMortality')}>
      <Notice kind="info" role="note">{t('moNote')}</Notice>
      {can('surveillance.mortality.receive') && <Section title={t('moReceiveTitle')}><ReceiveForm onDone={(id) => nav(paths.record('surveillanceMortality', id))} /></Section>}
      <Section title={t('moRecords')}>
        <Field label={t('moFilter')}>{(id) => (
          <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">{t('moAll')}</option>
            {['OUTCOME_RECORDED', 'AWAITING_CERTIFICATE', 'AWAITING_CODING', 'CODED', 'REVIEWED'].map((s) => <option key={s} value={s}>{t(`mos.${s}` as Key)}</option>)}
          </select>)}</Field>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('moNone')}</p> : (
          <Table paged caption={t('moRecords')} head={[t('moRef'), t('moOutcome'), t('moEventTime'), t('moStage'), t('moExceptions'), t('actions')]}
            rows={rows.map((x) => [x.recordRef, t(`moo.${x.outcome}` as Key), when(x.eventTime, lang), <Stage key="s" s={x.status} />, String((x.discrepancies ?? []).length),
              <Link key={x.recordId} className="btn small" to={paths.record('surveillanceMortality', x.recordId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

function CertifyForm({ rid, cur, onDone }: { rid: string; cur: CertView | undefined; onDone: (r: RecordView) => void }) {
  const { t } = useSession();
  const key = useRequestKey(); const go = useAction();
  const blank = { text: '', value: '', unit: 'DAYS' };
  const [f, setF] = useState({ certifierRef: '', manner: 'DISEASE', pregnancy: 'NOT_APPLICABLE', autopsy: 'NOT_DONE', reason: '' });
  const [p1, setP1] = useState([{ ...blank }, { ...blank }, { ...blank }, { ...blank }]);
  const [p2, setP2] = useState([{ text: '' }, { text: '' }]);
  const submit = async () => {
    const lines = [
      ...p1.map((l, i) => ({ l, i })).filter(({ l }) => l.text.trim()).map(({ l, i }) => ({ section: 'PART1', lineNo: i + 1, text: l.text, intervalValue: l.value === '' ? null : Number(l.value), intervalUnit: l.value === '' ? null : l.unit })),
      ...p2.map((l, i) => ({ l, i })).filter(({ l }) => l.text.trim()).map(({ l, i }) => ({ section: 'PART2', lineNo: i + 1, text: l.text, intervalValue: null, intervalUnit: null })),
    ];
    const body = { certificateId: key.forContent({ f, lines, cur: cur?.certificateId }), supersedesCertificateId: cur ? cur.certificateId : null, reasonCode: cur ? f.reason : null, certifierRef: f.certifierRef, manner: f.manner, pregnancy: f.pregnancy, autopsy: f.autopsy, lines };
    const r = await go.run(() => api<RecordView>('POST', `${V}/records/${rid}/certificates`, body));
    if (r) { key.done(); onDone(r); }
  };
  const pick = (k: 'manner' | 'pregnancy' | 'autopsy', opts: string[], pre: string, label: string) => (
    <Field label={t(label as Key)}>{(id) => <select id={id} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })}>{opts.map((o) => <option key={o} value={o}>{t(`${pre}.${o}` as Key)}</option>)}</select>}</Field>);
  return (
    <Form busy={go.busy} submitLabel={cur ? t('moCertifyCorrect') : t('moCertifyDo')} onSubmit={submit}>
      <Field label={t('moCertifierRef')}>{(id) => <input id={id} value={f.certifierRef} onChange={(e) => setF({ ...f, certifierRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
      {pick('manner', ['DISEASE', 'ACCIDENT', 'INTENTIONAL_SELF_HARM', 'ASSAULT', 'LEGAL_INTERVENTION', 'WAR', 'PENDING_INVESTIGATION', 'COULD_NOT_BE_DETERMINED'], 'mom', 'moManner')}
      {pick('pregnancy', ['NOT_APPLICABLE', 'NOT_PREGNANT', 'PREGNANT_AT_DEATH', 'WITHIN_42_DAYS', 'DAYS_43_TO_1_YEAR', 'UNKNOWN'], 'mop', 'moPregnancy')}
      {pick('autopsy', ['NOT_DONE', 'DONE_FINDINGS_USED', 'DONE_FINDINGS_PENDING', 'UNKNOWN'], 'moa', 'moAutopsy')}
      {p1.map((l, i) => (
        <fieldset key={i} className="field-row">
          <legend>{t('moPart1Legend', { n: String(i + 1) })}</legend>
          <Field label={t('moPart1Line', { n: String(i + 1) })}>{(id) => <input id={id} value={l.text} maxLength={300} onChange={(e) => setP1(p1.map((x, j) => (j === i ? { ...x, text: e.target.value } : x)))} />}</Field>
          <Field label={t('moInterval', { n: String(i + 1) })}>{(id) => <input id={id} type="number" min={0} value={l.value} onChange={(e) => setP1(p1.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))} />}</Field>
          <Field label={t('moUnit', { n: String(i + 1) })}>{(id) => <select id={id} value={l.unit} onChange={(e) => setP1(p1.map((x, j) => (j === i ? { ...x, unit: e.target.value } : x)))}>{['MINUTES', 'HOURS', 'DAYS', 'WEEKS', 'MONTHS', 'YEARS'].map((u) => <option key={u} value={u}>{t(`mou.${u}` as Key)}</option>)}</select>}</Field>
        </fieldset>))}
      {p2.map((l, i) => (
        <Field key={i} label={t('moPart2Line', { n: String(i + 1) })}>{(id) => <input id={id} value={l.text} maxLength={300} onChange={(e) => setP2(p2.map((x, j) => (j === i ? { text: e.target.value } : x)))} />}</Field>))}
      {cur && <Field label={t('moReason')}>{(id) => <input id={id} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
      {go.status}
    </Form>
  );
}

function CodeForm({ rid, cert, cur, onDone }: { rid: string; cert: CertView; cur: CodingView | undefined; onDone: (r: RecordView) => void }) {
  const { t } = useSession();
  const key = useRequestKey(); const go = useAction();
  const [f, setF] = useState({ releaseId: '', underlying: '', contributing: '', reason: '' });
  const submit = async () => {
    const body = { codingId: key.forContent({ f, cert: cert.certificateId }), certificateId: cert.certificateId, releaseId: f.releaseId, supersedesCodingId: cur ? cur.codingId : null, reasonCode: cur ? f.reason : null,
      underlyingCauseCode: f.underlying, contributing: f.contributing.split(',').map((c) => c.trim()).filter(Boolean) };
    const r = await go.run(() => api<RecordView>('POST', `${V}/records/${rid}/codings`, body));
    if (r) { key.done(); onDone(r); }
  };
  return (
    <Form busy={go.busy} submitLabel={cur ? t('moCodeCorrect') : t('moCodeDo')} onSubmit={submit}>
      <Field label={t('moRelease')} hint={t('moReleaseHint')}>{(id) => <input id={id} value={f.releaseId} onChange={(e) => setF({ ...f, releaseId: e.target.value })} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
      <Field label={t('moUnderlying')}>{(id) => <input id={id} value={f.underlying} onChange={(e) => setF({ ...f, underlying: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('moContributing')} hint={t('moContributingHint')}>{(id) => <input id={id} value={f.contributing} onChange={(e) => setF({ ...f, contributing: e.target.value })} />}</Field>
      {cur && <Field label={t('moReason')}>{(id) => <input id={id} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
      {go.status}
    </Form>
  );
}

export function MortalityRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<RecordView>('GET', `${V}/records/${rid}`), [id]);
  const [cur, setCur] = useState<RecordView | null>(null);
  const v = cur ?? rec.data;
  const key = useRequestKey(); const step = useAction();
  const [o, setO] = useState({ ...blankOutcome, sourceVersion: '2' });
  const [reason, setReason] = useState('');
  const [rv, setRv] = useState({ finding: 'NO_DISCREPANCY', reviewRef: '' });
  const rvKey = useRequestKey(); const rvAct = useAction();
  const cert = (v?.certificates ?? []).find((c) => c.current);
  const coding = (v?.codings ?? []).find((c) => c.current);
  const currentOutcome = v?.outcomes?.[(v.outcomes ?? []).length - 1];
  const correct = async () => {
    if (!v || !currentOutcome) return;
    const body = { outcomeId: key.forContent({ o, reason }), supersedesOutcomeId: currentOutcome.outcomeId, outcome: o.outcome, eventTime: new Date(o.eventTime).toISOString(), evidenceKind: o.evidenceKind, evidenceRef: o.evidenceRef, sourceVersion: Number(o.sourceVersion), reasonCode: reason };
    const r = await step.run(() => api<RecordView>('POST', `${V}/records/${rid}/outcomes`, body));
    if (r) { key.done(); setCur(r); setO({ ...blankOutcome, sourceVersion: String(Number(o.sourceVersion) + 1) }); setReason(''); }
  };
  const review = async () => {
    const r = await rvAct.run(() => api<RecordView>('POST', `${V}/records/${rid}/reviews`, { reviewId: rvKey.forContent(rv), finding: rv.finding, reviewRef: rv.reviewRef }));
    if (r) { rvKey.done(); setCur(r); }
  };
  return (
    <Page areaKey="surveillanceMortality" kind="record" title={t('recordTitle', { area: t('nav.surveillanceMortality') })} recordLabel={v?.recordRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Notice kind="info" role="note">{t('moNote')}</Notice>
        <Section title={v.recordRef}>
          <dl className="facts">
            <dt>{t('moStage')}</dt><dd><Stage s={v.status} /></dd>
            <dt>{t('moOutcome')}</dt><dd>{t(`moo.${v.outcome}` as Key)}</dd>
            <dt>{t('moEventTime')}</dt><dd>{when(v.eventTime, lang)}</dd>
            <dt>{t('moPerson')}</dt><dd>{v.patientLink}</dd>
            <dt>{t('moCondition')}</dt><dd>{conditionText(v.conditionCode, lang)}</dd>
          </dl>
          {v.outcome === 'LOST_TO_FOLLOW_UP' && <p className="muted">{t('moLostNote')}</p>}
          {v.causeRestricted && <Notice kind="info" role="note">{t('moRestricted')}</Notice>}
          {step.status}
        </Section>
        <Section title={t('moExceptions')}>
          {(v.discrepancies ?? []).length === 0 ? <p className="muted">{t('moNoExceptions')}</p> : <ul>{(v.discrepancies ?? []).map((d) => <li key={d}>{t(`mod.${d}` as Key)}</li>)}</ul>}
          {v.latestReview && <p className="muted">{t('moLastReview', { finding: t(`mof.${v.latestReview?.finding}` as Key), who: v.latestReview?.actor })}</p>}
        </Section>
        <Section title={t('moOutcomeHistory')}>
          <Table caption={t('moOutcomeHistory')} head={[t('moOutcome'), t('moEventTime'), t('moEvidenceKind'), t('moEvidenceRef'), t('moSourceVersion'), t('moReason')]}
            rows={(v.outcomes ?? []).map((x) => [t(`moo.${x.outcome}` as Key), when(x.eventTime, lang), t(`mok.${x.evidenceKind}` as Key), x.evidenceRef, String(x.sourceVersion), x.reasonCode ?? '—'])} />
          {can('surveillance.mortality.receive') && (
            <Form busy={step.busy} submitLabel={t('moCorrectDo')} onSubmit={correct}>
              <OutcomeFields f={o} set={setO} />
              <Field label={t('moReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>)}
        </Section>
        <Section title={t('moCertificate')}>
          {(v.certificates ?? []).length === 0 ? <p className="muted">{t('moNoCertificate')}</p> : (v.certificates ?? []).map((c) => (
            <div key={c.certificateId}>
              <p>{c.current ? t('moCurrent') : t('moSuperseded')} · {when(c.certifiedAt, lang)}{c.reasonCode ? ` · ${c.reasonCode}` : ''}</p>
              {(c.lines ?? []).length > 0 && <Table caption={t('moCertificate')} head={[t('moSection'), t('moLine'), t('moCondition'), t('moIntervalShort')]}
                rows={(c.lines ?? []).map((l) => [t(`mos2.${l.section}` as Key), String(l.lineNo), l.text, l.intervalValue === null ? '—' : `${l.intervalValue} ${t(`mou.${l.intervalUnit}` as Key)}`])} />}
              {c.manner && <p className="muted">{t(`mom.${c.manner}` as Key)} · {t(`mop.${c.pregnancy}` as Key)} · {t(`moa.${c.autopsy}` as Key)}</p>}
            </div>))}
          {can('surveillance.mortality.certify') && v.outcome === 'DIED' && <CertifyForm rid={rid} cur={cert} onDone={setCur} />}
        </Section>
        <Section title={t('moCoding')}>
          {(v.codings ?? []).length === 0 ? <p className="muted">{t('moNoCoding')}</p> : (
            <Table caption={t('moCoding')} head={[t('moSystem'), t('moVersion'), t('moUnderlying'), t('moContributing'), t('moCurrent')]}
              rows={(v.codings ?? []).map((c) => [c.systemUri, `${c.codeVersion} (${c.edition})`, c.underlyingCauseCode ? `${c.underlyingCauseCode}${c.causeDisplay ? ` ${c.causeDisplay}` : ''}` : '—', (c.contributing ?? []).join(', ') || '—', c.current ? t('moCurrent') : t('moSuperseded')])} />)}
          {can('surveillance.mortality.code') && cert && <CodeForm rid={rid} cert={cert} cur={coding} onDone={setCur} />}
        </Section>
        {can('surveillance.mortality.review') && (
          <Section title={t('moReview')}>
            <Form busy={rvAct.busy} submitLabel={t('moReviewDo')} onSubmit={review}>
              <Field label={t('moFinding')}>{(fid) => <select id={fid} value={rv.finding} onChange={(e) => setRv({ ...rv, finding: e.target.value })}>{['NO_DISCREPANCY', 'DISCREPANCY_RESOLVED', 'DISCREPANCY_REFERRED'].map((x) => <option key={x} value={x}>{t(`mof.${x}` as Key)}</option>)}</select>}</Field>
              <Field label={t('moReviewRef')}>{(fid) => <input id={fid} value={rv.reviewRef} onChange={(e) => setRv({ ...rv, reviewRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              {rvAct.status}
            </Form>
          </Section>)}
      </>)}
    </Page>
  );
}

export function MortalityReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${V}/report`));
  return (
    <Page areaKey="surveillanceMortality" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceMortality') })}>
      <ExportCsv path={`${V}/report/export`} filename="mortality-report.csv" />
      <Async load={r}>{(x) => (<>
        <Section title={t('moRepSummary')}>
          <p className="muted">{t('moRepFresh', { fresh: t(`mofr.${x.freshness}` as Key), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' })} · {x.definitionVersion}</p>
          <Table caption={t('moRepSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]}
            rows={[...(x.figures ?? []).map((f) => [t(`mofig.${f.key}` as Key), f.status === 'OK' ? String(f.value) : t(`mofs.${f.status}` as Key)]),
              [t('moRepCompleteness'), x.outcomeCompletenessPercent === null ? t('moUnknown') : `${x.outcomeCompletenessPercent}%`], [t('moRepOpen'), String(x.openDiscrepancies)]]} />
          <p className="muted">{t('moRepNote')}</p>
        </Section>
        <Section title={t('moRepByCause')}>
          {(x.byCause ?? []).length === 0 ? <p className="muted">{t('moNone')}</p> : (
            <Table caption={t('moRepByCause')} head={[t('moSystem'), t('moVersion'), t('moCategory'), t('moRepDeaths')]}
              rows={(x.byCause ?? []).map((c) => [c.systemUri, c.codeVersion, c.category, c.suppressed ? t('mofs.SUPPRESSED') : String(c.deaths)])} />)}
        </Section>
        {(x.figures ?? []).some((f) => f.status === 'SUPPRESSED') && <Notice kind="info">{t('moRepSuppressed')}</Notice>}
      </>)}</Async>
    </Page>
  );
}
