import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager, FilterBar } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote } from '../components/OpsBoard';
import { personText, readable, dayText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { today as localToday } from '../format';

interface EventView { kind: string; ref: string | null; actor: string; at: string }
interface Ent { entitlementId: string; orgRef: string; planRef: string; planKind: string; sponsorRef: string | null; contractRef: string | null; seats: number; features: string[];
  validFrom: string; validTo: string; status: string; paymentLapsed: boolean; approvedBy: string | null; decisionRef: string | null; selectedBy: string; createdAt: string; timeline: EventView[] }
interface Access { feature: string; allowed: boolean; reasonCode: string; fallback: string | null }
interface Rep { entitlements: number; selected: number; approved: number; active: number; expired: number; activeTenants: number; sponsoredSeats: number; contractedSeats: number;
  paymentLapsed: number; expiringSoon: number; expiringDays: number; periodStart: string; periodEnd: string; definitionVersion: string; sourceWatermark: string | null }

const A = '/administration/subscriptions';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const FEATURES = ['analytics_workspace', 'advanced_dashboards', 'api_access', 'bulk_export', 'research_workspace', 'custom_forms', 'sms_notifications'];
const CHECKS = ['analytics_workspace', 'api_access', 'statutory_reporting', 'urgent_alerts'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'EXPIRED' ? 'danger' : 'info') as 'success' | 'danger' | 'info';
function EStatus({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`subs.${s}` as Key)} tone={tone(s)} />; }

function FeaturePicker({ value, onChange }: { value: string[]; onChange: (v: string[]) => void }) {
  const { t } = useSession();
  return (
    <fieldset><legend>{t('subFeatures')}</legend>
      {FEATURES.map((f) => (
        <label key={f}><input type="checkbox" checked={value.includes(f)} onChange={(e) => onChange(e.target.checked ? [...value, f] : value.filter((x) => x !== f))} /> {t(`subf.${f}` as Key)}</label>
      ))}
    </fieldset>
  );
}

