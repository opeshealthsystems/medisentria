import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, uuid, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, ChartCard, PageNote, usePlaceNames } from '../components/OpsBoard';
import { dayText, personText, productText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { isoDate, oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';

interface Conversion { conversionId: string; productCode: string; fromUnit: string; baseUnit: string; factor: number; proposedBy: string; state: string; approvedBy: string | null; approvalRef: string | null }
interface Snapshot {
  snapshotId: string; productCode: string; lotRef: string; locationRef: string; quantity: number; unit: string; observedAt: string; sourceVersion: number; expiryDate: string | null; avgDailyUse: number | null;
  normalization: string; baseQuantity: number | null; baseUnit: string | null; daysOfStock: number | null; status: string; health: string; receivedBy: string; receivedAt: string; current: boolean;
}
interface Redistribution {
  requestId: string; snapshotId: string; productCode: string; lotRef: string; fromLocationRef: string; toLocationRef: string; baseQuantity: number; baseUnit: string | null; reasonCode: string; requestedBy: string; requestedAt: string;
  state: string; responseRef: string | null; respondedBy: string | null; receiptRef: string | null; receivedBaseQuantity: number | null; receivedBy: string | null;
}
interface Detail { snapshot: Snapshot; history: Snapshot[]; lotsAtLocation: Snapshot[]; redistributions: Redistribution[] }
interface PageData { items: Snapshot[]; nextCursor: number | null; sourceWatermark: string | null }
interface Rep {
  definitionVersion: string; sourceWatermark: string | null; periodStart: string | null; periodEnd: string | null; positions: number; counted: number; unitNotApproved: number; stale: number; stockouts: number; expired: number;
  expiryRisk: number; understock: number; overstock: number; daysOfStockUnknown: number; medianDaysOfStock: number | null; activeFacilities: number; activeFacilitiesNotReporting: number;
  redistributionsOpen: number; redistributionsReconciled: number; redistributionsDiscrepancy: number;
}

const C = '/logistics/commodities';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const REF = '[A-Za-z0-9_.:\\-]{1,255}';
const NOTE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const UNIT = '[A-Za-z0-9_]{1,30}';
const STATUSES = ['UNIT_NOT_APPROVED', 'STALE', 'STOCKOUT', 'EXPIRED', 'EXPIRY_RISK', 'OK'] as const;
const tone = (s: string): 'danger' | 'warning' | 'success' | 'info' => (['STOCKOUT', 'EXPIRED', 'DISCREPANCY', 'REJECTED', 'DECLINED', 'UNDERSTOCK'].includes(s) ? 'danger'
  : ['STALE', 'EXPIRY_RISK', 'UNIT_NOT_APPROVED', 'PROPOSED', 'REQUESTED', 'OVERSTOCK', 'UNKNOWN'].includes(s) ? 'warning'
    : ['OK', 'APPROVED', 'ACCEPTED', 'RECONCILED', 'ADEQUATE', 'NORMALIZED'].includes(s) ? 'success' : 'info');
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`cmds.${s}` as Key)} tone={tone(s)} />; }
const num = (v: number | null | undefined, unit?: string | null) => (v === null || v === undefined ? '—' : `${v}${unit ? ` ${unit}` : ''}`);

function Text({ label, value, set, pattern, type, required = true }: { label: string; value: string; set: (v: string) => void; pattern?: string; type?: string; required?: boolean }) {
  return <Field label={label}>{(id) => <input id={id} type={type} value={value} onChange={(e) => set(e.target.value)} required={required} pattern={pattern} step={type === 'number' ? 'any' : undefined} />}</Field>;
}

function SnapshotForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const key = useRequestKey(); const act = useAction();
  const empty = { productCode: '', lotRef: '', locationRef: '', quantity: '', unit: '', observedAt: '', sourceVersion: '', expiryDate: '', avgDailyUse: '' };
  const [f, setF] = useState(empty);
  return (
    <Form busy={act.busy} submitLabel={t('cmdReceiveDo')} onSubmit={async () => {
      const body = { snapshotId: key.forContent(f), productCode: f.productCode, lotRef: f.lotRef, locationRef: f.locationRef, quantity: Number(f.quantity), unit: f.unit, observedAt: new Date(f.observedAt).toISOString(),
        sourceVersion: Number(f.sourceVersion), expiryDate: f.expiryDate || null, avgDailyUse: f.avgDailyUse === '' ? null : Number(f.avgDailyUse) };
      if (await act.run(() => api<Snapshot>('POST', `${C}/snapshots`, body))) { key.done(); setF(empty); onDone(); }
    }}>
      <Text label={t('cmdProduct')} value={f.productCode} set={(v) => setF({ ...f, productCode: v })} pattern={CODE} />
      <Text label={t('cmdLot')} value={f.lotRef} set={(v) => setF({ ...f, lotRef: v })} pattern={REF} />
      <Text label={t('cmdLocation')} value={f.locationRef} set={(v) => setF({ ...f, locationRef: v })} pattern={REF} />
      <Text label={t('cmdQuantity')} value={f.quantity} set={(v) => setF({ ...f, quantity: v })} type="number" />
      <Text label={t('cmdUnit')} value={f.unit} set={(v) => setF({ ...f, unit: v })} pattern={UNIT} />
      <Text label={t('cmdObservedAt')} value={f.observedAt} set={(v) => setF({ ...f, observedAt: v })} type="datetime-local" />
      <Text label={t('cmdSourceVersion')} value={f.sourceVersion} set={(v) => setF({ ...f, sourceVersion: v })} type="number" />
      <Text label={t('cmdExpiry')} value={f.expiryDate} set={(v) => setF({ ...f, expiryDate: v })} type="date" required={false} />
      <Text label={t('cmdDailyUse')} value={f.avgDailyUse} set={(v) => setF({ ...f, avgDailyUse: v })} type="number" required={false} />
      {act.status}
    </Form>
  );
}

function ConversionForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession(); const key = useRequestKey(); const act = useAction();
  const empty = { productCode: '', fromUnit: '', baseUnit: '', factor: '' };
  const [f, setF] = useState(empty);
  return (
    <Form busy={act.busy} submitLabel={t('cmdConversionDo')} onSubmit={async () => {
      if (await act.run(() => api<Conversion>('POST', `${C}/conversions`, { conversionId: key.forContent(f), ...f, factor: Number(f.factor) }))) { key.done(); setF(empty); onDone(); }
    }}>
      <Text label={t('cmdProduct')} value={f.productCode} set={(v) => setF({ ...f, productCode: v })} pattern={CODE} />
      <Text label={t('cmdFromUnit')} value={f.fromUnit} set={(v) => setF({ ...f, fromUnit: v })} pattern={UNIT} />
      <Text label={t('cmdBaseUnit')} value={f.baseUnit} set={(v) => setF({ ...f, baseUnit: v })} pattern={UNIT} />
      <Text label={t('cmdFactor')} value={f.factor} set={(v) => setF({ ...f, factor: v })} type="number" />
      {act.status}
    </Form>
  );
}

const FILTERS = { status: oneOf(STATUSES), periodStart: isoDate, periodEnd: isoDate };
/** The place with the fewest days left of each product, shortest first: where the next stockout will be. */
function DaysOfStock() {
  const { t, lang } = useSession();
  const all = useLoad(() => api<PageData>('GET', `${C}/positions`));
  const least = new Map<string, number>();
  for (const s of all.data?.items ?? []) if (s.daysOfStock !== null && s.daysOfStock !== undefined) least.set(s.productCode, Math.min(least.get(s.productCode) ?? Infinity, s.daysOfStock));
  if (!all.data) return null;
  const rows = [...least].sort((a, b) => a[1] - b[1]).map(([code, days]) => ({ label: productText(code, lang), value: days, text: t('opsDays', { n: days }), tone: days < 30 ? 'act' as const : days < 60 ? 'wait' as const : undefined }));
  return <ChartCard chart={{ title: t('opsDaysOfStock'), note: all.data.nextCursor === null ? t('opsDaysNote') : t('opsDaysPartNote', { n: (all.data.items ?? []).length }), rows, empty: t('cmdUnknown') }} />;
}

