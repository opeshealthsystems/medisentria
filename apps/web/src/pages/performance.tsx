import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { CheckboxField, Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { reasonText } from '../codes';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { AreaStrip, Charts, Entry, Facts, MoreRows, useAreaReport } from '../components/AreaBoard';
import { Trend, type TrendPoint } from '../components/Trend';
import { dateText, loc, monthText, refText } from '../format';

interface Rule { ruleId: string; firstPeriod: string; expectedCount: number; dueDays: number; basisRef: string; proposedBy: string; state: string; decidedBy: string | null }
interface Opening { period: string; created: number; alreadyThere: number; dueAt: string }
interface Facility { facilityRef: string; officialCode: string; facilityName?: string | null }
interface MonthFigures { month: string; facilities: number; expected: number; received: number; onTime: number; noReport: number }
interface Overview { completenessPercent: string | null; noReport: number; openTasks: number; months: MonthFigures[]; places: { facilityRef: string; officialCode: string | null; facilityName: string | null; completenessPercent: string | null; months: { month: string; expected: number; received: number; due: boolean }[] }[]; placesTotal: number }
interface Receipt { receiptId: string; reportRef: string; reportedCases: number; quality: string; receivedAt: string; onTime: boolean; zeroConfirmed?: boolean | null; statedRecords?: number | null; receivedRecords?: number | null; revisions?: number }
interface Task { taskId: string; reasonCode: string; assignedTo: string; state: string; createdBy: string; explanation?: string | null }
interface Obligation { obligationId: string; facilityRef: string; officialCode: string | null; period: string; expected: number; dueAt: string; eligible: boolean; receipts: Receipt[]; status: string; tasks: Task[]; unusual?: boolean; usualCases?: number | null; facilityName?: string | null }
interface Row { facilityRef: string; officialCode: string | null; expected: number; received: number; completenessPercent: string; onTime: number; timelinessPercent: string | null; casesReported: number | null; status: string; openTasks: number; unusual?: boolean; month?: string | null }
interface Report { period: string; rows: Row[]; facilitiesNoReport: number; excludedIneligible: number; overallCompletenessPercent: string | null }

const P = '/reports/performance';
const PAGE = 15;
/** "Mar 26": the column heads of a year of months must fit side by side. */
const shortMonth = (m: string, lang: string) => new Date(`${m}-01T00:00:00Z`).toLocaleDateString(loc(lang), { month: 'short', year: '2-digit', timeZone: 'UTC' });
const facilityOf = (o: { facilityName?: string | null; officialCode: string | null }) => o.facilityName ?? o.officialCode ?? '—';
/** The month before this one: the newest month whose reports can be expected. */
const lastMonth = () => { const d = new Date(); return new Date(Date.UTC(d.getFullYear(), d.getMonth() - 1, 1)).toISOString().slice(0, 7); };
const OBLIGATION_STATES = ['NO_REPORT_RECEIVED', 'NOT_YET_DUE', 'INCOMPLETE', 'COMPLETE_BUT_LATE_OR_POOR', 'ON_TRACK'] as const;
const REASONS = ['MISSING_REPORT', 'LATE_REPORT', 'INCOMPLETE_REPORT', 'UNUSUAL_FIGURE', 'SHORTENED_REPORT'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'ON_TRACK' || s === 'VERIFIED' ? 'success' : s === 'NO_REPORT_RECEIVED' ? 'danger' : s === 'NOT_YET_DUE' ? 'neutral' : s === 'OPEN' || s === 'DONE' ? 'info' : 'warning') as 'success' | 'danger' | 'neutral' | 'info' | 'warning';
function Status({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`perfs.${s}` as Key)} tone={tone(s)} />; }

