import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, usePlaceNames } from '../components/OpsBoard';
import { dayText, personText, productText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { reasonText } from '../codes';
import { ReportExport } from '../components/ReportExport';

interface Sensor { sensorRef: string; locationRef: string; calibrationRef: string | null; calibratedUntil: string | null; calibrationState: string; lastReadingAt: string | null; freshness: string }
interface Lot { lotId: string; lotRef: string; productRef: string; locationRef: string; sourceOwner: string }
interface Policy { policyId: string; productRef: string; versionLabel: string; minC: number | null; maxC: number | null; maxMinutesOutside: number; proposedBy: string; state: string; approvedBy: string | null; approvalRef: string | null }
interface Reading { readingId: string; sensorRef: string; lotRef: string; reading: number; unit: string; observedAt: string; receivedAt: string; sensorState: string; calibrationRef: string | null; policyVersion: string | null; assessment: string; excursionId: string | null }
interface Link { linkId: string; locationRef: string; facilityRef: string | null; proposedBy: string; state: string; decidedBy: string | null; approvalRef: string | null }
interface Alert { sensorRef: string; assessment: string; lastObservedAt: string; readings: number }
interface Quarantine { requestId: string; reasonCode: string; requestedBy: string; addressedTo: string; requestedAt: string; state: string; ref: string | null; reasonOfDecline: string | null; respondedBy: string | null }
interface Disposition { decision: string; basisRef: string; actor: string; at: string }
interface Excursion {
  excursionId: string; lotRef: string; productRef: string; sensorRef: string; locationRef: string; sourceOwner: string; policyVersion: string; minC: number | null; maxC: number | null; maxMinutesOutside: number;
  detectedAt: string; state: string; quarantines: Quarantine[]; dispositions: Disposition[]; executionRef: string | null; minutesToDisposition: number | null; readings: Reading[];
}
interface Rep {
  readings: number; notAssessed: number; excursions: number; openExcursions: number; awaitingQuarantineRequest: number; openQuarantines: number; released: number; discarded: number; retestPending: number; reconciled: number;
  unknownSensorAlerts: number; uncalibratedSensorAlerts: number; sensorsWithOpenAlert: number; sensorsSilent: number; sensorsNeverReported: number; dispositioned: number; averageMinutesToDisposition: number | null;
}

const C = '/logistics/cold-chain';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const REF = '[A-Za-z0-9_.:\\-]{1,255}';
const NOTE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const tone = (s: string): 'danger' | 'warning' | 'success' | 'info' => ((s ?? '').startsWith('ALERT_') || s === 'EXCURSION' || s === 'DISCARDED' || s === 'REJECTED' || s === 'DETECTED' || s === 'QUARANTINE_DECLINED' || s === 'UNKNOWN' ? 'danger'
  : s === 'OUT_OF_LIMITS_WITHIN_TOLERANCE' || s === 'NO_APPROVED_POLICY' || s === 'SILENT' || s === 'NO_DATA' || s === 'UNCALIBRATED' || s === 'RETEST_PENDING' || s === 'QUARANTINE_REQUESTED' || s === 'PROPOSED' ? 'warning'
    : s === 'WITHIN_LIMITS' || s === 'RELEASED' || s === 'RECONCILED' || s === 'APPROVED' || s === 'FRESH' || s === 'CALIBRATED' || s === 'QUARANTINED' ? 'success' : 'info');
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`ccs.${s}` as Key)} tone={tone(s)} />; }
const limits = (min: number | null, max: number | null) => `${min ?? '—'} … ${max ?? '—'} °C`;

function Text({ label, value, set, pattern, type, required = true, max }: { label: string; value: string; set: (v: string) => void; pattern?: string; type?: string; required?: boolean; max?: number }) {
  return <Field label={label}>{(id) => <input id={id} type={type} value={value} onChange={(e) => set(e.target.value)} required={required} pattern={pattern} maxLength={max} step={type === 'number' ? 'any' : undefined} />}</Field>;
}

function IngestForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession();
  const key = useRequestKey(); const act = useAction();
  const [f, setF] = useState({ sensorRef: '', lotRef: '', reading: '', observedAt: '' });
  return (
    <Form busy={act.busy} submitLabel={t('ccIngestDo')} onSubmit={async () => {
      const body = { readingId: key.forContent(f), sensorRef: f.sensorRef, lotRef: f.lotRef, reading: Number(f.reading), unit: 'CEL', observedAt: new Date(f.observedAt).toISOString() };
      const r = await act.run(() => api<Reading>('POST', `${C}/readings`, body));
      if (r) { key.done(); setF({ sensorRef: '', lotRef: '', reading: '', observedAt: '' }); onDone(); }
    }}>
      <Text label={t('ccSensor')} value={f.sensorRef} set={(v) => setF({ ...f, sensorRef: v })} pattern={REF} />
      <Text label={t('ccLot')} value={f.lotRef} set={(v) => setF({ ...f, lotRef: v })} pattern={REF} />
      <Text label={t('ccReading')} value={f.reading} set={(v) => setF({ ...f, reading: v })} type="number" />
      <Text label={t('ccObservedAt')} value={f.observedAt} set={(v) => setF({ ...f, observedAt: v })} type="datetime-local" />
      {act.status}
    </Form>
  );
}

function SensorForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const act = useAction(); const calKey = useRequestKey();
  const [f, setF] = useState({ sensorRef: '', locationRef: '' });
  const [c, setC] = useState({ sensorRef: '', calibrationRef: '', validFrom: '', validUntil: '' });
  return (<>
    <Form busy={act.busy} submitLabel={t('ccSensorDo')} onSubmit={async () => { if (await act.run(() => api<Sensor>('POST', `${C}/sensors`, f))) { setF({ sensorRef: '', locationRef: '' }); onDone(); } }}>
      <Text label={t('ccSensor')} value={f.sensorRef} set={(v) => setF({ ...f, sensorRef: v })} pattern={REF} />
      <Text label={t('ccLocation')} value={f.locationRef} set={(v) => setF({ ...f, locationRef: v })} pattern={REF} />
    </Form>
    <Form busy={act.busy} submitLabel={t('ccCalDo')} onSubmit={async () => {
      const r = await act.run(() => api<Sensor>('POST', `${C}/sensors/${encodeURIComponent(c.sensorRef)}/calibrations`, { calibrationId: calKey.forContent(c), calibrationRef: c.calibrationRef, validFrom: c.validFrom, validUntil: c.validUntil }));
      if (r) { calKey.done(); setC({ sensorRef: '', calibrationRef: '', validFrom: '', validUntil: '' }); onDone(); }
    }}>
      <Text label={t('ccCalSensor')} value={c.sensorRef} set={(v) => setC({ ...c, sensorRef: v })} pattern={REF} />
      <Text label={t('ccCalRef')} value={c.calibrationRef} set={(v) => setC({ ...c, calibrationRef: v })} pattern={NOTE} />
      <Text label={t('ccValidFrom')} value={c.validFrom} set={(v) => setC({ ...c, validFrom: v })} type="date" />
      <Text label={t('ccValidUntil')} value={c.validUntil} set={(v) => setC({ ...c, validUntil: v })} type="date" />
    </Form>
    {act.status}
  </>);
}

function LotForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const act = useAction(); const key = useRequestKey();
  const [f, setF] = useState({ lotRef: '', productRef: '', locationRef: '' });
  return (
    <Form busy={act.busy} submitLabel={t('ccLotDo')} onSubmit={async () => { const r = await act.run(() => api<Lot>('POST', `${C}/lots`, { lotId: key.forContent(f), ...f })); if (r) { key.done(); setF({ lotRef: '', productRef: '', locationRef: '' }); onDone(); } }}>
      <Text label={t('ccLot')} value={f.lotRef} set={(v) => setF({ ...f, lotRef: v })} pattern={REF} />
      <Text label={t('ccProduct')} value={f.productRef} set={(v) => setF({ ...f, productRef: v })} pattern={REF} />
      <Text label={t('ccLocation')} value={f.locationRef} set={(v) => setF({ ...f, locationRef: v })} pattern={REF} />
      {act.status}
    </Form>
  );
}

function PolicyForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const act = useAction(); const key = useRequestKey();
  const [f, setF] = useState({ productRef: '', versionLabel: '', minC: '', maxC: '', maxMinutesOutside: '0' });
  return (
    <Form busy={act.busy} submitLabel={t('ccPolicyDo')} onSubmit={async () => {
      const body = { policyId: key.forContent(f), productRef: f.productRef, versionLabel: f.versionLabel, minC: f.minC === '' ? null : Number(f.minC), maxC: f.maxC === '' ? null : Number(f.maxC), maxMinutesOutside: Number(f.maxMinutesOutside) };
      const r = await act.run(() => api<Policy>('POST', `${C}/policies`, body));
      if (r) { key.done(); setF({ productRef: '', versionLabel: '', minC: '', maxC: '', maxMinutesOutside: '0' }); onDone(); }
    }}>
      <Text label={t('ccProduct')} value={f.productRef} set={(v) => setF({ ...f, productRef: v })} pattern={REF} />
      <Text label={t('ccVersion')} value={f.versionLabel} set={(v) => setF({ ...f, versionLabel: v })} pattern={CODE} />
      <Text label={t('ccMin')} value={f.minC} set={(v) => setF({ ...f, minC: v })} type="number" required={false} />
      <Text label={t('ccMax')} value={f.maxC} set={(v) => setF({ ...f, maxC: v })} type="number" required={false} />
      <Text label={t('ccTolerance')} value={f.maxMinutesOutside} set={(v) => setF({ ...f, maxMinutesOutside: v })} type="number" />
      {act.status}
    </Form>
  );
}

const UUID_RE = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}';
function LinkForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const act = useAction(); const key = useRequestKey();
  const [f, setF] = useState({ locationRef: '', facilityRef: '' });
  return (
    <Form busy={act.busy} submitLabel={t('ccLinkDo')} onSubmit={async () => {
      const r = await act.run(() => api<Link>('POST', `${C}/links`, { linkId: key.forContent(f), locationRef: f.locationRef, facilityRef: f.facilityRef.trim() === '' ? null : f.facilityRef.trim() }));
      if (r) { key.done(); setF({ locationRef: '', facilityRef: '' }); onDone(); }
    }}>
      <Text label={t('ccLinkLocation')} value={f.locationRef} set={(v) => setF({ ...f, locationRef: v })} pattern={REF} />
      <Field label={t('ccLinkFacility')} hint={t('ccLinkFacilityHint')}>{(id) => <input id={id} value={f.facilityRef} onChange={(e) => setF({ ...f, facilityRef: e.target.value })} pattern={UUID_RE} maxLength={36} />}</Field>
      {act.status}
    </Form>
  );
}