export function CommoditiesWorkspace() {
  const place = usePlaceNames('logistics.commodities.read');
  const { t, lang, can } = useSession();
  // Applied status and period are kept in the address bar (validated); the free-text search stays in page state only.
  const [url, setUrl] = useUrlFilters(FILTERS);
  const [filter, setFilter] = useState({ status: url.status, search: '', periodStart: url.periodStart, periodEnd: url.periodEnd });
  const [appliedSearch, setAppliedSearch] = useState('');
  const applied = { status: url.status, search: appliedSearch, periodStart: url.periodStart, periodEnd: url.periodEnd };
  const setApplied = (f: typeof filter) => { setAppliedSearch(f.search); setUrl({ status: f.status, periodStart: f.periodStart, periodEnd: f.periodEnd }); };
  const [cursor, setCursor] = useState<number | null>(null);
  const qs = new URLSearchParams(Object.entries({ ...applied, cursor: cursor === null ? '' : String(cursor) }).filter(([, v]) => v !== '')).toString();
  const positions = useLoad(() => api<PageData>('GET', `${C}/positions${qs ? `?${qs}` : ''}`), [qs]);
  const conversions = usePagedList<Conversion>(`${C}/conversions`, 10);
  const redistributions = usePagedList<Redistribution>(`${C}/redistributions`, 10);
  const decide = useAction();
  const [approval, setApproval] = useState('');
  const judge = async (id: string, decision: 'APPROVE' | 'REJECT') => { if (await decide.run(() => api<Conversion>('POST', `${C}/conversions/${id}/decision`, { decision, approvalRef: approval }))) conversions.reload(); };
  return (
    <Page areaKey="logisticsCommodities" kind="workspace" title={t('nav.logisticsCommodities')} description={t('desc.logisticsCommodities')}>
      <ReportBoard<Rep> areaKey="logisticsCommodities" charts={(r) => [{ title: t('opsStockState'), note: t('opsStockNote', { n: r.counted }), rows: [
        { label: t('cmds.STOCKOUT'), value: r.stockouts, tone: 'act' }, { label: t('cmds.EXPIRED'), value: r.expired, tone: 'act' }, { label: t('cmds.UNDERSTOCK'), value: r.understock, tone: 'wait' },
        { label: t('cmds.EXPIRY_RISK'), value: r.expiryRisk, tone: 'wait' }, { label: t('cmds.OVERSTOCK'), value: r.overstock }, { label: t('cmds.STALE'), value: r.stale }] }]}>
        {() => <DaysOfStock />}
      </ReportBoard>
      <Section title={t('cmdPositions')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setCursor(null); setApplied(filter); }}>
          <Field label={t('cmdStatus')}>{(id) => (
            <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}>
              <option value="">{t('cmdAll')}</option>
              {STATUSES.map((s) => <option key={s} value={s}>{t(`cmds.${s}` as Key)}</option>)}
            </select>)}</Field>
          <Text label={t('cmdSearch')} value={filter.search} set={(v) => setFilter({ ...filter, search: v })} pattern={REF} required={false} />
          <Text label={t('cmdPeriodStart')} value={filter.periodStart} set={(v) => setFilter({ ...filter, periodStart: v })} type="date" required={false} />
          <Text label={t('cmdPeriodEnd')} value={filter.periodEnd} set={(v) => setFilter({ ...filter, periodEnd: v })} type="date" required={false} />
          <button className="btn" type="submit">{t('cmdApply')}</button>
        </FilterBar>
        <Async load={positions}>{(pg) => (<>
          <p className="muted">{t('cmdWatermark')}: {pg.sourceWatermark ? when(pg.sourceWatermark, lang) : t('cmdNoData')}</p>
          {(pg.items ?? []).length === 0 ? <p className="muted">{t('cmdNoPositions')}</p> : (
            <Table caption={t('cmdPositions')} head={[t('cmdProduct'), t('cmdLot'), t('cmdLocation'), t('cmdBaseQuantity'), t('cmdDaysOfStock'), t('cmdExpiry'), t('cmdStatus'), t('actions')]}
              rows={(pg.items ?? []).map((s) => [<span key="p" title={s.productCode}>{productText(s.productCode, lang)}</span>, s.lotRef, place(s.locationRef), num(s.baseQuantity, s.baseUnit), s.daysOfStock === null ? t('cmdUnknown') : String(s.daysOfStock), dayText(s.expiryDate, lang), <State key="s" s={s.status} />,
                <Link key={s.snapshotId} className="btn small" to={paths.record('logisticsCommodities', s.snapshotId)}>{t('openRecord')}</Link>])} />)}
          {pg.nextCursor !== null && <button className="btn" onClick={() => setCursor(pg.nextCursor)}>{t('cmdMore')}</button>}
        </>)}</Async>
      </Section>
      <Section title={t('cmdRedistributions')}>
        <Async load={redistributions}>{(rows) => (rows.length === 0 ? <p className="muted">{t('cmdNoRedistributions')}</p> : (
          <Table paged caption={t('cmdRedistributions')} head={[t('cmdProduct'), t('cmdLot'), t('cmdFrom'), t('cmdTo'), t('cmdBaseQuantity'), t('cmdStatus'), t('actions')]}
            rows={rows.map((r) => [productText(r.productCode, lang), r.lotRef, place(r.fromLocationRef), place(r.toLocationRef), num(r.baseQuantity, r.baseUnit), <State key="s" s={r.state} />,
              r.state === 'ACCEPTED' && can('logistics.commodities.redistribute')
                ? <ReceiptForm key={r.requestId} requestId={r.requestId} onDone={redistributions.reload} />
                : <Link key={r.requestId} className="btn small" to={paths.record('logisticsCommodities', r.snapshotId)}>{t('openRecord')}</Link>])} />))}</Async><Pager list={redistributions} count={redistributions.data?.length ?? 0} />
      </Section>
      <Section title={t('cmdConversions')}>
        <p className="muted">{t('cmdConversionNote')}</p>
        <Async load={conversions}>{(rows) => (<>
          <Table paged caption={t('cmdConversions')} head={[t('cmdProduct'), t('cmdFromUnit'), t('cmdBaseUnit'), t('cmdFactor'), t('cmdStatus'), t('actions')]}
            rows={rows.map((c) => [productText(c.productCode, lang), c.fromUnit, c.baseUnit, String(c.factor), <State key="s" s={c.state} />,
              c.state === 'PROPOSED' && can('logistics.commodities.decide') ? (<span key="a" className="row-actions">
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => judge(c.conversionId, 'APPROVE')}>{t('cmdApprove')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => judge(c.conversionId, 'REJECT')}>{t('cmdReject')}</button>
              </span>) : c.approvalRef ?? ''])} />
          {can('logistics.commodities.decide') && rows.some((c) => c.state === 'PROPOSED') && <Text label={t('cmdApprovalRef')} value={approval} set={setApproval} pattern={NOTE} required={false} />}
          {decide.status}
        </>)}</Async><Pager list={conversions} count={conversions.data?.length ?? 0} />
      </Section>
      {can('logistics.commodities.ingest') && <Entry title={t('cmdReceive')}><SnapshotForm onDone={positions.reload} /></Entry>}
      {can('logistics.commodities.ingest') && <Entry title={t('opsNewConversion')}><ConversionForm onDone={conversions.reload} /></Entry>}
      {can('logistics.commodities.source.pull') && <Section title={t('cmdSourcePulls')}><SourcePulls onDone={positions.reload} /></Section>}
      <PageNote>{t('cmdNote')}</PageNote>
    </Page>
  );
}