/** Completeness by month, and each place with its months side by side. Every cell says received and expected; a month without an expected report is a dash, never a zero. */
function PerformanceBoard({ o }: { o: Overview }) {
  const { t, lang } = useSession();
  const months = (o.months ?? []).map((m) => m.month), places = o.places ?? [];
  const share = (m: MonthFigures, part: number, of: number): TrendPoint => ({ month: m.month, value: of > 0 ? Math.round((1000 * part) / of) / 10 : null, status: of > 0 ? 'OK' : 'NO_DATA' });
  if (months.length === 0) return null;
  return (
    <>
      <Charts>
        <Trend name={t('vizCompletenessMonth')} unit=" %" trend={o.months.map((m) => share(m, m.received, m.expected))} />
        <Trend name={t('vizOnTimeMonth')} unit=" %" trend={o.months.map((m) => share(m, m.onTime, m.received))} />
        <Trend name={t('vizNoReportMonth')} trend={o.months.map((m) => ({ month: m.month, value: m.noReport, status: 'OK' }))} />
      </Charts>
      {places.length > 0 && (
        <Section title={t('vizByFacility')}>
          <div className="heat" tabIndex={0} role="region" aria-label={t('vizByFacility')}>
            <table><caption className="sr-only">{t('vizByFacility')}</caption>
              <thead><tr><th scope="col">{t('perfFacility')}</th><th scope="col">{t('perfCompleteness')}</th>{months.map((m) => <th key={m} scope="col" title={monthText(m, lang)}>{shortMonth(m, lang)}</th>)}</tr></thead>
              <tbody>{places.map((p) => <tr key={p.facilityRef}><th scope="row">{p.facilityName ?? p.officialCode ?? '—'}</th><td>{p.completenessPercent === null ? '—' : `${Number(p.completenessPercent).toLocaleString(loc(lang))} %`}</td>
                {months.map((m) => { const c = p.months.find((x) => x.month === m); return <td key={m} className={!c ? undefined : !c.due ? undefined : c.received >= c.expected ? 'full' : c.received === 0 ? 'none' : 'part'}>{c ? `${c.received} / ${c.expected}` : '—'}</td>; })}</tr>)}</tbody>
            </table>
          </div>
          <p className="muted">{t(o.placesTotal > places.length ? 'vizFurthestBehind' : 'vizReceivedExpected', { n: String(places.length), all: String(o.placesTotal) })}</p>
        </Section>)}
    </>
  );
}