/** Each fridge's latest readings against the approved limits of its product. The limits are drawn only when an approved policy exists; nothing is assumed. */
function Temperatures({ sensors, policies, lots, name }: { sensors: string[]; policies: Policy[]; lots: Lot[]; name: (sensorRef: string) => string }) {
  const { t, lang } = useSession();
  // A few fridges, each with its own latest readings: the general list of readings may hold only one reading of each fridge.
  const asked = sensors.join('|');
  const load = useLoad(() => Promise.all(sensors.map((x) => api<Reading[]>('GET', `${C}/readings?sensorRef=${encodeURIComponent(x)}&limit=48`))).then((all) => all.flatMap((rows) => (Array.isArray(rows) ? rows : []))), [asked]);
  const readings = [...(load.data ?? [])].sort((a, b) => b.observedAt.localeCompare(a.observedAt));
  const by = new Map<string, Reading[]>();
  for (const r of readings) by.set(r.sensorRef, [...(by.get(r.sensorRef) ?? []), r]);
  const fridges = [...by].filter(([, rows]) => rows.length > 1).sort((a, b) => a[0].localeCompare(b[0]));
  if (fridges.length === 0) return null;
  return (
    <Section title={t('opsTemps')}>
      <div className="ops-temps">{fridges.map(([sensor, newest]) => {
        const rows = [...newest].sort((a, b) => a.observedAt.localeCompare(b.observedAt));
        const product = lots.find((l) => l.lotRef === rows[rows.length - 1].lotRef)?.productRef;
        const limit = policies.find((p) => p.state === 'APPROVED' && p.productRef === product);
        const values = rows.map((r) => Number(r.reading));
        const lo = Math.min(...values, limit?.minC ?? Infinity) - 1, hi = Math.max(...values, limit?.maxC ?? -Infinity) + 1;
        const x = (i: number) => (300 * i) / (rows.length - 1), y = (v: number) => 100 - (100 * (v - lo)) / (hi - lo);
        const out = (v: number) => !!limit && ((limit.minC !== null && v < limit.minC) || (limit.maxC !== null && v > limit.maxC));
        const last = values[values.length - 1], outside = values.filter(out).length;
        return (
          <figure key={sensor} className="ops-temp">
            <figcaption><strong title={sensor}>{name(sensor)}</strong><span className={out(last) ? 'bad' : undefined}>{last.toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { maximumFractionDigits: 1 })} °C</span></figcaption>
            <svg viewBox="0 0 300 100" preserveAspectRatio="none" role="img" aria-label={t('opsTempLabel', { name: name(sensor), last, n: outside, limits: limit ? limits(limit.minC, limit.maxC) : t('opsNoLimits') })}>
              {limit && limit.minC !== null && limit.maxC !== null && <rect className="band" x="0" width="300" y={y(limit.maxC)} height={y(limit.minC) - y(limit.maxC)} />}
              {limit && [limit.minC, limit.maxC].map((v, i) => v !== null && <line key={i} className="limit" x1="0" x2="300" y1={y(v)} y2={y(v)} />)}
              <polyline className="line" points={rows.map((_, i) => `${x(i).toFixed(1)},${y(values[i]).toFixed(1)}`).join(' ')} />
            </svg>
            <p className="muted"><span>{limit ? limits(limit.minC, limit.maxC) : t('opsNoLimits')}</span><span className={outside ? 'bad' : undefined}>{limit ? t('opsOutside', { n: outside }) : ''}</span></p>
          </figure>);
      })}</div>
      <p className="muted">{t('opsTempsNote', { from: when(readings[readings.length - 1]?.observedAt, lang), to: when(readings[0]?.observedAt, lang) })}</p>
    </Section>
  );
}

