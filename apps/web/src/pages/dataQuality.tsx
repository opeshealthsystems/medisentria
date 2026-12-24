import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Section, StatusBadge, Table, useAction, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { oneOf } from '../hooks/useUrlFilters';
import { AreaStrip, BarList, Charts, Facts, useAreaReport } from '../components/AreaBoard';
import { Trend, type TrendPoint } from '../components/Trend';
import { dateText, dayText, monthText } from '../format';

interface Issue { issueId: string; ruleCode: string; sourceRef: string; severity: string; observed: string; state: string; owner: string | null; correctionRef: string | null; corrector: string | null; createdAt: string; facilityRef?: string | null; facilityName?: string | null; period?: string | null }
interface Rep { unresolvedByRule: Record<string, number>; unresolvedBySeverity: Record<string, number>; resolved: number; detectedByMonth: Record<string, number> }

const Q = '/reports/data-quality';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const RULES = ['TIMELINESS_REPORT_OVERDUE', 'COMPLETENESS_REPORT_SHORTENED', 'VALIDITY_OUTDATED_DEFINITION', 'VALIDITY_LICENCE_EXPIRED'] as const;
const ISSUE_STATES = ['OPEN', 'ASSIGNED', 'CORRECTED', 'REOPENED', 'RESOLVED'] as const;
const about = (i: Issue, lang: string) => [i.facilityName, i.period && monthText(i.period, lang)].filter(Boolean).join(' · ') || '—';
/** What the check saw, in words: "2/4" is two of four reports, a date is the day a licence ended. */
const seen = (i: Issue, t: ReturnType<typeof useSession>['t'], lang: string) => { const m = /^(\d+)\/(\d+)$/.exec(i.observed); return m ? t(i.ruleCode === 'COMPLETENESS_REPORT_SHORTENED' ? 'vizRecordsOf' : 'vizReportsOf', { n: m[1], all: m[2] }) : dayText(i.observed, lang); };
const sTone = (s: string) => (s === 'RESOLVED' ? 'success' : s === 'CORRECTED' ? 'info' : s === 'REOPENED' ? 'danger' : 'warning') as 'success' | 'info' | 'danger' | 'warning';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`dqs.${s}` as Key)} tone={sTone(s)} />; }

/** The last twelve months, so a month without a finding is a zero that was counted and not a missing month. */
function monthly(found: Record<string, number> | undefined): TrendPoint[] {
  const d = new Date();
  return Array.from({ length: 12 }, (_, i) => new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() - 11 + i, 1)).toISOString().slice(0, 7)).map((month) => ({ month, value: found?.[month] ?? 0, status: 'OK' }));
}
function QualityCharts({ x }: { x: Rep }) {
  const { t } = useSession();
  const bars = (m: Record<string, number> | undefined, prefix: string) => Object.entries(m ?? {}).sort((a, b) => b[1] - a[1]).map(([k, n]) => ({ key: k, label: t(`${prefix}.${k}` as Key), value: n, tone: k === 'HIGH' ? 'act' as const : k === 'MEDIUM' ? 'wait' as const : undefined }));
  return (
    <Charts>
      <Trend name={t('dqTrend')} trend={monthly(x.detectedByMonth)} />
      <BarList title={t('dqUnresolved')} bars={bars(x.unresolvedByRule, 'dqr')} />
      <BarList title={t('dqBySeverity')} bars={bars(x.unresolvedBySeverity, 'dqv')} />
    </Charts>
  );
}