export function PerformanceWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const reg = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ facilityRef: '', period: '', expectedCount: '1', dueAt: '' });
  const filters = useListFilters(OBLIGATION_STATES);
  const list = usePagedList<Obligation>(`${P}/obligations${filters.query}`, PAGE);
  const canRegister = can('reports.facility-performance.register');
  const facilities = useLoad(() => (canRegister ? api<Facility[]>('GET', `${P}/eligible-facilities`) : Promise.resolve([] as Facility[])), [canRegister]);
  const report = useAreaReport<Overview>('reportsFacilityPerformance');
  const submit = async () => {
    const obligationId = key.forContent(f);
    const v = await reg.run(() => api<Obligation>('POST', `${P}/obligations`, { obligationId, facilityRef: f.facilityRef, period: f.period, expectedCount: Number(f.expectedCount), dueAt: new Date(f.dueAt).toISOString() }));
    if (v) { key.done(); nav(paths.record('reportsFacilityPerformance', v.obligationId)); }
  };
  return (
    <Page areaKey="reportsFacilityPerformance" kind="workspace" title={t('nav.reportsFacilityPerformance')} description={t('desc.reportsFacilityPerformance')}>
      <AreaStrip areaKey="reportsFacilityPerformance" report={report} />
      {report.data && !report.error && <PerformanceBoard o={report.data} />}
      <Section title={t('perfList')}>
        <ListFilters filters={filters} statusText={(s) => t(`perfs.${s}` as Key)} searchLabel={t('vizFacilityOrMonth')} dateHint={t('lfDateDue')} />
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'perfNone')}</p> : (
          <Table paged caption={t('perfList')} head={[t('perfFacility'), t('perfPeriod'), t('perfReceived'), t('perfDue'), t('status'), t('actions')]}
            rows={rows.map((o) => [<strong key="f">{facilityOf(o)}</strong>, <span key="m" className="nowrap">{monthText(o.period, lang)}</span>, `${(o.receipts ?? []).length} / ${o.expected}`, <span key="d" className="nowrap" title={when(o.dueAt, lang)}>{dateText(o.dueAt, lang)}</span>, <span key="s"><Status s={o.status} /> {o.unusual && <StatusBadge text={t('perfUnusual')} tone="warning" />}</span>, <Link key={o.obligationId} className="btn small" to={paths.record('reportsFacilityPerformance', o.obligationId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {canRegister && (
        <Entry title={t('perfRegister')}>
          <p className="muted">{t('perfEligibleHelp')}</p>
          <Async load={facilities}>{(rows) => (
            <Form busy={reg.busy} submitLabel={t('perfRegisterDo')} onSubmit={submit}>
              <Field label={t('perfFacility')}>{(id) => <select id={id} value={f.facilityRef} onChange={(e) => setF({ ...f, facilityRef: e.target.value })} required><option value="">—</option>{rows.map((x) => <option key={x.facilityRef} value={x.facilityRef}>{x.facilityName ?? x.officialCode}</option>)}</select>}</Field>
              <Field label={t('perfPeriod')}>{(id) => <input id={id} type="month" value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required />}</Field>
              <Field label={t('perfExpected')}>{(id) => <input id={id} type="number" min={1} max={31} value={f.expectedCount} onChange={(e) => setF({ ...f, expectedCount: e.target.value })} required />}</Field>
              <Field label={t('perfDue')}>{(id) => <input id={id} type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required />}</Field>
            </Form>)}</Async>
          {reg.status}
        </Entry>)}
      <CalendarSection onOpened={() => { list.reload(); report.reload(); }} />
    </Page>
  );
}

/** One approved rule for what every active facility owes each month; opening a month adds what is missing. */
function CalendarSection({ onOpened }: { onOpened: () => void }) {
  const { t, lang, can } = useSession();
  const rules = useLoad(() => api<Rule[]>('GET', `${P}/calendar`));
  const propose = useAction(); const decide = useAction(); const open = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ firstPeriod: '', expectedCount: '1', dueDays: '10', basisRef: '' });
  const [approval, setApproval] = useState('');
  const [month, setMonth] = useState('');
  const [opened, setOpened] = useState<Opening | null>(null);
  const register = can('reports.facility-performance.register'), review = can('reports.facility-performance.calendar.decide');
  const submit = async () => { const r = await propose.run(() => api<Rule>('POST', `${P}/calendar`, { ruleId: key.forContent(f), firstPeriod: f.firstPeriod, expectedCount: Number(f.expectedCount), dueDays: Number(f.dueDays), basisRef: f.basisRef })); if (r) { key.done(); rules.reload(); } };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Rule>('POST', `${P}/calendar/${id}/decision`, { decision, approvalRef: approval })); if (r) rules.reload(); };
  const openMonth = async () => { setOpened(null); const r = await open.run(() => api<Opening>('POST', `${P}/calendar/openings`, { period: month })); if (r) { setOpened(r); onOpened(); } };
  const waiting = (rules.data ?? []).some((r) => r.state === 'PROPOSED');
  return (<>
    <Section title={t('calTitle')}>
      <Async load={rules}>{(rows) => rows.length === 0 ? <p className="muted">{t('calNone')}</p> : (
        <Table caption={t('calTitle')} head={[t('calFrom'), t('perfExpected'), t('calDue'), t('calBasis'), t('status'), t('actions')]}
          rows={rows.map((r) => [monthText(r.firstPeriod, lang), String(r.expectedCount), t('calDueValue', { n: String(r.dueDays) }), refText(r.basisRef), <StatusBadge key="s" text={label(STATE_LABELS, r.state, lang)} tone={r.state === 'APPROVED' ? 'success' : r.state === 'REJECTED' ? 'danger' : 'info'} />,
            r.state === 'PROPOSED' && review ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'APPROVE')}>{t('approve')}</button><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(r.ruleId, 'REJECT')}>{t('reject')}</button></span> : ''])} />)}</Async>
      {review && waiting && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
      {decide.status}
      <p className="muted">{t('calHelp')}</p>
    </Section>
    {register && (<>
      <Entry title={t('calOpen')}>
        <Form busy={open.busy} submitLabel={t('calOpenDo')} onSubmit={openMonth}>
          <Field label={t('calOpenMonth')}>{(id) => <input id={id} type="month" value={month} onChange={(e) => setMonth(e.target.value)} required />}</Field>
        </Form>
        {open.status}
        {opened && <Notice kind="success" role="status">{t('calOpened', { period: opened.period, created: String(opened.created), there: String(opened.alreadyThere), due: when(opened.dueAt, lang) })}</Notice>}
      </Entry>
      <Entry title={t('calPropose')}>
        <Form busy={propose.busy} submitLabel={t('calProposeDo')} onSubmit={submit}>
          <Field label={t('calFrom')}>{(id) => <input id={id} type="month" value={f.firstPeriod} onChange={(e) => setF({ ...f, firstPeriod: e.target.value })} required />}</Field>
          <Field label={t('calCount')}>{(id) => <input id={id} type="number" min={1} max={31} value={f.expectedCount} onChange={(e) => setF({ ...f, expectedCount: e.target.value })} required />}</Field>
          <Field label={t('calDueDays')}>{(id) => <input id={id} type="number" min={1} max={60} value={f.dueDays} onChange={(e) => setF({ ...f, dueDays: e.target.value })} required />}</Field>
          <Field label={t('calBasis')}>{(id) => <input id={id} value={f.basisRef} onChange={(e) => setF({ ...f, basisRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
        </Form>
        {propose.status}
      </Entry>
    </>)}
  </>);
}

export function PerformanceRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const o = useLoad(() => api<Obligation>('GET', `${P}/obligations/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Obligation | null>(null);
  const [r, setR] = useState({ reportRef: '', reportedCases: '', quality: 'COMPLETE', stated: '', received: '' });
  const [replaces, setReplaces] = useState('');
  const [why, setWhy] = useState('');
  const [explanation, setExplanation] = useState('');
  const [zero, setZero] = useState(false);
  const isZero = r.reportedCases !== '' && Number(r.reportedCases) === 0;
  const [tk, setTk] = useState({ reasonCode: REASONS[0], assignedTo: '' });
  const [evidence, setEvidence] = useState('');
  const v = cur ?? o.data;
  const post = async (path: string, body: unknown) => { const x = await step.run(() => api<Obligation>('POST', path, body)); if (x) { setCur(x); key.done(); } return x; };
  const sendReport = async () => {
    const id2 = key.forContent({ id, ...r, replaces, why });
    const body = { reportRef: r.reportRef, reportedCases: Number(r.reportedCases), quality: r.quality, zeroConfirmed: isZero && zero, ...(r.stated !== '' && r.received !== '' ? { statedRecords: Number(r.stated), receivedRecords: Number(r.received) } : {}) };
    const done = await (replaces ? post(`${P}/receipts/${encodeURIComponent(replaces)}/revisions`, { revisionId: id2, ...body, reasonCode: why }) : post(`${base}/receipts`, { receiptId: id2, ...body }));
    if (done && replaces) { setReplaces(''); setWhy(''); }
  };
  const base = `${P}/obligations/${encodeURIComponent(id ?? '')}`;
  return (
    <Page areaKey="reportsFacilityPerformance" kind="record" title={t('recordTitle', { area: t('nav.reportsFacilityPerformance') })} recordLabel={v ? `${facilityOf(v)} · ${monthText(v.period, lang)}` : undefined}>
      <Async load={o}>{() => null}</Async>
      {v && (<>
        <Section title={`${facilityOf(v)} · ${monthText(v.period, lang)}`}>
          <Facts items={[{ label: t('status'), value: <Status s={v.status} /> }, { label: t('perfReceived'), value: `${(v.receipts ?? []).length} / ${v.expected}` }, { label: t('perfDue'), value: when(v.dueAt, lang) }, { label: t('perfCasesReported'), value: (v.receipts ?? []).length === 0 ? t('perfNoReport') : v.receipts.reduce((n, x) => n + x.reportedCases, 0).toLocaleString(loc(lang)) }]} />
          {v.unusual && <Notice kind="warning" role="status">{t('perfUnusualNote', { usual: String(v.usualCases ?? '') })}</Notice>}
          {!v.eligible && <Notice kind="warning" role="status">{t('perfNotEligible')}</Notice>}
          {v.status === 'NO_REPORT_RECEIVED' && <p className="muted">{t('perfNoReportNote')}</p>}
        </Section>
        <Section title={t('perfReceipts')}>
          {(v.receipts ?? []).length === 0 ? <p className="muted">{t('perfNone')}</p> : (
            <Table caption={t('perfReceipts')} head={[t('perfReportRef'), t('perfCases'), t('perfQuality'), t('perfTiming')]}
              rows={(v.receipts ?? []).map((x) => [x.reportRef, x.reportedCases === 0 ? t(x.zeroConfirmed ? 'perfZeroStated' : 'perfZeroUnknown') : String(x.reportedCases), <span key="q">{t(`perfq.${x.quality}` as Key)}{(x.receivedRecords ?? 0) < (x.statedRecords ?? 0) && <> <StatusBadge text={t('perfShortened', { got: String(x.receivedRecords), stated: String(x.statedRecords) })} tone="warning" /></>}{(x.revisions ?? 0) > 0 && ` (${t('perfRevised', { n: String((x.revisions ?? 0) + 1) })})`}</span>, x.onTime ? t('perfOnTime') : t('perfLate')])} />)}
          {can('reports.facility-performance.receive') && v.eligible && (
            <Form busy={step.busy} submitLabel={t('perfReceiveDo')} onSubmit={sendReport}>
              {(v.receipts ?? []).length > 0 && <Field label={t('perfReplaces')}>{(fid) => <select id={fid} value={replaces} onChange={(e) => setReplaces(e.target.value)}><option value="">{t('perfReplacesNone')}</option>{(v.receipts ?? []).map((x) => <option key={x.receiptId} value={x.receiptId}>{x.reportRef}</option>)}</select>}</Field>}
              {replaces && <Field label={t('perfReviseWhy')} hint={t('cmWhyHint')}>{(fid) => <input id={fid} value={why} onChange={(e) => setWhy(e.target.value)} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
              <Field label={t('perfReportRef')}>{(fid) => <input id={fid} value={r.reportRef} onChange={(e) => setR({ ...r, reportRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('perfCases')}>{(fid) => <input id={fid} type="number" min={0} value={r.reportedCases} onChange={(e) => setR({ ...r, reportedCases: e.target.value })} required />}</Field>
              {isZero && <CheckboxField label={t('perfZeroConfirm')} checked={zero} onChange={setZero} />}
              <Field label={t('perfQuality')}>{(fid) => <select id={fid} value={r.quality} onChange={(e) => setR({ ...r, quality: e.target.value })}><option value="COMPLETE">{t('perfq.COMPLETE')}</option><option value="INCOMPLETE">{t('perfq.INCOMPLETE')}</option></select>}</Field>
              <Field label={t('perfStated')} hint={t('perfStatedHint')}>{(fid) => <input id={fid} type="number" min={0} value={r.stated} onChange={(e) => setR({ ...r, stated: e.target.value })} required={r.received !== ''} />}</Field>
              <Field label={t('perfArrived')}>{(fid) => <input id={fid} type="number" min={0} value={r.received} onChange={(e) => setR({ ...r, received: e.target.value })} required={r.stated !== ''} />}</Field>
            </Form>)}
        </Section>
        <Section title={t('perfTasks')}>
          {(v.tasks ?? []).length === 0 ? <p className="muted">{t('perfNone')}</p> : (
            <Table caption={t('perfTasks')} head={[t('perfReason'), t('perfAssignee'), t('status'), t('actions')]}
              rows={(v.tasks ?? []).map((x) => [REASONS.includes(x.reasonCode) ? t(`perfr.${x.reasonCode}` as Key) : reasonText(x.reasonCode, lang), x.assignedTo, <span key="s"><Status s={x.state} />{x.explanation && ` ${t('perfExplained')}: ${reasonText(x.explanation, lang)}`}</span>,
                <span key="a" className="row-actions">
                  {['OPEN', 'REOPENED'].includes(x.state) && can('reports.facility-performance.complete') && (<>
                    <input aria-label={t('perfEvidence')} value={evidence} onChange={(e) => setEvidence(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />
                    <button className="btn small" disabled={!evidence || step.busy} onClick={() => post(`${P}/tasks/${x.taskId}/completion`, { evidenceRef: evidence, ...(explanation ? { explanation } : {}) })}>{t('perfCompleteDo')}</button>
                    <input aria-label={t('perfExplain')} placeholder={t('perfExplain')} value={explanation} onChange={(e) => setExplanation(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" /></>)}
                  {x.state === 'DONE' && can('reports.facility-performance.verify') && (<>
                    <button className="btn small" disabled={step.busy} onClick={() => post(`${P}/tasks/${x.taskId}/verification`, { accept: true })}>{t('perfVerify')}</button>
                    <button className="btn small" disabled={step.busy} onClick={() => post(`${P}/tasks/${x.taskId}/verification`, { accept: false })}>{t('perfReopen')}</button></>)}
                </span>])} />)}
          {can('reports.facility-performance.assign') && (
            <Form busy={step.busy} submitLabel={t('perfAssignDo')} onSubmit={() => post(`${base}/tasks`, { taskId: key.forContent({ id, ...tk }), ...tk })}>
              <Field label={t('perfReason')}>{(fid) => <select id={fid} value={tk.reasonCode} onChange={(e) => setTk({ ...tk, reasonCode: e.target.value })}>{REASONS.map((c) => <option key={c} value={c}>{t(`perfr.${c}` as Key)}</option>)}</select>}</Field>
              <Field label={t('perfAssignee')}>{(fid) => <input id={fid} value={tk.assignedTo} onChange={(e) => setTk({ ...tk, assignedTo: e.target.value })} required maxLength={120} />}</Field>
            </Form>)}
          {step.status}
        </Section>
      </>)}
    </Page>
  );
}

export function PerformanceReports() {
  const { t, lang } = useSession();
  const [period, setPeriod] = useState(lastMonth);
  const [last, setLast] = useState('');
  const [asked, setAsked] = useState(`period=${lastMonth()}`);
  const rep = useLoad(() => (asked ? api<Report>('GET', `${P}/report?${asked}`) : Promise.resolve(null as Report | null)), [asked]);
  return (
    <Page areaKey="reportsFacilityPerformance" kind="reports" title={t('reportsTitle', { area: t('nav.reportsFacilityPerformance') })}>
      <Section title={t('perfReportFor')}>
        <Form busy={false} submitLabel={t('perfShow')} onSubmit={() => setAsked(new URLSearchParams({ period, ...(last ? { periodEnd: last } : {}) }).toString())}>
          <Field label={t('perfPeriod')}>{(id) => <input id={id} type="month" value={period} onChange={(e) => setPeriod(e.target.value)} required />}</Field>
          <Field label={t('repMonthTo')} hint={t('repHintYear')}>{(id) => <input id={id} type="month" value={last} min={period || undefined} onChange={(e) => setLast(e.target.value)} />}</Field>
        </Form>
      </Section>
      <Async load={rep}>{(r) => r && (
        <Section title={`${t('perfReportFor')} ${r.period}`}>
          <Facts items={[{ label: t('perfOverall'), value: r.overallCompletenessPercent === null ? '—' : `${r.overallCompletenessPercent} %` }, { label: t('perfNoReportCount'), value: r.facilitiesNoReport }, { label: t('perfExcluded'), value: r.excludedIneligible }]} />
          <ReportExport path={`${P}/report/export?${asked}`} filename="facility-performance-report.csv" />
          <MoreRows key={asked} rows={r.rows ?? []}>{(shown) => <Table paged caption={t('perfReportFor')} head={[t('perfFacility'), ...((r.rows ?? []).some((x) => x.month) ? [t('perfPeriod')] : []), t('perfReceived'), t('perfCompleteness'), t('perfTimeliness'), t('perfCasesReported'), t('status'), t('perfOpenTasks')]}
            rows={shown.map((x) => [x.officialCode ?? '—', ...(x.month ? [monthText(x.month, lang)] : []), `${x.received} / ${x.expected}`, `${x.completenessPercent} %`, x.timelinessPercent === null ? '—' : `${x.timelinessPercent} %`, x.casesReported === null ? t('perfNoReport') : String(x.casesReported), <span key="s"><Status s={x.status} /> {x.unusual && <StatusBadge text={t('perfUnusual')} tone="warning" />}</span>, String(x.openTasks)])} />}</MoreRows>
        </Section>)}</Async>
    </Page>
  );
}