export function ColdChainWorkspace() {
  const place = usePlaceNames('logistics.cold-chain.read');
  const { t, lang, can } = useSession();
  const alerts = useLoad(() => api<Alert[]>('GET', `${C}/alerts`));
  const excursions = usePagedList<Excursion>(`${C}/excursions`, 10);
  const sensors = usePagedList<Sensor>(`${C}/sensors`, 10);
  const lots = usePagedList<Lot>(`${C}/lots`);
  const policies = usePagedList<Policy>(`${C}/policies`);
  const readings = usePagedList<Reading>(`${C}/readings`, 10);
  const links = usePagedList<Link>(`${C}/links`);
  const spot = (ref: string) => { const l = (links.data ?? []).find((k) => k.locationRef === ref && k.state === 'APPROVED' && k.facilityRef); return l ? place(l.facilityRef) : readable(ref); };
  /** A sensor is named by the facility its place belongs to, once that link is approved. */
  const fridge = (sensorRef: string) => { const at = (lots.data ?? []).find((l) => l.lotRef === (readings.data ?? []).find((r) => r.sensorRef === sensorRef)?.lotRef)?.locationRef; const n = at ? spot(at) : ''; return n && n !== at ? `${n} · ${sensorRef}` : sensorRef; };
  // Fridges with an excursion first, then those that reported last; four at most, so the page stays quick however many fridges report.
  const watched = readings.data && excursions.data ? [...new Set([...excursions.data.filter((e) => e.state !== 'RECONCILED').map((e) => e.sensorRef), ...readings.data.map((r) => r.sensorRef)])].slice(0, 4) : [];
  const decide = useAction();
  const [approval, setApproval] = useState('');
  const [linkApproval, setLinkApproval] = useState('');
  const all = () => { alerts.reload(); excursions.reload(); sensors.reload(); lots.reload(); policies.reload(); readings.reload(); links.reload(); };
  const judgeLink = async (id: string, decision: 'APPROVE' | 'REJECT') => { if (await decide.run(() => api<Link>('POST', `${C}/links/${id}/decision`, { decision, approvalRef: linkApproval }))) links.reload(); };
  const judge = async (id: string, decision: 'APPROVE' | 'REJECT') => { if (await decide.run(() => api<Policy>('POST', `${C}/policies/${id}/decision`, { decision, approvalRef: approval }))) policies.reload(); };
  return (
    <Page areaKey="logisticsColdChain" kind="workspace" title={t('nav.logisticsColdChain')} description={t('desc.logisticsColdChain')}>
      <ReportBoard<Rep> areaKey="logisticsColdChain" charts={(r) => [{ title: t('opsColdOutcome'), rows: [
        { label: t('ccRepAwaiting'), value: r.awaitingQuarantineRequest, tone: 'act' }, { label: t('ccRepOpenQuarantines'), value: r.openQuarantines, tone: 'wait' }, { label: t('ccRepRetest'), value: r.retestPending, tone: 'wait' },
        { label: t('ccRepReleased'), value: r.released, tone: 'ok' }, { label: t('ccRepDiscarded'), value: r.discarded }] }]} />
      <Temperatures sensors={watched} policies={policies.data ?? []} lots={lots.data ?? []} name={fridge} />
      <Section title={t('ccExcursions')}>
        <Async load={excursions}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ccNoExcursions')}</p> : (
          <Table paged caption={t('ccExcursions')} head={[t('ccLot'), t('ccProduct'), t('ccSensor'), t('ccDetected'), t('ccStatus'), t('actions')]}
            rows={rows.map((e) => [e.lotRef, productText(e.productRef, lang), fridge(e.sensorRef), when(e.detectedAt, lang), <State key="s" s={e.state} />, <Link key={e.excursionId} className="btn small" to={paths.record('logisticsColdChain', e.excursionId)}>{t('openRecord')}</Link>])} />))}</Async>
        <Pager list={excursions} count={excursions.data?.length ?? 0} />
      </Section>
      <Section title={t('ccAlerts')}>
        <Async load={alerts}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ccNoAlerts')}</p> : (
          <Table caption={t('ccAlerts')} head={[t('ccSensor'), t('ccStatus'), t('ccLastReading'), t('ccAlertReadings')]}
            rows={rows.map((a) => [fridge(a.sensorRef), <State key="s" s={a.assessment} />, when(a.lastObservedAt, lang), String(a.readings)])} />))}</Async>
      </Section>
      <Section title={t('ccReadings')}>
        <Async load={readings}>{(rows) => (
          <Table paged caption={t('ccReadings')} head={[t('ccSensor'), t('ccLot'), t('ccReading'), t('ccObservedAt'), t('ccAssessment')]}
            rows={rows.map((r) => [fridge(r.sensorRef), r.lotRef, `${r.reading} °C`, when(r.observedAt, lang), <State key="s" s={r.assessment} />])} />)}</Async>
        <Pager list={readings} count={readings.data?.length ?? 0} />
      </Section>
      <Section title={t('ccPolicies')}>
        <p className="muted">{t('ccPolicyNote')}</p>
        <Async load={policies}>{(rows) => (<>
          <Table paged caption={t('ccPolicies')} head={[t('ccProduct'), t('ccVersion'), t('ccLimits'), t('ccTolerance'), t('ccStatus'), t('actions')]}
            rows={rows.map((p) => [productText(p.productRef, lang), p.versionLabel, limits(p.minC, p.maxC), String(p.maxMinutesOutside), <State key="s" s={p.state} />,
              p.state === 'PROPOSED' && can('logistics.cold-chain.decide') ? (<span key="a" className="row-actions">
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => judge(p.policyId, 'APPROVE')}>{t('ccApprove')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => judge(p.policyId, 'REJECT')}>{t('ccReject')}</button>
              </span>) : p.approvalRef ?? ''])} />
          {can('logistics.cold-chain.decide') && rows.some((p) => p.state === 'PROPOSED') && <Text label={t('ccApprovalRef')} value={approval} set={setApproval} pattern={NOTE} required={false} />}
          {decide.status}
        </>)}</Async>
        <Pager list={policies} count={policies.data?.length ?? 0} />
      </Section>
      <Section title={t('ccSensors')}>
        <Async load={sensors}>{(rows) => (
          <Table paged caption={t('ccSensors')} head={[t('ccSensor'), t('ccLocation'), t('ccCalibration'), t('ccStatus'), t('ccFreshness')]}
            rows={rows.map((s) => [s.sensorRef, spot(s.locationRef), s.calibrationRef ? `${s.calibrationRef} (${dayText(s.calibratedUntil, lang)})` : '—', <State key="c" s={s.calibrationState} />, <State key="f" s={s.freshness} />])} />)}</Async><Pager list={sensors} count={sensors.data?.length ?? 0} />
      </Section>
      <Section title={t('ccLinks')}>
        <p className="muted">{t('ccLinksNote')}</p>
        <Async load={links}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ccLinkNone')}</p> : (<>
          <Table paged caption={t('ccLinks')} head={[t('ccLocation'), t('ccLinkFacility'), t('ccStatus'), t('actions')]}
            rows={rows.map((l) => [readable(l.locationRef), l.facilityRef ? place(l.facilityRef) : t('ccLinkWithdrawn'), <State key="s" s={l.state} />,
              l.state === 'PROPOSED' && can('logistics.cold-chain.decide') ? (<span key="a" className="row-actions">
                <button className="btn small" disabled={!linkApproval || decide.busy} onClick={() => judgeLink(l.linkId, 'APPROVE')}>{t('ccLinkApprove')}</button>
                <button className="btn small" disabled={!linkApproval || decide.busy} onClick={() => judgeLink(l.linkId, 'REJECT')}>{t('ccLinkReject')}</button>
              </span>) : l.approvalRef ?? ''])} />
          {can('logistics.cold-chain.decide') && rows.some((l) => l.state === 'PROPOSED') && <Text label={t('ccApprovalRef')} value={linkApproval} set={setLinkApproval} pattern={NOTE} required={false} />}
        </>))}</Async>
        <Pager list={links} count={links.data?.length ?? 0} />
      </Section>
      <Section title={t('ccLots')}>
        <Async load={lots}>{(rows) => (
          <Table paged caption={t('ccLots')} head={[t('ccLot'), t('ccProduct'), t('ccLocation'), t('ccOwner')]} rows={rows.map((l) => [l.lotRef, productText(l.productRef, lang), spot(l.locationRef), personText(l.sourceOwner)])} />)}</Async>
        <Pager list={lots} count={lots.data?.length ?? 0} />
      </Section>
      {can('logistics.cold-chain.ingest') && <Entry title={t('ccIngest')}><IngestForm onDone={all} /></Entry>}
      {can('logistics.cold-chain.register') && <Entry title={t('opsNewLimits')}><PolicyForm onDone={policies.reload} /></Entry>}
      {can('logistics.cold-chain.register') && <Entry title={t('opsNewSensor')}><SensorForm onDone={all} /></Entry>}
      {can('logistics.cold-chain.stock') && <Entry title={t('opsNewLot')}><LotForm onDone={lots.reload} /></Entry>}
      {can('logistics.cold-chain.register') && <Entry title={t('opsNewLink')}><LinkForm onDone={links.reload} /></Entry>}
      <PageNote>{t('ccNote')}</PageNote>
    </Page>
  );
}