// The receiving facility confirms a delivery from the redistribution list itself: it need not (and, when facility-scoped, cannot) open the source snapshot.
function ReceiptForm({ requestId, onDone }: { requestId: string; onDone: () => void }) {
  const { t } = useSession();
  const step = useAction();
  const [ref, setRef] = useState('');
  const [qty, setQty] = useState('');
  return (
    <Form busy={step.busy} submitLabel={t('cmdReceiptDo')} onSubmit={async () => { if (await step.run(() => api<Redistribution>('POST', `${C}/redistributions/${encodeURIComponent(requestId)}/receipt`, { receiptRef: ref, receivedBaseQuantity: Number(qty) }))) onDone(); }}>
      <Text label={t('cmdReceiptRef')} value={ref} set={setRef} pattern={NOTE} />
      <Text label={t('cmdReceivedQuantity')} value={qty} set={setQty} type="number" />
      {step.status}
    </Form>
  );
}

interface Pull { runId: string; sourceRef: string; contractVersion: string; outcome: string; received: number; unchanged: number; stale: number; refused: number; actor: string; at: string }

// Pull authoritative stock from a source system through its secured contract connector. An unreachable source is shown as such, never as zero stock.
function SourcePulls({ onDone }: { onDone: () => void }) {
  const { t, lang } = useSession();
  const list = usePagedList<Pull>(`${C}/source-pulls`, 10);
  const step = useAction();
  const [sourceRef, setSourceRef] = useState('');
  const [runId, setRunId] = useState(uuid);
  const pull = async () => { if (await step.run(() => api<Pull>('POST', `${C}/source-pulls`, { runId, sourceRef }))) { setRunId(uuid()); list.reload(); onDone(); } };
  return (<>
    <Notice kind="info" role="note">{t('cmdSourceNote')}</Notice>
    <Form busy={step.busy} submitLabel={t('cmdSourcePullDo')} onSubmit={pull}>
      <Text label={t('cmdSourceRef')} value={sourceRef} set={(x) => { setSourceRef(x); setRunId(uuid()); }} pattern={NOTE} />
    </Form>
    {step.status}
    <Async load={list}>{(rows) => (rows.length === 0 ? <p className="muted">{t('cmdNoSourcePulls')}</p> : (
      <Table paged caption={t('cmdSourcePulls')} head={[t('cmdSourceRef'), t('cmdStatus'), t('cmdSourceReceived'), t('cmdSourceUnchanged'), t('cmdSourceStale'), t('cmdSourceRefused'), t('cmdSourceAt')]}
        rows={rows.map((r) => [r.sourceRef, t(`cmdo.${r.outcome}` as Key), String(r.received), String(r.unchanged), String(r.stale), String(r.refused), when(r.at, lang)])} />))}</Async><Pager list={list} count={list.data?.length ?? 0} />
  </>);
}