const RULE_FILTER = { rule: oneOf(RULES) };
export function QualityWorkspace() {
  const { t, lang, can } = useSession();
  const filters = useListFilters(ISSUE_STATES, RULE_FILTER);
  const list = usePagedList<Issue>(`${Q}/issues${filters.query}`, 15);
  const report = useAreaReport<Rep>('reportsDataQuality');
  const detect = useAction();
  const [found, setFound] = useState<string | null>(null);
  const run = async () => { const r = await detect.run(() => api<{ newIssues: number; alreadyKnown: number }>('POST', `${Q}/detections`, {})); if (r) { setFound(t('dqFound', { n: String(r.newIssues), k: String(r.alreadyKnown) })); list.reload(); report.reload(); } };
  return (
    <Page areaKey="reportsDataQuality" kind="workspace" title={t('nav.reportsDataQuality')} description={t('desc.reportsDataQuality')}
      actions={can('reports.data-quality.detect') && <button className="btn primary" disabled={detect.busy} onClick={run}>{t('dqDetectDo')}</button>}>
      {found && <Notice kind="success" role="status">{found}</Notice>}{!found && detect.status}
      <AreaStrip areaKey="reportsDataQuality" report={report} />
      {report.data && !report.error && <QualityCharts x={report.data} />}
      <Section title={t('dqIssues')}>
        <ListFilters filters={filters} statusText={(s) => t(`dqs.${s}` as Key)} searchLabel={t('dqObserved')} dateHint={t('dqDetected')}>
          <Field label={t('dqRule')}>{(id) => <select id={id} value={filters.v.rule ?? ''} onChange={(e) => filters.set({ rule: e.target.value })}><option value="">{t('filterAll')}</option>{RULES.map((r) => <option key={r} value={r}>{t(`dqr.${r}` as Key)}</option>)}</select>}</Field>
        </ListFilters>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'dqNone')}</p> : (
          <Table paged caption={t('dqIssues')} head={[t('dqRule'), t('perfFacility'), t('perfPeriod'), t('dqObserved'), t('dqSeverity'), t('dqDetected'), t('status'), t('actions')]}
            rows={rows.map((i) => [<strong key="r">{t(`dqr.${i.ruleCode}` as Key)}</strong>, i.facilityName ?? '—', <span key="m" className="nowrap">{i.period ? monthText(i.period, lang) : '—'}</span>, <span key="o" className="nowrap">{seen(i, t, lang)}</span>, <StatusBadge key="v" text={t(`dqv.${i.severity}` as Key)} tone={i.severity === 'HIGH' ? 'danger' : 'warning'} />, <span key="d" className="nowrap" title={when(i.createdAt, lang)}>{dateText(i.createdAt, lang)}</span>, <State key="s" s={i.state} />, <Link key={i.issueId} className="btn small" to={paths.record('reportsDataQuality', i.issueId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
        <p className="muted">{t('dqNote')}</p>
      </Section>
    </Page>
  );
}

export function QualityRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const iss = useLoad(() => api<Issue>('GET', `${Q}/issues/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Issue | null>(null);
  const [text, setText] = useState('');
  const v = cur ?? iss.data;
  const base = `${Q}/issues/${encodeURIComponent(id ?? '')}`;
  const fix = can('reports.data-quality.detect');
  const next = !!v && ((['OPEN', 'ASSIGNED', 'REOPENED', 'CORRECTED'].includes(v.state) && fix) || (v.state === 'ASSIGNED' && can('reports.data-quality.correct')));
  // Where the finding is put right: the report obligation or the case it is about, when the person may read it.
  const source = v && v.facilityRef ? (['TIMELINESS_REPORT_OVERDUE', 'COMPLETENESS_REPORT_SHORTENED'].includes(v.ruleCode) && can('reports.facility-performance.read') ? paths.record('reportsFacilityPerformance', v.sourceRef)
    : v.ruleCode === 'VALIDITY_OUTDATED_DEFINITION' && can('surveillance.cases.read') ? paths.record('surveillanceCases', v.sourceRef) : null) : null;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Issue>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  return (
    <Page areaKey="reportsDataQuality" kind="record" title={t('recordTitle', { area: t('nav.reportsDataQuality') })} recordLabel={v ? t(`dqr.${v.ruleCode}` as Key) : undefined}>
      <Async load={iss}>{() => null}</Async>
      {v && (
        <Section title={t(`dqr.${v.ruleCode}` as Key)}>
          <Facts items={[{ label: t('status'), value: <State s={v.state} /> }, { label: t('dqSeverity'), value: <StatusBadge text={t(`dqv.${v.severity}` as Key)} tone={v.severity === 'HIGH' ? 'danger' : 'warning'} /> },
            { label: t('perfFacility'), value: about(v, lang) }, { label: t('dqObserved'), value: seen(v, t, lang) }, { label: t('dqOwner'), value: v.owner ?? '—' }, { label: t('dqCorrection'), value: v.correctionRef ?? '—' }, { label: t('dqDetected'), value: when(v.createdAt, lang) },
            source && { label: t('vizSourceRecord'), value: <Link to={source}>{t('openRecord')}</Link> }]} />
          {next && <div className="next-step">
          {v.state !== 'CORRECTED' && <Field label={t('dqInput')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
          <div className="row-actions" aria-live="polite">
            {['OPEN', 'ASSIGNED', 'REOPENED'].includes(v.state) && can('reports.data-quality.detect') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('assignment', { owner: text })}>{t('dqAssign')}</button>}
            {v.state === 'ASSIGNED' && can('reports.data-quality.correct') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('correction', { correctionRef: text })}>{t('dqReportFix')}</button>}
            {v.state === 'CORRECTED' && can('reports.data-quality.detect') && (<>
              <button className="btn small" disabled={step.busy} onClick={() => run('verification', { accept: true })}>{t('dqVerify')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => run('verification', { accept: false })}>{t('dqReopen')}</button></>)}
          </div>
          </div>}
          {step.status}
          <p className="muted">{t('dqSourceNote')}</p>
        </Section>)}
    </Page>
  );
}

export function QualityReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${Q}/report`));
  return (
    <Page areaKey="reportsDataQuality" kind="reports" title={t('reportsTitle', { area: t('nav.reportsDataQuality') })}>
      <Async load={r}>{(x) => (<>
        <QualityCharts x={x} />
        <Section title={t('dqUnresolved')}>
          {Object.keys(x.unresolvedByRule ?? {}).length === 0 ? <p className="muted">{t('dqNone')}</p> : (
            <Table caption={t('dqUnresolved')} head={[t('dqRule'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.unresolvedByRule ?? {}).map(([k, n]) => [t(`dqr.${k}` as Key), String(n)])} />)}
          <Table caption={t('dqBySeverity')} head={[t('dqSeverity'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.unresolvedBySeverity ?? {}).map(([k, n]) => [t(`dqv.${k}` as Key), String(n)])} />
          <p>{t('dqResolved')}: {x.resolved}</p>
        </Section>
        <Section title={t('dqTrend')}>
          <Table caption={t('dqTrend')} head={[t('perfPeriod'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.detectedByMonth ?? {}).reverse().map(([k, n]) => [monthText(k, lang), String(n)])} />
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${Q}/report/export`} filename="data-quality-report.csv" />}
    </Page>
  );
}