export function ColdChainRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const eid = encodeURIComponent(id ?? '');
  const ex = useLoad(() => api<Excursion>('GET', `${C}/excursions/${eid}`), [id]);
  const step = useAction(); const key = useRequestKey();
  const [cur, setCur] = useState<Excursion | null>(null);
  const [reason, setReason] = useState(''); const [ref, setRef] = useState(''); const [decline, setDecline] = useState(''); const [basis, setBasis] = useState(''); const [exec, setExec] = useState('');
  const v = cur ?? ex.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<Excursion>('POST', `${C}/excursions/${eid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  const last = v?.quarantines?.[(v.quarantines ?? []).length - 1];
  return (
    <Page areaKey="logisticsColdChain" kind="record" title={t('recordTitle', { area: t('nav.logisticsColdChain') })} recordLabel={v ? `${v.lotRef} · ${v.sensorRef}` : undefined}>
      <Async load={ex}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.lotRef} · ${productText(v.productRef, lang)}`}>
          <dl className="facts across">
            <div><dt>{t('ccStatus')}</dt><dd><State s={v.state} /></dd></div><div><dt>{t('ccSensor')}</dt><dd>{v.sensorRef}</dd></div><div><dt>{t('ccLocation')}</dt><dd>{readable(v.locationRef)}</dd></div><div><dt>{t('ccOwner')}</dt><dd>{personText(v.sourceOwner)}</dd></div>
            <div><dt>{t('ccPolicyUsed')}</dt><dd>{v.policyVersion} · {limits(v.minC, v.maxC)} · {t('ccTolerance')} {v.maxMinutesOutside}</dd></div><div><dt>{t('ccDetected')}</dt><dd>{when(v.detectedAt, lang)}</dd></div>
            <div><dt>{t('ccTimeToDisposition')}</dt><dd>{v.minutesToDisposition === null ? t('ccNotYet') : `${v.minutesToDisposition} min`}</dd></div><div><dt>{t('ccExecution')}</dt><dd>{v.executionRef ?? '—'}</dd></div>
          </dl>
          {step.status}
        </Section>
        <Section title={t('ccQuarantine')}>
          <p className="muted">{t('ccQuarantineNote')}</p>
          <Table caption={t('ccQuarantine')} head={[t('ccReason'), t('ccRequestedBy'), t('ccAddressedTo'), t('ccStatus'), t('ccReference')]}
            rows={(v.quarantines ?? []).map((q) => [reasonText(q.reasonCode, lang), personText(q.requestedBy), personText(q.addressedTo), <State key="s" s={q.state} />, q.ref ?? q.reasonOfDecline ?? ''])} />
          {can('logistics.cold-chain.quarantine') && (v.state === 'DETECTED' || v.state === 'QUARANTINE_DECLINED') && (
            <Form busy={step.busy} submitLabel={t('ccRequestDo')} onSubmit={() => send('quarantine-requests', { requestId: key.forContent({ reason }), reasonCode: reason }, () => { key.done(); setReason(''); })}>
              <Text label={t('ccReason')} value={reason} set={setReason} pattern={CODE} />
            </Form>)}
          {can('logistics.cold-chain.stock') && last?.state === 'REQUESTED' && (<>
            <Text label={t('ccLocationHeld')} value={ref} set={setRef} pattern={NOTE} required={false} />
            <Text label={t('ccDeclineReason')} value={decline} set={setDecline} pattern={CODE} required={false} />
            <div className="row-actions">
              <button className="btn small" disabled={!ref || step.busy} onClick={() => send('quarantine-response', { decision: 'CONFIRM', ref })}>{t('ccConfirm')}</button>
              <button className="btn small" disabled={!decline || step.busy} onClick={() => send('quarantine-response', { decision: 'DECLINE', reasonCode: decline })}>{t('ccDecline')}</button>
            </div>
          </>)}
        </Section>
        <Section title={t('ccDisposition')}>
          <Table caption={t('ccDisposition')} head={[t('ccDecision'), t('ccBasis'), t('ccBy'), t('ccAt')]}
            rows={(v.dispositions ?? []).map((d) => [t(`ccd.${d.decision}` as Key), d.basisRef, personText(d.actor), when(d.at, lang)])} />
          {can('logistics.cold-chain.dispose') && (v.state === 'QUARANTINED' || v.state === 'RETEST_PENDING') && (<>
            <Text label={t('ccBasisRef')} value={basis} set={setBasis} pattern={NOTE} required={false} />
            <div className="row-actions">
              {(['RELEASE', 'DISCARD', 'RETEST'] as const).map((d) => <button key={d} className="btn small" disabled={!basis || step.busy} onClick={() => send('disposition', { decision: d, basisRef: basis }, () => setBasis(''))}>{t(`ccd.${d}` as Key)}</button>)}
            </div>
          </>)}
          {can('logistics.cold-chain.stock') && (v.state === 'RELEASED' || v.state === 'DISCARDED') && (<>
            <Text label={t('ccExecutionRef')} value={exec} set={setExec} pattern={NOTE} required={false} />
            <div className="row-actions"><button className="btn small" disabled={!exec || step.busy} onClick={() => send('reconcile', { executionRef: exec })}>{t('ccReconcile')}</button></div>
          </>)}
        </Section>
        <Section title={t('ccEvidence')}>
          <Table caption={t('ccEvidence')} head={[t('ccObservedAt'), t('ccReading'), t('ccCalibration'), t('ccAssessment')]}
            rows={(v.readings ?? []).map((r) => [when(r.observedAt, lang), `${r.reading} °C`, r.calibrationRef ?? '—', <State key="s" s={r.assessment} />])} />
        </Section>
      </>)}
    </Page>
  );
}