export function CommoditiesRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const sid = encodeURIComponent(id ?? '');
  const place = usePlaceNames('logistics.commodities.read');
  const d = useLoad(() => api<Detail>('GET', `${C}/snapshots/${sid}`), [id]);
  const step = useAction(); const key = useRequestKey();
  const [req, setReq] = useState({ toLocationRef: '', baseQuantity: '', reasonCode: '' });
  const [resp, setResp] = useState<Record<string, string>>({});
  const [rcpt, setRcpt] = useState<Record<string, { ref: string; qty: string }>>({});
  const send = async (path: string, body: unknown, after?: () => void) => { if (await step.run(() => api<Redistribution>('POST', `${C}/${path}`, body))) { after?.(); d.reload(); } };
  const v = d.data;
  return (
    <Page areaKey="logisticsCommodities" kind="record" title={t('recordTitle', { area: t('nav.logisticsCommodities') })} recordLabel={v ? `${v.snapshot?.productCode} · ${v.snapshot?.lotRef}` : undefined}>
      <Async load={d}>{() => null}</Async>
      {v && (<>
        <Section title={`${productText(v.snapshot?.productCode, lang)} · ${v.snapshot?.lotRef} · ${place(v.snapshot?.locationRef)}`}>
          <dl className="facts across">
            <div><dt>{t('cmdStatus')}</dt><dd><State s={v.snapshot?.status} /></dd></div>
            <div><dt>{t('cmdQuantity')}</dt><dd>{num(v.snapshot?.quantity, v.snapshot?.unit)}</dd></div>
            <div><dt>{t('cmdBaseQuantity')}</dt><dd>{num(v.snapshot?.baseQuantity, v.snapshot?.baseUnit)} · <State s={v.snapshot?.normalization} /></dd></div>
            <div><dt>{t('cmdDaysOfStock')}</dt><dd>{v.snapshot?.daysOfStock === null ? t('cmdUnknown') : String(v.snapshot?.daysOfStock)} · <State s={v.snapshot?.health} /></dd></div>
            <div><dt>{t('cmdExpiry')}</dt><dd>{dayText(v.snapshot?.expiryDate, lang)}</dd></div>
            <div><dt>{t('cmdObservedAt')}</dt><dd>{when(v.snapshot?.observedAt, lang)}</dd></div>
            <div><dt>{t('cmdSourceVersion')}</dt><dd>{v.snapshot?.sourceVersion}{v.snapshot?.current ? '' : ` (${t('cmdSuperseded')})`}</dd></div>
            <div><dt>{t('cmdReceivedBy')}</dt><dd>{personText(v.snapshot?.receivedBy)} · {when(v.snapshot?.receivedAt, lang)}</dd></div>
          </dl>
          {step.status}
        </Section>
        <Section title={t('cmdRedistributions')}>
          <p className="muted">{t('cmdRedistributionNote')}</p>
          <Table caption={t('cmdRedistributions')} head={[t('cmdTo'), t('cmdBaseQuantity'), t('cmdReason'), t('cmdRequestedBy'), t('cmdStatus'), t('cmdReference')]}
            rows={(v.redistributions ?? []).map((r) => [place(r.toLocationRef), num(r.baseQuantity, r.baseUnit), readable(r.reasonCode), personText(r.requestedBy), <State key="s" s={r.state} />,
              [r.responseRef, r.receiptRef && `${r.receiptRef} (${num(r.receivedBaseQuantity)})`].filter(Boolean).join(' · ')])} />
          {(v.redistributions ?? []).map((r) => (<div key={r.requestId}>
            {can('logistics.commodities.respond') && r.state === 'REQUESTED' && (<>
              <Text label={t('cmdResponseRef')} value={resp[r.requestId] ?? ''} set={(x) => setResp({ ...resp, [r.requestId]: x })} pattern={NOTE} required={false} />
              <div className="row-actions">
                <button className="btn small" disabled={!resp[r.requestId] || step.busy} onClick={() => send(`redistributions/${r.requestId}/response`, { decision: 'ACCEPT', ref: resp[r.requestId] })}>{t('cmdAccept')}</button>
                <button className="btn small" disabled={!resp[r.requestId] || step.busy} onClick={() => send(`redistributions/${r.requestId}/response`, { decision: 'DECLINE', ref: resp[r.requestId] })}>{t('cmdDecline')}</button>
              </div>
            </>)}
            {can('logistics.commodities.redistribute') && r.state === 'ACCEPTED' && (
              <Form busy={step.busy} submitLabel={t('cmdReceiptDo')} onSubmit={() => send(`redistributions/${r.requestId}/receipt`, { receiptRef: rcpt[r.requestId]?.ref, receivedBaseQuantity: Number(rcpt[r.requestId]?.qty) })}>
                <Text label={t('cmdReceiptRef')} value={rcpt[r.requestId]?.ref ?? ''} set={(x) => setRcpt({ ...rcpt, [r.requestId]: { ref: x, qty: rcpt[r.requestId]?.qty ?? '' } })} pattern={NOTE} />
                <Text label={t('cmdReceivedQuantity')} value={rcpt[r.requestId]?.qty ?? ''} set={(x) => setRcpt({ ...rcpt, [r.requestId]: { ref: rcpt[r.requestId]?.ref ?? '', qty: x } })} type="number" />
              </Form>)}
          </div>))}
          {can('logistics.commodities.redistribute') && v.snapshot?.current && v.snapshot?.normalization === 'NORMALIZED' && (
            <Form busy={step.busy} submitLabel={t('cmdRequestDo')} onSubmit={() => send(`snapshots/${sid}/redistributions`, { requestId: key.forContent(req), toLocationRef: req.toLocationRef, baseQuantity: Number(req.baseQuantity), reasonCode: req.reasonCode },
              () => { key.done(); setReq({ toLocationRef: '', baseQuantity: '', reasonCode: '' }); })}>
              <Text label={t('cmdTo')} value={req.toLocationRef} set={(x) => setReq({ ...req, toLocationRef: x })} pattern={REF} />
              <Text label={t('cmdBaseQuantity')} value={req.baseQuantity} set={(x) => setReq({ ...req, baseQuantity: x })} type="number" />
              <Text label={t('cmdReason')} value={req.reasonCode} set={(x) => setReq({ ...req, reasonCode: x })} pattern={CODE} />
            </Form>)}
        </Section>
        <Section title={t('cmdHistory')}>
          <Table caption={t('cmdHistory')} head={[t('cmdSourceVersion'), t('cmdQuantity'), t('cmdObservedAt'), t('cmdStatus')]}
            rows={(v.history ?? []).map((h) => [String(h.sourceVersion), num(h.quantity, h.unit), when(h.observedAt, lang), <State key="s" s={h.status} />])} />
        </Section>
        <Section title={t('cmdFefo')}>
          <Table caption={t('cmdFefo')} head={[t('cmdLot'), t('cmdExpiry'), t('cmdBaseQuantity'), t('cmdStatus')]}
            rows={(v.lotsAtLocation ?? []).map((l) => [l.lotRef, dayText(l.expiryDate, lang), num(l.baseQuantity, l.baseUnit), <State key="s" s={l.status} />])} />
        </Section>
      </>)}
    </Page>
  );
}

