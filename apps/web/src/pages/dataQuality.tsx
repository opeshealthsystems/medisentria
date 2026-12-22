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

interface Issue { issueId: string; ruleCode: string; sourceRef: string; severity: string; observed: string; state: string; owner: string | null; correctionRef: string | null; corrector: string | null; createdAt: string }
interface Rep { unresolvedByRule: Record<string, number>; unresolvedBySeverity: Record<string, number>; resolved: number; detectedByMonth: Record<string, number> }

const Q = '/reports/data-quality';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'RESOLVED' ? 'success' : s === 'CORRECTED' ? 'info' : s === 'REOPENED' ? 'danger' : 'warning') as 'success' | 'info' | 'danger' | 'warning';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`dqs.${s}` as Key)} tone={sTone(s)} />; }

export function QualityWorkspace() {
  const { t, can } = useSession();
  const list = usePagedList<Issue>(`${Q}/issues`);
  const detect = useAction();
  const [found, setFound] = useState<string | null>(null);
  const run = async () => { const r = await detect.run(() => api<{ newIssues: number; alreadyKnown: number }>('POST', `${Q}/detections`, {})); if (r) { setFound(t('dqFound', { n: String(r.newIssues), k: String(r.alreadyKnown) })); list.reload(); } };
  return (
    <Page areaKey="reportsDataQuality" kind="workspace" title={t('nav.reportsDataQuality')} description={t('desc.reportsDataQuality')}>
      <Notice kind="info" role="note">{t('dqNote')}</Notice>
      {can('reports.data-quality.detect') && (
        <Section title={t('dqDetect')}>
          <div className="row-actions"><button className="btn" disabled={detect.busy} onClick={run}>{t('dqDetectDo')}</button></div>
          {found && <p role="status">{found}</p>}{detect.status}
        </Section>)}
      <Section title={t('dqIssues')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('dqNone')}</p> : (
          <Table paged caption={t('dqIssues')} head={[t('dqRule'), t('dqSeverity'), t('dqObserved'), t('status'), t('actions')]}
            rows={rows.map((i) => [t(`dqr.${i.ruleCode}` as Key), t(`dqv.${i.severity}` as Key), i.observed, <State key="s" s={i.state} />, <Link key={i.issueId} className="btn small" to={paths.record('reportsDataQuality', i.issueId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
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
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Issue>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  return (
    <Page areaKey="reportsDataQuality" kind="record" title={t('recordTitle', { area: t('nav.reportsDataQuality') })} recordLabel={v ? t(`dqr.${v.ruleCode}` as Key) : undefined}>
      <Async load={iss}>{() => null}</Async>
      {v && (
        <Section title={t(`dqr.${v.ruleCode}` as Key)}>
          <dl className="facts">
            <dt>{t('status')}</dt><dd><State s={v.state} /></dd>
            <dt>{t('dqSeverity')}</dt><dd>{t(`dqv.${v.severity}` as Key)}</dd>
            <dt>{t('dqObserved')}</dt><dd>{v.observed}</dd>
            <dt>{t('dqOwner')}</dt><dd>{v.owner ?? '—'}</dd>
            <dt>{t('dqCorrection')}</dt><dd>{v.correctionRef ?? '—'}</dd>
            <dt>{t('dqDetected')}</dt><dd>{when(v.createdAt, lang)}</dd>
          </dl>
          <p className="muted">{t('dqSourceNote')}</p>
          <Field label={t('dqInput')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <div className="row-actions" aria-live="polite">
            {['OPEN', 'ASSIGNED', 'REOPENED'].includes(v.state) && can('reports.data-quality.detect') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('assignment', { owner: text })}>{t('dqAssign')}</button>}
            {v.state === 'ASSIGNED' && can('reports.data-quality.correct') && <button className="btn small" disabled={!text || step.busy} onClick={() => run('correction', { correctionRef: text })}>{t('dqReportFix')}</button>}
            {v.state === 'CORRECTED' && can('reports.data-quality.detect') && (<>
              <button className="btn small" disabled={step.busy} onClick={() => run('verification', { accept: true })}>{t('dqVerify')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => run('verification', { accept: false })}>{t('dqReopen')}</button></>)}
          </div>
          {step.status}
        </Section>)}
    </Page>
  );
}

export function QualityReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${Q}/report`));
  return (
    <Page areaKey="reportsDataQuality" kind="reports" title={t('reportsTitle', { area: t('nav.reportsDataQuality') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('dqUnresolved')}>
          {Object.keys(x.unresolvedByRule ?? {}).length === 0 ? <p className="muted">{t('dqNone')}</p> : (
            <Table caption={t('dqUnresolved')} head={[t('dqRule'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.unresolvedByRule ?? {}).map(([k, n]) => [t(`dqr.${k}` as Key), String(n)])} />)}
          <Table caption={t('dqBySeverity')} head={[t('dqSeverity'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.unresolvedBySeverity ?? {}).map(([k, n]) => [t(`dqv.${k}` as Key), String(n)])} />
          <p>{t('dqResolved')}: {x.resolved}</p>
        </Section>
        <Section title={t('dqTrend')}>
          <Table caption={t('dqTrend')} head={[t('perfPeriod'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.detectedByMonth ?? {}).map(([k, n]) => [k, String(n)])} />
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${Q}/report/export`} filename="data-quality-report.csv" />}
    </Page>
  );
}
