import './pageWidgets.css';
import { useState } from 'react';
import { ArrowRight, Bug } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, KpiCard, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { Entry, Facts } from '../components/AreaBoard';
import { loc, monthText, recipientText } from '../format';
import { SOURCE_ICON } from './areaFigures';
import { DashboardExplore } from './dashboardExplore';

interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface Dash { figures: Figure[]; feeds: Feed[]; smallCellThreshold: number; generatedAt: string }
interface Snapshot { snapshotId: string; definitionVersion: string; recipientRef: string; smallCellThreshold: number; generatedBy: string; state: string; limitsAcknowledged: boolean; hasStaleOrSilentFeed: boolean; figures: Figure[]; feeds: Feed[]; exports: number; selection?: { from: string; to: string; programme: string | null; area: string | null; areaName: string | null } | null; indicatorVersion?: string | null }

const D = '/dashboard';
const SNAPSHOT_STATES = ['DRAFT', 'APPROVED', 'REJECTED'] as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const fTone = (f: string) => (f === 'FRESH' ? 'success' : f === 'STALE' ? 'warning' : 'danger') as 'success' | 'warning' | 'danger';
function Fresh({ f }: { f: string }) { const { t } = useSession(); return <StatusBadge text={t(`dashf.${f}` as Key)} tone={fTone(f)} />; }
function FigureCell({ f }: { f: Figure }) {
  const { t, lang } = useSession();
  if (f.status === 'OK') return <>{(f.value ?? 0).toLocaleString(loc(lang))}</>;
  return <span className="muted">{t(`dashs.${f.status}` as Key)}</span>; // never a zero for something missing or withheld
}
function Feeds({ feeds }: { feeds: Feed[] }) {
  const { t, lang } = useSession();
  return (
    <Table caption={t('dashFeeds')} head={[t('dashSource'), t('dashLast'), t('dashFreshness')]}
      rows={feeds.map((f) => [t(`dashsrc.${f.source}` as Key), f.lastReceived ? when(f.lastReceived, lang) : t('dashNever'), <Fresh key="f" f={f.freshness} />])} />
  );
}
function Figures({ figures }: { figures: Figure[] }) {
  const { t } = useSession();
  return (
    <Table caption={t('dashFigures')} head={[t('dashFigure'), t('dashValue'), t('dashSource'), t('dashFreshness')]}
      rows={figures.map((f) => [t(`gri.${f.key}` as Key), <FigureCell key="v" f={f} />, t(`dashsrc.${f.source}` as Key), <Fresh key="f" f={f.freshness} />])} />
  );
}

/** The national figures as tiles. A figure that is missing or withheld is a word, never a zero. */
function FigureTiles({ figures }: { figures: Figure[] }) {
  const { t, lang } = useSession();
  return (
    <ul className="dash-headline" aria-label={t('dashFigures')}>
      {figures.map((f) => {
        const ok = f.status === 'OK' && f.value !== null;
        const act = f.key === 'SURVEILLANCE_NOTIFICATIONS_OVERDUE';
        const Ic = SOURCE_ICON[f.source] ?? Bug;
        return <li key={f.key}><KpiCard label={t(`gri.${f.key}` as Key)} value={ok ? f.value!.toLocaleString(loc(lang)) : ''} unavailable={ok ? undefined : t(`dashs.${f.status}` as Key)} tone={!ok ? 'neutral' : act ? (f.value! > 0 ? 'danger' : 'success') : 'info'} icon={<Ic size={20} aria-hidden="true" focusable="false" />} hint={f.freshness === 'FRESH' ? t(`dashsrc.${f.source}` as Key) : `${t(`dashsrc.${f.source}` as Key)} · ${t(`dashf.${f.freshness}` as Key)}`} /></li>;
      })}
    </ul>
  );
}

/** What every aggregate on this page covers: scope, period, freshness and completeness (missing is never shown as zero). */
function MetaStrip({ d }: { d: Dash }) {
  const { t, lang } = useSession();
  const allFresh = (d.feeds ?? []).every((f) => f.freshness === 'FRESH');
  return (
    <dl className="meta-strip" aria-label={t('dashMetaScope')}>
      <div><dt>{t('dashMetaScope')}</dt><dd>{t('dashMetaScopeValue', { n: String(d.smallCellThreshold) })}</dd></div>
      <div><dt>{t('dashMetaPeriod')}</dt><dd>{t('dashMetaPeriodValue')} · {when(d.generatedAt, lang)}</dd></div>
      <div><dt>{t('dashMetaFresh')}</dt><dd>{allFresh ? t('dashMetaFreshAll') : t('dashMetaFreshSome')}</dd></div>
      <div><dt>{t('dashMetaComplete')}</dt><dd>{t('dashMetaCompleteValue')}</dd></div>
    </dl>
  );
}