export function CommoditiesReports() {
  const { t, lang } = useSession();
  const [period, setPeriod] = useState({ periodStart: '', periodEnd: '' });
  const [applied, setApplied] = useState(period);
  const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v !== '')).toString();
  const r = useLoad(() => api<Rep>('GET', `${C}/report${qs ? `?${qs}` : ''}`), [qs]);
  return (
    <Page areaKey="logisticsCommodities" kind="reports" title={t('reportsTitle', { area: t('nav.logisticsCommodities') })}>
      <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(period); }}>
        <Text label={t('cmdPeriodStart')} value={period.periodStart} set={(v) => setPeriod({ ...period, periodStart: v })} type="date" required={false} />
        <Text label={t('cmdPeriodEnd')} value={period.periodEnd} set={(v) => setPeriod({ ...period, periodEnd: v })} type="date" required={false} />
        <button className="btn" type="submit">{t('cmdApply')}</button>
      </FilterBar>
      <ExportCsv path={`${C}/report/export${qs ? `?${qs}` : ''}`} filename="commodity-report.csv" />
      <Async load={r}>{(x) => (
        <Section title={t('cmdSummary')}>
          <p className="muted">{t('cmdDefinition')}: {x.definitionVersion} · {t('cmdWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : t('cmdNoData')}</p>
          <Table caption={t('cmdSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('cmdRepPositions'), `${x.counted} / ${x.positions}`], [t('cmdRepUnitNotApproved'), String(x.unitNotApproved)], [t('cmdRepStale'), String(x.stale)],
            [t('cmdRepStockouts'), String(x.stockouts)], [t('cmdRepExpired'), String(x.expired)], [t('cmdRepExpiryRisk'), String(x.expiryRisk)],
            [t('cmdRepUnderstock'), String(x.understock)], [t('cmdRepOverstock'), String(x.overstock)], [t('cmdRepDaysUnknown'), String(x.daysOfStockUnknown)],
            [t('cmdRepMedianDays'), x.medianDaysOfStock === null ? t('cmdUnknown') : String(x.medianDaysOfStock)],
            [t('cmdRepNotReporting'), `${x.activeFacilitiesNotReporting} / ${x.activeFacilities}`],
            [t('cmdRepOpen'), String(x.redistributionsOpen)], [t('cmdRepReconciled'), String(x.redistributionsReconciled)], [t('cmdRepDiscrepancy'), String(x.redistributionsDiscrepancy)]]} />
          <Notice kind="info" role="note">{t('cmdExportNote')}</Notice>
        </Section>)}</Async>
    </Page>
  );
}
