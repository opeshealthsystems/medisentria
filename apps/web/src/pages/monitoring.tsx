import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Pager, FilterBar } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface EventView { kind: string; ref: string | null; actor: string; at: string }
interface Incident { incidentId: string; serviceRef: string; tenantScope: string; severity: string; metricRef: string; sloTarget: number; observedValue: number; burnRate: number; status: string;
  blastRadius: string | null; affectedServices: number | null; incidentOwner: string | null; mitigation: string | null; changeRef: string | null; mitigatedBy: string | null;
  recoveryRef: string | null; recoveredValue: number | null; recoveredBy: string | null; reviewRef: string | null; detectedBy: string; detectedAt: string; minutesToRecover: number | null; timeline: EventView[] }
interface ServiceLine { serviceRef: string; incidents: number; open: number; worstBurnRate: number; lowestObservedValue: number; meanMinutesToRecover: number | null }
interface Resources { heapUsedBytes: number; heapMaxBytes: number; availableProcessors: number; systemLoadAverage: number | null; uptimeSeconds: number; measuredAt: string }
interface Rep { incidents: number; open: number; bySeverity: Record<string, number>; services: ServiceLine[]; resources: Resources; sourceWatermark: string | null }

const A = '/operations/monitoring';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const STATUSES = ['DETECTED', 'TRIAGED', 'MITIGATED', 'RECOVERED', 'REVIEWED'];
const SEVERITIES = ['SEV1', 'SEV2', 'SEV3', 'SEV4'];
const SEV: Record<string, 'neutral' | 'info' | 'warning' | 'danger'> = { SEV1: 'danger', SEV2: 'warning', SEV3: 'info', SEV4: 'neutral' };
const RADII = ['SINGLE_SERVICE', 'SINGLE_TENANT', 'MULTI_TENANT', 'PLATFORM'];
const MITIGATIONS = ['ROLLBACK', 'SCALE_OUT', 'FAILOVER', 'RATE_LIMIT', 'RESTART', 'FEATURE_DISABLE'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const pct = (v: number | null) => (v == null ? '—' : `${(v * 100).toFixed(3)} %`);
const tone = (s: string) => (s === 'REVIEWED' || s === 'RECOVERED' ? 'success' : s === 'DETECTED' ? 'danger' : 'info') as 'success' | 'danger' | 'info';
function IStatus({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`mons.${s}` as Key)} tone={tone(s)} />; }