export function DashboardWorkspace() {
  const { t, lang, can } = useSession();
  const d = useLoad(() => api<Dash>('GET', `${D}/figures`));
  return (
    <Page areaKey="dashboard" kind="workspace" title={t('nav.dashboard')} description={t('desc.dashboard')}>
      <Async load={d}>{(x) => (<>
        {(x.feeds ?? []).some((f) => f.freshness !== 'FRESH') && <Notice kind="warning" role="status">{t('dashStaleWarning')}</Notice>}
        <Section title={t('dashFigures')}><FigureTiles figures={x.figures ?? []} /><p className="muted">{t('dashAsOf', { when: when(x.generatedAt, lang) })}</p></Section>
        <DashboardExplore />
        <Section title={t('dashFeeds')}><Feeds feeds={x.feeds ?? []} />
        <MetaStrip d={x} />
        <Notice kind="info" role="note">{t('dashAggregateNote', { n: String(x.smallCellThreshold) })}</Notice>
        </Section>
        <Section title={t('dashQueues')}>
          {can('dashboard.snapshot.generate') || can('reports.facility-performance.read') || can('surveillance.notifications.read') ? <ul className="queue-list">
            {can('dashboard.snapshot.generate') && <li><Link to={paths.area('dashboard') + '/reports'}>{t('dashQueueSnapshots')}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link></li>}
            {can('reports.facility-performance.read') && <li><Link to={paths.area('reportsFacilityPerformance')}>{t('dashQueuePerformance')}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link></li>}
            {can('surveillance.notifications.read') && <li><Link to={paths.area('surveillanceNotifications')}>{t('dashQueueNotifications')}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link></li>}
          </ul> : <p className="muted">{t('nothingWaiting')}</p>}
        </Section>
      </>)}</Async>
    </Page>
  );
}