export function SubscriptionsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', search: '' });
  const [applied, setApplied] = useState(filter);
  const list = usePagedList<Ent>(`${A}/entitlements?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`, 15);
  const sel = useAction();
  const today = localToday();
  const [f, setF] = useState({ orgRef: '', planRef: '', planKind: 'SPONSORED', sponsorRef: '', contractRef: '', seats: '1', features: [] as string[], validFrom: today, validTo: '' });
  const doSelect = async () => {
    const body = { ...f, seats: Number(f.seats), sponsorRef: f.sponsorRef || null, contractRef: f.contractRef || null };
    const entitlementId = key.forContent(body);
    const v = await sel.run(() => api<Ent>('POST', `${A}/entitlements`, { entitlementId, ...body }));
    if (v) { key.done(); nav(paths.record('subscriptions', v.entitlementId)); }
  };
  const exportCsv = async () => {
    const q = `${A}/entitlements/export?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`;
    const r = await authFetch(`/api/v1${q}`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!r.ok) { await sel.run(() => api('GET', q)); return; }
    const url = URL.createObjectURL(await r.blob()); const a = document.createElement('a'); a.href = url; a.download = 'subscriptions.csv'; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <Page areaKey="subscriptions" kind="workspace" title={t('nav.subscriptions')} description={t('desc.subscriptions')}>
      <ReportBoard<Rep> areaKey="subscriptions" charts={(r) => [
        { title: t('opsSubsByState'), rows: [{ label: t('subs.SELECTED'), value: r.selected, tone: 'wait' }, { label: t('subs.APPROVED'), value: r.approved }, { label: t('subs.ACTIVE'), value: r.active, tone: 'ok' }, { label: t('subs.EXPIRED'), value: r.expired, tone: 'act' }] },
        { title: t('opsSeats'), rows: [{ label: t('subrSponsoredSeats'), value: r.sponsoredSeats }, { label: t('subrContractedSeats'), value: r.contractedSeats }] }]} />
      <Section title={t('subList')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(filter); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('subAny')}</option>{['SELECTED', 'APPROVED', 'ACTIVE', 'EXPIRED'].map((s) => <option key={s} value={s}>{t(`subs.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('subSearch')}>{(id) => <input id={id} value={filter.search} maxLength={100} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('subFilterDo')}</button></div>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('subNone')}</p> : (
          <Table paged caption={t('subList')} head={[t('subOrg'), t('subPlan'), t('subKind'), t('subSeats'), t('status'), t('subValidity'), t('actions')]}
            rows={rows.map((x) => [readable(x.orgRef), readable(x.planRef), t(`subk.${x.planKind}` as Key), String(x.seats), <EStatus key="s" s={x.status} />, `${dayText(x.validFrom, lang)} – ${dayText(x.validTo, lang)}`,
              <Link key={x.entitlementId} className="btn small" to={paths.record('subscriptions', x.entitlementId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
        <button className="btn small" onClick={exportCsv}>{t('subExport')}</button>
      </Section>
      {can('administration.subscriptions.select') && (
        <Entry title={t('subSelect')}>
          <Form busy={sel.busy} submitLabel={t('subSelectDo')} onSubmit={doSelect}>
            <Field label={t('subOrg')}>{(id) => <input id={id} value={f.orgRef} onChange={(e) => setF({ ...f, orgRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('subPlan')}>{(id) => <input id={id} value={f.planRef} onChange={(e) => setF({ ...f, planRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('subKind')}>{(id) => <select id={id} value={f.planKind} onChange={(e) => setF({ ...f, planKind: e.target.value })}>{['SPONSORED', 'CONTRACTED'].map((k) => <option key={k} value={k}>{t(`subk.${k}` as Key)}</option>)}</select>}</Field>
            <Field label={t('subSponsor')}>{(id) => <input id={id} value={f.sponsorRef} onChange={(e) => setF({ ...f, sponsorRef: e.target.value })} required={f.planKind === 'SPONSORED'} pattern={REF} />}</Field>
            <Field label={t('subContract')}>{(id) => <input id={id} value={f.contractRef} onChange={(e) => setF({ ...f, contractRef: e.target.value })} required={f.planKind === 'CONTRACTED'} pattern={REF} />}</Field>
            <Field label={t('subSeats')}>{(id) => <input id={id} type="number" min={1} max={1000000} value={f.seats} onChange={(e) => setF({ ...f, seats: e.target.value })} required />}</Field>
            <FeaturePicker value={f.features} onChange={(features) => setF({ ...f, features })} />
            <Field label={t('subFrom')}>{(id) => <input id={id} type="date" value={f.validFrom} onChange={(e) => setF({ ...f, validFrom: e.target.value })} required />}</Field>
            <Field label={t('subTo')}>{(id) => <input id={id} type="date" value={f.validTo} onChange={(e) => setF({ ...f, validTo: e.target.value })} required />}</Field>
          </Form>{sel.status}
        </Entry>)}
      <PageNote>{t('subNote')}</PageNote>
    </Page>
  );
}

export function SubscriptionsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const enc = encodeURIComponent(id ?? '');
  const w = useLoad(() => api<Ent>('GET', `${A}/entitlements/${enc}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Ent | null>(null);
  const [acc, setAcc] = useState<Access[]>([]);
  const [decision, setDecision] = useState('');
  const [renew, setRenew] = useState({ validTo: '', contractRef: '' });
  const [chg, setChg] = useState<{ seats: string; features: string[] } | null>(null);
  const [reason, setReason] = useState('');
  const v = cur ?? w.data;
  const post = async (path: string, body: object) => { const r = await step.run(() => api<Ent>('POST', `${A}/entitlements/${enc}/${path}`, body)); if (r) { setCur(r); setAcc([]); setChg(null); } };
  const check = async () => { if (!v) return; setAcc(await Promise.all(CHECKS.map((c) => api<Access>('GET', `${A}/access?orgRef=${encodeURIComponent(v.orgRef)}&feature=${c}`)))); };
  const admin = can('administration.subscriptions.select'), approver = can('administration.subscriptions.approve');
  const c = chg ?? (v ? { seats: String(v.seats), features: v.features } : { seats: '1', features: [] });
  return (
    <Page areaKey="subscriptions" kind="record" title={t('recordTitle', { area: t('nav.subscriptions') })} recordLabel={v ? v.orgRef : undefined}>
      <Async load={w}>{() => null}</Async>
      {v && (<>
        <Section title={`${readable(v.orgRef)} · ${readable(v.planRef)}`}>
          {v.paymentLapsed && <Notice kind="warning" role="status">{t('subLapsedNote')}</Notice>}
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><EStatus s={v.status} /></dd></div>
            <div><dt>{t('subKind')}</dt><dd>{t(`subk.${v.planKind}` as Key)}</dd></div>
            <div><dt>{t('subSponsor')}</dt><dd>{readable(v.sponsorRef)}</dd></div>
            <div><dt>{t('subContract')}</dt><dd>{v.contractRef ?? '—'}</dd></div>
            <div><dt>{t('subSeats')}</dt><dd>{v.seats}</dd></div>
            <div><dt>{t('subFeatures')}</dt><dd>{(v.features ?? []).map((x) => t(`subf.${x}` as Key)).join(', ')}</dd></div>
            <div><dt>{t('subValidity')}</dt><dd>{`${dayText(v.validFrom, lang)} – ${dayText(v.validTo, lang)}`}</dd></div>
            <div><dt>{t('subDecision')}</dt><dd>{v.decisionRef ?? '—'}</dd></div>
          </dl>
          <button className="btn small" onClick={check}>{t('subCheckAccess')}</button>
          {acc.length > 0 && (
            <Table caption={t('subAccess')} head={[t('subFeature'), t('status')]}
              rows={acc.map((a) => [t(`subf.${a.feature}` as Key), <StatusBadge key="a" text={a.allowed ? t('subAllowed') : `${reasonText(a.reasonCode, lang)} · ${t('subFallback')}`} tone={a.allowed ? 'success' : 'danger'} />])} />)}
        </Section>
        {v.status === 'SELECTED' && approver && (
          <Section title={t('subApprove')}>
            <p className="muted">{t('subApproveHelp')}</p>
            <Form busy={step.busy} submitLabel={t('subApproveDo')} onSubmit={() => post('approve', { decisionRef: decision })}>
              <Field label={t('subDecision')}>{(fid) => <input id={fid} value={decision} onChange={(e) => setDecision(e.target.value)} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {v.status === 'APPROVED' && admin && (
          <Section title={t('subActivate')}><button className="btn" disabled={step.busy} onClick={() => post('activate', {})}>{t('subActivateDo')}</button></Section>)}
        {v.status === 'ACTIVE' && admin && (
          <Section title={t('subRenew')}>
            <Form busy={step.busy} submitLabel={t('subRenewDo')} onSubmit={() => post('renew', { validTo: renew.validTo, contractRef: renew.contractRef || null })}>
              <Field label={t('subTo')}>{(fid) => <input id={fid} type="date" value={renew.validTo} onChange={(e) => setRenew({ ...renew, validTo: e.target.value })} required />}</Field>
              <Field label={t('subContract')}>{(fid) => <input id={fid} value={renew.contractRef} onChange={(e) => setRenew({ ...renew, contractRef: e.target.value })} pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {v.status === 'ACTIVE' && approver && (
          <Section title={t('subChange')}>
            <Form busy={step.busy} submitLabel={t('subChangeDo')} onSubmit={() => post('change', { seats: Number(c.seats), features: c.features, decisionRef: decision })}>
              <Field label={t('subSeats')}>{(fid) => <input id={fid} type="number" min={1} max={1000000} value={c.seats} onChange={(e) => setChg({ ...c, seats: e.target.value })} required />}</Field>
              <FeaturePicker value={c.features} onChange={(features) => setChg({ ...c, features })} />
              <Field label={t('subDecision')}>{(fid) => <input id={fid} value={decision} onChange={(e) => setDecision(e.target.value)} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {v.status !== 'EXPIRED' && admin && (
          <Section title={t('subEnd')}>
            <p className="muted">{t('subEndHelp')}</p>
            <Field label={t('subReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field>
            <div className="row-actions">
              {v.status === 'ACTIVE' && !v.paymentLapsed && <button className="btn small" disabled={!reason || step.busy} onClick={() => post('payment-lapse', { reasonCode: reason })}>{t('subLapse')}</button>}
              {v.status === 'ACTIVE' && v.paymentLapsed && <button className="btn small" disabled={step.busy} onClick={() => post('payment-restore', {})}>{t('subRestore')}</button>}
              <button className="btn small" disabled={!reason || step.busy} onClick={() => post('expire', { reasonCode: reason })}>{t('subExpire')}</button>
            </div>
          </Section>)}
        {step.status}
        <Section title={t('subTimeline')}>
          <Table caption={t('subTimeline')} head={[t('what'), t('subRef'), t('subBy'), t('subWhen')]}
            rows={(v.timeline ?? []).map((e) => [t(`sube.${e.kind}` as Key), e.ref ?? '—', personText(e.actor), when(e.at, lang)])} />
        </Section>
      </>)}
    </Page>
  );
}

export function SubscriptionsReports() {
  const { t, lang } = useSession();
  const [period, setPeriod] = useState({ start: '', end: '' });
  const [applied, setApplied] = useState(period);
  const r = useLoad(() => api<Rep>('GET', `${A}/report?periodStart=${encodeURIComponent(applied.start)}&periodEnd=${encodeURIComponent(applied.end)}`), [applied.start, applied.end]);
  return (
    <Page areaKey="subscriptions" kind="reports" title={t('reportsTitle', { area: t('nav.subscriptions') })}>
      <Section title={t('subPeriod')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(period); }}>
          <Field label={t('subFrom')}>{(id) => <input id={id} type="date" value={period.start} onChange={(e) => setPeriod({ ...period, start: e.target.value })} />}</Field>
          <Field label={t('subTo')}>{(id) => <input id={id} type="date" value={period.end} onChange={(e) => setPeriod({ ...period, end: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn">{t('subFilterDo')}</button></div>
        </FilterBar>
      </Section>
      <Async load={r}>{(x) => (
        <Section title={t('subSummary')}>
          <p className="muted">{t('subWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : t('subNoData')} · {t('subDefinition')}: {x.definitionVersion} · {x.periodStart} – {x.periodEnd}</p>
          <Table caption={t('subSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('subrActiveTenants'), String(x.activeTenants)], [t('subrSponsoredSeats'), String(x.sponsoredSeats)], [t('subrContractedSeats'), String(x.contractedSeats)],
            [t('subrEntitlements'), String(x.entitlements)], [t('subs.SELECTED'), String(x.selected)], [t('subs.APPROVED'), String(x.approved)], [t('subs.ACTIVE'), String(x.active)], [t('subs.EXPIRED'), String(x.expired)],
            [t('subrLapsed'), String(x.paymentLapsed)], [t('subrExpiring', { n: x.expiringDays }), String(x.expiringSoon)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${A}/report/export?periodStart=${encodeURIComponent(applied.start)}&periodEnd=${encodeURIComponent(applied.end)}`} filename="subscriptions-report.csv" />}
    </Page>
  );
}
