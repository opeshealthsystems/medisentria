import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, isoDate, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { reasonText } from '../codes';
import { ReportExport } from '../components/ReportExport';

interface Ev { state: string; evidenceRef: string; detailRef: string | null; reasonCode: string | null; n1: number | null; n2: number | null; startedAt: string | null; completedAt: string | null; actor: string; at: string }
interface Backup {
  backupId: string; backupRef: string; serviceRef: string; storageRegion: string; encryptionKeyRef: string; watermark: string; expectedChecksum: string; inventoryCount: number;
  status: string; scheduledBy: string; validatedBy: string | null; restoredBy: string | null; restoreTarget: string | null; restoreTime: string | null; rpoMinutes: number | null;
  rtoMinutes: number | null; evidenceRef: string | null; reasonCode: string | null; timeline: Ev[]; createdAt: string;
}
interface Rep { backups: number; scheduled: number; validated: number; quarantined: number; restored: number; passed: number; failed: number; restoreSuccessRate: number | null; meanRpoMinutes: number | null; meanRtoMinutes: number | null; maxRtoMinutes: number | null; unresolvedExceptions: number; sourceWatermark: string | null }

const B = '/operations/backups';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const STATUSES = ['SCHEDULED', 'VALIDATED', 'QUARANTINED', 'RESTORED', 'PASSED', 'FAILED'];
const REGIONS = ['cm-yaounde-1', 'cm-douala-1'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'PASSED' ? 'success' : s === 'QUARANTINED' || s === 'FAILED' ? 'warning' : 'info') as 'success' | 'warning' | 'info';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`brs.${s}` as Key)} tone={tone(s)} />; }
const iso = (local: string) => (local ? new Date(local).toISOString() : null);
const mins = (m: number | null, none: string) => (m === null ? none : `${m} min`);

function ScheduleForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ backupRef: '', serviceRef: '', storageRegion: REGIONS[0], encryptionKeyRef: '', watermark: '', expectedChecksum: '', inventoryCount: '' });
  const go = async () => {
    const body = { ...f, watermark: iso(f.watermark), inventoryCount: Number(f.inventoryCount) };
    const v = await act.run(() => api<Backup>('POST', `${B}/records`, { backupId: key.forContent(body), ...body }));
    if (v) { key.done(); onDone(v.backupId); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('brScheduleDo')} onSubmit={go}>
      <Field label={t('brBackupRef')}>{(id) => <input id={id} value={f.backupRef} onChange={(e) => setF({ ...f, backupRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('brService')}>{(id) => <input id={id} value={f.serviceRef} onChange={(e) => setF({ ...f, serviceRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('brStorage')}>{(id) => <select id={id} value={f.storageRegion} onChange={(e) => setF({ ...f, storageRegion: e.target.value })}>{REGIONS.map((r) => <option key={r} value={r}>{r}</option>)}</select>}</Field>
      <Field label={t('brKey')}>{(id) => <input id={id} value={f.encryptionKeyRef} onChange={(e) => setF({ ...f, encryptionKeyRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('brWatermark')}>{(id) => <input id={id} type="datetime-local" value={f.watermark} onChange={(e) => setF({ ...f, watermark: e.target.value })} required />}</Field>
      <Field label={t('brChecksum')}>{(id) => <input id={id} value={f.expectedChecksum} onChange={(e) => setF({ ...f, expectedChecksum: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('brInventory')}>{(id) => <input id={id} type="number" min={0} value={f.inventoryCount} onChange={(e) => setF({ ...f, inventoryCount: e.target.value })} required />}</Field>
      {act.status}
    </Form>
  );
}
const FILTERS = { status: oneOf(STATUSES), from: isoDate, to: isoDate };

export function BackupsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  // Status and period live in the address bar (validated); the free-text search never does.
  const [{ status, from, to }, setFilters] = useUrlFilters(FILTERS);
  const setStatus = (v: string) => setFilters({ status: v }); const setFrom = (v: string) => setFilters({ from: v }); const setTo = (v: string) => setFilters({ to: v });
  const [search, setSearch] = useState('');
  const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}), ...(from ? { periodStart: new Date(from).toISOString() } : {}), ...(to ? { periodEnd: new Date(to).toISOString() } : {}) }).toString();
  const list = usePagedList<Backup>(`${B}/records${qs ? `?${qs}` : ''}`);
  return (
    <Page areaKey="operationsBackups" kind="workspace" title={t('nav.operationsBackups')} description={t('desc.operationsBackups')}>
      <Notice kind="info" role="note">{t('brNote')}</Notice>
      {can('operations.backups.schedule') && <Section title={t('brScheduleTitle')}><ScheduleForm onDone={(id) => nav(paths.record('operationsBackups', id))} /></Section>}
      <Section title={t('brList')}>
        <FilterBar>
          <Field label={t('brStatus')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">{t('brAll')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`brs.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('brSearch')}>{(id) => <input id={id} type="search" value={search} onChange={(e) => setSearch(e.target.value)} maxLength={200} />}</Field>
          <Field label={t('brPeriodStart')}>{(id) => <input id={id} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />}</Field>
          <Field label={t('brPeriodEnd')}>{(id) => <input id={id} type="date" value={to} onChange={(e) => setTo(e.target.value)} />}</Field>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('brNone')}</p> : (
          <Table paged caption={t('brList')} head={[t('brBackupRef'), t('brService'), t('brStatus'), t('brStorage'), t('actions')]}
            rows={rows.map((x) => [x.backupRef, x.serviceRef, <Stage key="s" s={x.status} />, x.storageRegion, <Link key={x.backupId} className="btn small" to={paths.record('operationsBackups', x.backupId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function BackupsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Backup>('GET', `${B}/records/${rid}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Backup | null>(null);
  const [val, setVal] = useState({ observedChecksum: '', observedCount: '', evidenceRef: '' });
  const [res, setRes] = useState({ targetRef: '', startedAt: '', completedAt: '', evidenceRef: '' });
  const [ex, setEx] = useState({ sourceEvents: '', replayedEvents: '', ledgerConsistent: false, evidenceRef: '' });
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown) => { const r = await step.run(() => api<Backup>('POST', `${B}/records/${rid}/${path}`, body)); if (r) setCur(r); };
  return (
    <Page areaKey="operationsBackups" kind="record" title={t('recordTitle', { area: t('nav.operationsBackups') })} recordLabel={v ? v.backupRef : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.backupRef}>
          {v.status === 'QUARANTINED' && <Notice kind="warning" role="status">{t('brQuarantined')} {reasonText(v.reasonCode, lang)}</Notice>}
          {v.status === 'FAILED' && <Notice kind="warning" role="status">{reasonText(v.reasonCode, lang)}</Notice>}
          <dl className="facts">
            <dt>{t('brStatus')}</dt><dd><Stage s={v.status} /></dd>
            <dt>{t('brService')}</dt><dd>{v.serviceRef}</dd>
            <dt>{t('brStorage')}</dt><dd>{v.storageRegion}</dd>
            <dt>{t('brKey')}</dt><dd>{v.encryptionKeyRef}</dd>
            <dt>{t('brWatermark')}</dt><dd>{when(v.watermark, lang)}</dd>
            <dt>{t('brChecksum')}</dt><dd>{v.expectedChecksum}</dd>
            <dt>{t('brInventory')}</dt><dd>{v.inventoryCount}</dd>
            <dt>{t('brScheduledBy')}</dt><dd>{v.scheduledBy}</dd>
            <dt>{t('brRpo')}</dt><dd>{mins(v.rpoMinutes, t('brNotYet'))}</dd>
            <dt>{t('brTarget')}</dt><dd>{v.restoreTarget ?? '—'}</dd>
            <dt>{t('brRto')}</dt><dd>{mins(v.rtoMinutes, t('brNotYet'))}</dd>
          </dl>
          {step.status}
        </Section>
        {can('operations.backups.validate') && v.status === 'SCHEDULED' && (
          <Section title={t('brValidateTitle')}>
            <Form busy={step.busy} submitLabel={t('brValidateDo')} onSubmit={() => send('validate', { ...val, observedCount: Number(val.observedCount) })}>
              <Field label={t('brObservedChecksum')}>{(fid) => <input id={fid} value={val.observedChecksum} onChange={(e) => setVal({ ...val, observedChecksum: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('brObservedCount')}>{(fid) => <input id={fid} type="number" min={0} value={val.observedCount} onChange={(e) => setVal({ ...val, observedCount: e.target.value })} required />}</Field>
              <Field label={t('brEvidence')}>{(fid) => <input id={fid} value={val.evidenceRef} onChange={(e) => setVal({ ...val, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {can('operations.backups.restore') && v.status === 'VALIDATED' && (
          <Section title={t('brRestoreTitle')}>
            <Form busy={step.busy} submitLabel={t('brRestoreDo')} onSubmit={() => send('restore', { targetRef: res.targetRef, startedAt: iso(res.startedAt), completedAt: iso(res.completedAt), evidenceRef: res.evidenceRef })}>
              <Field label={t('brTarget')} hint={t('brTargetHint')}>{(fid) => <input id={fid} value={res.targetRef} onChange={(e) => setRes({ ...res, targetRef: e.target.value })} required pattern="isolated:[A-Za-z0-9_.:/#\-]{1,190}" />}</Field>
              <Field label={t('brStarted')}>{(fid) => <input id={fid} type="datetime-local" value={res.startedAt} onChange={(e) => setRes({ ...res, startedAt: e.target.value })} required />}</Field>
              <Field label={t('brCompleted')}>{(fid) => <input id={fid} type="datetime-local" value={res.completedAt} onChange={(e) => setRes({ ...res, completedAt: e.target.value })} required />}</Field>
              <Field label={t('brEvidence')}>{(fid) => <input id={fid} value={res.evidenceRef} onChange={(e) => setRes({ ...res, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {can('operations.backups.exercise') && v.status === 'RESTORED' && (
          <Section title={t('brExerciseTitle')}>
            <Form busy={step.busy} submitLabel={t('brExerciseDo')} onSubmit={() => send('exercise', { sourceEvents: Number(ex.sourceEvents), replayedEvents: Number(ex.replayedEvents), ledgerConsistent: ex.ledgerConsistent, evidenceRef: ex.evidenceRef })}>
              <Field label={t('brSourceEvents')}>{(fid) => <input id={fid} type="number" min={0} value={ex.sourceEvents} onChange={(e) => setEx({ ...ex, sourceEvents: e.target.value })} required />}</Field>
              <Field label={t('brReplayedEvents')}>{(fid) => <input id={fid} type="number" min={0} value={ex.replayedEvents} onChange={(e) => setEx({ ...ex, replayedEvents: e.target.value })} required />}</Field>
              <Field label={t('brLedger')}>{(fid) => <input id={fid} type="checkbox" checked={ex.ledgerConsistent} onChange={(e) => setEx({ ...ex, ledgerConsistent: e.target.checked })} />}</Field>
              <Field label={t('brEvidence')}>{(fid) => <input id={fid} value={ex.evidenceRef} onChange={(e) => setEx({ ...ex, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        <Section title={t('brTimeline')}>
          {(v.timeline ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('brTimeline')} head={[t('brStatus'), t('brBy'), t('brWhen'), t('brEvidence'), t('brReason')]}
              rows={(v.timeline ?? []).map((e, i) => [<Stage key={`s${i}`} s={e.state} />, e.actor, when(e.at, lang), [e.evidenceRef, e.detailRef].filter(Boolean).join(' · '), e.reasonCode ? reasonText(e.reasonCode, lang) : '—'])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function BackupsReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${B}/report`));
  const none = t('brNotYet');
  return (
    <Page areaKey="operationsBackups" kind="reports" title={t('reportsTitle', { area: t('nav.operationsBackups') })}>
      <Async load={r}>{(x) => (
        <Section title={t('brSummary')}>
          <p className="muted">{t('brWatermarkRep')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : '—'}</p>
          <Table caption={t('brSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('brRepAll'), String(x.backups)], [t('brRepExceptions'), String(x.unresolvedExceptions)],
            [t('brs.SCHEDULED'), String(x.scheduled)], [t('brs.VALIDATED'), String(x.validated)], [t('brs.QUARANTINED'), String(x.quarantined)], [t('brs.RESTORED'), String(x.restored)],
            [t('brs.PASSED'), String(x.passed)], [t('brs.FAILED'), String(x.failed)],
            [t('brRepRate'), x.restoreSuccessRate === null ? none : `${x.restoreSuccessRate} %`], [t('brRepRpo'), mins(x.meanRpoMinutes, none)], [t('brRepRto'), mins(x.meanRtoMinutes, none)], [t('brRepRtoMax'), mins(x.maxRtoMinutes, none)]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${B}/report/export`} filename="backups-report.csv" />}
    </Page>
  );
}