export function MonitoringWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', search: '', periodStart: '', periodEnd: '' });
  const [applied, setApplied] = useState(filter);
  const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
  const list = usePagedList<Incident>(`${A}/incidents${qs ? `?${qs}` : ''}`, 15);
  const detect = useAction();
  const [f, setF] = useState({ serviceRef: '', tenantScope: 'tenant', severity: 'SEV2', metricRef: '', sloTarget: '0.999', observedValue: '' });
  const doDetect = async () => {
    const incidentId = key.forContent(f);
    const v = await detect.run(() => api<Incident>('POST', `${A}/incidents`, { incidentId, ...f, sloTarget: Number(f.sloTarget), observedValue: Number(f.observedValue) }));
    if (v) { key.done(); nav(paths.record('operationsMonitoring', v.incidentId)); }
  };
  return (
    <Page areaKey="operationsMonitoring" kind="workspace" title={t('nav.operationsMonitoring')} description={t('desc.operationsMonitoring')}>
      <ReportBoard<Rep> areaKey="operationsMonitoring" charts={(r) => [
        { title: t('opsBySeverity'), rows: SEVERITIES.map((x) => ({ label: t(`monsev.${x}` as Key), value: r.bySeverity?.[x] ?? 0, tone: x === 'SEV1' ? 'act' as const : x === 'SEV2' ? 'wait' as const : undefined })) },
        { title: t('opsMinutesToRecover'), empty: t('monrNoRecovery'), rows: (r.services ?? []).filter((x) => x.meanMinutesToRecover !== null && x.meanMinutesToRecover !== undefined).sort((a, b) => (b.meanMinutesToRecover ?? 0) - (a.meanMinutesToRecover ?? 0)).map((x) => ({ label: readable(x.serviceRef), value: Math.round(x.meanMinutesToRecover ?? 0), text: `${Math.round(x.meanMinutesToRecover ?? 0)} min` })) },
        { title: t('monResources'), rows: r.resources ? [{ label: t('monrHeap'), value: Math.round(r.resources.heapUsedBytes / 1048576), text: `${Math.round(r.resources.heapUsedBytes / 1048576)} MB` }, { label: t('opsMemoryLimit'), value: Math.round(r.resources.heapMaxBytes / 1048576), text: `${Math.round(r.resources.heapMaxBytes / 1048576)} MB` }] : [], note: r.resources ? `${t('monrUptime')}: ${Math.round(r.resources.uptimeSeconds / 60)}` : undefined }]} />
      <Section title={t('monList')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(filter); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('monAny')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`mons.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('monSearch')}>{(id) => <input id={id} value={filter.search} maxLength={100} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
          <Field label={t('monFrom')}>{(id) => <input id={id} type="date" value={filter.periodStart} onChange={(e) => setFilter({ ...filter, periodStart: e.target.value })} />}</Field>
          <Field label={t('monTo')}>{(id) => <input id={id} type="date" value={filter.periodEnd} onChange={(e) => setFilter({ ...filter, periodEnd: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('monFilterDo')}</button></div>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('monNone')}</p> : (
          <Table paged caption={t('monList')} head={[t('monService'), t('monSeverity'), t('monWhen'), t('monBurn'), t('status'), t('actions')]}
            rows={rows.map((x) => [readable(x.serviceRef), <StatusBadge key="v" text={t(`monsev.${x.severity}` as Key)} tone={SEV[x.severity] ?? 'neutral'} />, when(x.detectedAt, lang), String(x.burnRate), <IStatus key="s" s={x.status} />, <Link key={x.incidentId} className="btn small" to={paths.record('operationsMonitoring', x.incidentId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('operations.monitoring.operate') && (
        <Entry title={t('monDetect')}>
          <Form busy={detect.busy} submitLabel={t('monDetectDo')} onSubmit={doDetect}>
            <Field label={t('monService')}>{(id) => <input id={id} value={f.serviceRef} onChange={(e) => setF({ ...f, serviceRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('monScope')}>{(id) => <input id={id} value={f.tenantScope} onChange={(e) => setF({ ...f, tenantScope: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('monSeverity')}>{(id) => <select id={id} value={f.severity} onChange={(e) => setF({ ...f, severity: e.target.value })}>{SEVERITIES.map((s) => <option key={s} value={s}>{t(`monsev.${s}` as Key)}</option>)}</select>}</Field>
            <Field label={t('monMetric')}>{(id) => <input id={id} value={f.metricRef} onChange={(e) => setF({ ...f, metricRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('monTarget')}>{(id) => <input id={id} type="number" step="0.000001" min="0.000001" max="0.999999" value={f.sloTarget} onChange={(e) => setF({ ...f, sloTarget: e.target.value })} required />}</Field>
            <Field label={t('monObserved')}>{(id) => <input id={id} type="number" step="0.000001" min="0" max="1" value={f.observedValue} onChange={(e) => setF({ ...f, observedValue: e.target.value })} required />}</Field>
          </Form>{detect.status}
        </Entry>)}
      <PageNote>{t('monNote')}</PageNote>
    </Page>
  );
}

export function MonitoringRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const enc = encodeURIComponent(id ?? '');
  const w = useLoad(() => api<Incident>('GET', `${A}/incidents/${enc}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Incident | null>(null);
  const [tf, setTf] = useState({ blastRadius: 'SINGLE_SERVICE', affectedServices: '1', incidentOwner: '' });
  const [mf, setMf] = useState({ mitigation: 'ROLLBACK', changeRef: '' });
  const [rf, setRf] = useState({ recoveryRef: '', measuredValue: '' });
  const [review, setReview] = useState('');
  const v = cur ?? w.data;
  const post = async (path: string, body: object) => { const r = await step.run(() => api<Incident>('POST', `${A}/incidents/${enc}/${path}`, body)); if (r) setCur(r); };
  const operate = can('operations.monitoring.operate'), mitigate = can('operations.monitoring.mitigate'), reviewer = can('operations.monitoring.review');
  return (
    <Page areaKey="operationsMonitoring" kind="record" title={t('recordTitle', { area: t('nav.operationsMonitoring') })} recordLabel={v ? v.serviceRef : undefined}>
      <Async load={w}>{() => null}</Async>
      {v && (<>
        <Section title={`${readable(v.serviceRef)} · ${readable(v.metricRef)}`}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><IStatus s={v.status} /></dd></div>
            <div><dt>{t('monSeverity')}</dt><dd>{t(`monsev.${v.severity}` as Key)}</dd></div>
            <div><dt>{t('monScope')}</dt><dd>{readable(v.tenantScope)}</dd></div>
            <div><dt>{t('monTarget')}</dt><dd>{pct(v.sloTarget)}</dd></div>
            <div><dt>{t('monObserved')}</dt><dd>{pct(v.observedValue)}</dd></div>
            <div><dt>{t('monBurn')}</dt><dd>{v.burnRate}</dd></div>
            <div><dt>{t('monBlast')}</dt><dd>{v.blastRadius ? `${t(`monbr.${v.blastRadius}` as Key)} (${v.affectedServices})` : '—'}</dd></div>
            <div><dt>{t('monOwner')}</dt><dd>{personText(v.incidentOwner)}</dd></div>
            <div><dt>{t('monMitigation')}</dt><dd>{v.mitigation ? `${t(`monm.${v.mitigation}` as Key)} · ${v.changeRef}` : '—'}</dd></div>
            <div><dt>{t('monRecovery')}</dt><dd>{v.recoveryRef ? `${v.recoveryRef} · ${pct(v.recoveredValue)}` : '—'}</dd></div>
            <div><dt>{t('monReview')}</dt><dd>{v.reviewRef ?? '—'}</dd></div>
          </dl>
        </Section>
        {v.status === 'DETECTED' && operate && (
          <Section title={t('monTriage')}>
            <Form busy={step.busy} submitLabel={t('monTriageDo')} onSubmit={() => post('triage', { ...tf, affectedServices: Number(tf.affectedServices) })}>
              <Field label={t('monBlast')}>{(fid) => <select id={fid} value={tf.blastRadius} onChange={(e) => setTf({ ...tf, blastRadius: e.target.value })}>{RADII.map((r) => <option key={r} value={r}>{t(`monbr.${r}` as Key)}</option>)}</select>}</Field>
              <Field label={t('monAffected')}>{(fid) => <input id={fid} type="number" min="1" max="10000" value={tf.affectedServices} onChange={(e) => setTf({ ...tf, affectedServices: e.target.value })} required />}</Field>
              <Field label={t('monOwner')}>{(fid) => <input id={fid} value={tf.incidentOwner} onChange={(e) => setTf({ ...tf, incidentOwner: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
        {v.status === 'TRIAGED' && mitigate && (
          <Section title={t('monMitigate')}>
            <p className="muted">{t('monMitigateHelp')}</p>
            <Form busy={step.busy} submitLabel={t('monMitigateDo')} onSubmit={() => post('mitigation', mf)}>
              <Field label={t('monMitigation')}>{(fid) => <select id={fid} value={mf.mitigation} onChange={(e) => setMf({ ...mf, mitigation: e.target.value })}>{MITIGATIONS.map((m) => <option key={m} value={m}>{t(`monm.${m}` as Key)}</option>)}</select>}</Field>
              <Field label={t('monChange')}>{(fid) => <input id={fid} value={mf.changeRef} onChange={(e) => setMf({ ...mf, changeRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {v.status === 'MITIGATED' && operate && (
          <Section title={t('monVerify')}>
            <p className="muted">{t('monVerifyHelp')}</p>
            <Form busy={step.busy} submitLabel={t('monVerifyDo')} onSubmit={() => post('recovery', { ...rf, measuredValue: Number(rf.measuredValue) })}>
              <Field label={t('monRecovery')}>{(fid) => <input id={fid} value={rf.recoveryRef} onChange={(e) => setRf({ ...rf, recoveryRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('monMeasured')}>{(fid) => <input id={fid} type="number" step="0.000001" min="0" max="1" value={rf.measuredValue} onChange={(e) => setRf({ ...rf, measuredValue: e.target.value })} required />}</Field>
            </Form>
          </Section>)}
        {v.status === 'RECOVERED' && reviewer && (
          <Section title={t('monPublish')}>
            <Form busy={step.busy} submitLabel={t('monPublishDo')} onSubmit={() => post('review', { reviewRef: review })}>
              <Field label={t('monReview')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {step.status}
        <Section title={t('monTimeline')}>
          <Table caption={t('monTimeline')} head={[t('what'), t('monRef'), t('monBy'), t('monWhen')]}
            rows={(v.timeline ?? []).map((e) => [t(`mone.${e.kind}` as Key), e.ref ?? '—', personText(e.actor), when(e.at, lang)])} />
        </Section>
      </>)}
    </Page>
  );
}

export function MonitoringReports() {
  const { t, lang } = useSession();
  const [p, setP] = useState({ periodStart: '', periodEnd: '' });
  const [applied, setApplied] = useState(p);
  const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
  const r = useLoad(() => api<Rep>('GET', `${A}/report${qs ? `?${qs}` : ''}`), [qs]);
  const mb = (b: number) => `${Math.round(b / 1048576)} MB`;
  return (
    <Page areaKey="operationsMonitoring" kind="reports" title={t('reportsTitle', { area: t('nav.operationsMonitoring') })}>
      <Section title={t('monPeriod')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(p); }}>
          <Field label={t('monFrom')}>{(id) => <input id={id} type="date" value={p.periodStart} onChange={(e) => setP({ ...p, periodStart: e.target.value })} />}</Field>
          <Field label={t('monTo')}>{(id) => <input id={id} type="date" value={p.periodEnd} onChange={(e) => setP({ ...p, periodEnd: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('monFilterDo')}</button></div>
        </FilterBar>
      </Section>
      <Async load={r}>{(x) => (<>
        <Section title={t('monSummary')}>
          <p className="muted">{t('monWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : t('monNoData')}</p>
          <Table caption={t('monSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('monrIncidents'), String(x.incidents)], [t('monrOpen'), String(x.open)],
            ...SEVERITIES.map((s) => [t(`monsev.${s}` as Key), String(x.bySeverity?.[s] ?? 0)])]} />
        </Section>
        <Section title={t('monServices')}>
          {(x.services ?? []).length === 0 ? <p className="muted">{t('monNone')}</p> : (
            <Table caption={t('monServices')} head={[t('monService'), t('monrIncidents'), t('monrOpen'), t('monBurn'), t('monrLowest'), t('monrMttr')]}
              rows={(x.services ?? []).map((s) => [s.serviceRef, String(s.incidents), String(s.open), String(s.worstBurnRate), pct(s.lowestObservedValue), s.meanMinutesToRecover == null ? t('monrNoRecovery') : String(Math.round(s.meanMinutesToRecover))])} />)}
        </Section>
        <Section title={t('monResources')}>
          <Table caption={t('monResources')} head={[t('what'), t('monValue')]} rows={[[t('monrHeap'), `${mb(x.resources?.heapUsedBytes)} / ${mb(x.resources?.heapMaxBytes)}`],
            [t('monrCpu'), String(x.resources?.availableProcessors)], [t('monrLoad'), x.resources?.systemLoadAverage == null ? t('monrUnavailable') : x.resources?.systemLoadAverage.toFixed(2)],
            [t('monrUptime'), String(Math.round(x.resources?.uptimeSeconds / 60))], [t('monrMeasured'), when(x.resources?.measuredAt, lang)]]} />
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${A}/report/export${qs ? `?${qs}` : ''}`} filename="monitoring-report.csv" />}
    </Page>
  );
}