export function ColdChainReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  return (
    <Page areaKey="logisticsColdChain" kind="reports" title={t('reportsTitle', { area: t('nav.logisticsColdChain') })}>
      <ReportExport path={`${C}/report/export`} filename="cold-chain-report.csv" />
      <Async load={r}>{(x) => (
        <Section title={t('ccSummary')}>
          <Table caption={t('ccSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('ccRepExcursions'), String(x.excursions)], [t('ccRepOpenExcursions'), String(x.openExcursions)], [t('ccRepAwaiting'), String(x.awaitingQuarantineRequest)], [t('ccRepOpenQuarantines'), String(x.openQuarantines)],
            [t('ccRepReleased'), String(x.released)], [t('ccRepDiscarded'), String(x.discarded)], [t('ccRepRetest'), String(x.retestPending)], [t('ccRepReconciled'), String(x.reconciled)],
            [t('ccRepUnknown'), String(x.unknownSensorAlerts)], [t('ccRepUncalibrated'), String(x.uncalibratedSensorAlerts)], [t('ccRepOpenAlerts'), String(x.sensorsWithOpenAlert)],
            [t('ccRepSilent'), String(x.sensorsSilent)], [t('ccRepNever'), String(x.sensorsNeverReported)], [t('ccRepNotAssessed'), `${x.notAssessed} / ${x.readings}`],
            [t('ccRepTime'), x.averageMinutesToDisposition === null ? t('ccNotYet') : `${x.averageMinutesToDisposition} min (${x.dispositioned})`]]} />
        </Section>)}</Async>
    </Page>
  );
}