export function DashboardRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const s = useLoad(() => api<Snapshot>('GET', `${D}/snapshots/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Snapshot | null>(null);
  const [approval, setApproval] = useState('');
  const [ack, setAck] = useState(false);
  const v = cur ?? s.data;
  const base = `${D}/snapshots/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Snapshot>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  return (
    <Page areaKey="dashboard" kind="record" title={t('recordTitle', { area: t('nav.dashboard') })} recordLabel={v ? `${v.definitionVersion} · ${recipientText(v.recipientRef, lang)}` : undefined}>
      <Async load={s}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.definitionVersion} · ${recipientText(v.recipientRef, lang)}`}>
          <Facts items={[{ label: t('status'), value: <StatusBadge text={t(`dashst.${v.state}` as Key)} tone={v.state === 'APPROVED' ? 'success' : v.state === 'REJECTED' ? 'danger' : 'info'} /> }, { label: t('dashRecipient'), value: recipientText(v.recipientRef, lang) },
            { label: t('dashMetaPeriod'), value: v.selection ? `${monthText(v.selection.from, lang)} – ${monthText(v.selection.to, lang)}` : t('repAllDates') }, { label: t('dashx.programme'), value: v.selection?.programme ? t(`dashsrc.${v.selection.programme}` as Key) : t('filterAll') }, { label: t('dashx.place'), value: v.selection?.areaName ?? t('dashx.nation') },
            { label: t('dashThreshold'), value: v.smallCellThreshold }, { label: t('dashExports'), value: v.exports }, v.indicatorVersion && { label: t('dashIndicatorVersion'), value: v.indicatorVersion }]} />
          {v.hasStaleOrSilentFeed && <Notice kind="warning" role="status">{t('dashStaleWarning')}</Notice>}
          {v.state === 'DRAFT' && can('dashboard.snapshot.review') && (
            <div className="row-actions">
              <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              {v.hasStaleOrSilentFeed && <label><input type="checkbox" checked={ack} onChange={(e) => setAck(e.target.checked)} /> {t('dashAcknowledge')}</label>}
              <button className="btn small" disabled={!approval || step.busy} onClick={() => run('decision', { decision: 'APPROVE', approvalRef: approval, acknowledgeLimits: ack })}>{t('approve')}</button>
              <button className="btn small" disabled={!approval || step.busy} onClick={() => run('decision', { decision: 'REJECT', approvalRef: approval, acknowledgeLimits: false })}>{t('reject')}</button>
            </div>)}
          {v.state === 'APPROVED' && can('dashboard.snapshot.export') && <div className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => run('export', {})}>{t('dashExportDo')}</button></div>}
          {step.status}
        </Section>
        <Section title={t('dashFigures')}><Figures figures={v.figures ?? []} /></Section>
        <Section title={t('dashFeeds')}><Feeds feeds={v.feeds ?? []} /></Section>
        <p className="muted">{t('dashSnapshotNote')}</p>
      </>)}
    </Page>
  );
}

export function DashboardReports() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const filters = useListFilters(SNAPSHOT_STATES);
  const list = usePagedList<Snapshot>(`${D}/snapshots${filters.query}`, 25);
  const gen = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ definitionVersion: 'v1', recipientRef: '', from: '', to: '', programme: '', area: '' });
  const regions = useLoad(() => api<{ regions: { code: string; name: string }[] }>('GET', `${D}/explore`));
  const submit = async () => {
    const snapshotId = key.forContent(f);
    const v = await gen.run(() => api<Snapshot>('POST', `${D}/snapshots`, { snapshotId, ...Object.fromEntries(Object.entries(f).filter(([, x]) => x)) }));
    if (v) { key.done(); nav(paths.record('dashboard', v.snapshotId)); }
  };
  return (
    <Page areaKey="dashboard" kind="reports" title={t('reportsTitle', { area: t('nav.dashboard') })}>
      <Section title={t('dashSnapshots')}>
        <ListFilters filters={filters} statusText={(s) => t(`dashst.${s}` as Key)} searchLabel={t('lfSearchSnapshot')} dateHint={t('lfDatePrepared')} />
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'dashNone')}</p> : (
          <Table paged caption={t('dashSnapshots')} head={[t('dashDefinition'), t('dashMetaPeriod'), t('dashRecipient'), t('status'), t('dashExports'), t('actions')]}
            rows={rows.map((r) => [r.definitionVersion, r.selection ? [`${monthText(r.selection.from, lang)} – ${monthText(r.selection.to, lang)}`, r.selection.programme && t(`dashsrc.${r.selection.programme}` as Key), r.selection.areaName].filter(Boolean).join(' · ') : t('repAllDates'), recipientText(r.recipientRef, lang), <StatusBadge key="s" text={t(`dashst.${r.state}` as Key)} tone={r.state === 'APPROVED' ? 'success' : r.state === 'REJECTED' ? 'danger' : 'info'} />, String(r.exports), <Link key={r.snapshotId} className="btn small" to={paths.record('dashboard', r.snapshotId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('dashboard.snapshot.generate') && (
        <Entry title={t('dashGenerate')}>
          <p className="muted">{t('dashGenerateHelp')}</p>
          <Form busy={gen.busy} submitLabel={t('dashGenerateDo')} onSubmit={submit}>
            <Field label={t('dashDefinition')}>{(id) => <input id={id} value={f.definitionVersion} onChange={(e) => setF({ ...f, definitionVersion: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('dashRecipient')}>{(id) => <input id={id} value={f.recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('repMonthFrom')} hint={t('dashSelectionHint')}>{(id) => <input id={id} type="month" value={f.from} max={f.to || new Date().toLocaleDateString('en-CA').slice(0, 7)} onChange={(e) => setF({ ...f, from: e.target.value })} />}</Field>
            <Field label={t('repMonthTo')}>{(id) => <input id={id} type="month" value={f.to} min={f.from || undefined} max={new Date().toLocaleDateString('en-CA').slice(0, 7)} onChange={(e) => setF({ ...f, to: e.target.value })} />}</Field>
            <Field label={t('dashx.programme')}>{(id) => <select id={id} value={f.programme} onChange={(e) => setF({ ...f, programme: e.target.value })}><option value="">{t('filterAll')}</option>{['SURVEILLANCE', 'MALARIA', 'IMMUNISATION'].map((x) => <option key={x} value={x}>{t(`dashsrc.${x}` as Key)}</option>)}</select>}</Field>
            <Field label={t('dashx.region')}>{(id) => <select id={id} value={f.area} onChange={(e) => setF({ ...f, area: e.target.value })}><option value="">{t('dashx.nation')}</option>{(regions.data?.regions ?? []).map((x) => <option key={x.code} value={x.code}>{x.name}</option>)}</select>}</Field>
          </Form>{gen.status}
        </Entry>)}
    </Page>
  );
}
