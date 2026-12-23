import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, Mono, barsOf } from '../components/OpsBoard';
import { personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Device { deviceRef: string; label: string; operatorSubject: string; keyId: string; expiresAt: string; state: string; enrolledBy: string; lastLocalSeq: number }
interface Tx { localSeq: number; subjectRef: string; baseVersion: number; finality: string; capturedAt: string; deviceHlc: string; serverHlc: string; outcome: string; reason: string | null; appliedVersion: number | null; receivedAt: string; resolution: string | null }
interface Rep { devicesByState: Record<string, number>; wipeOutstanding: number; transactions: number; applied: number; conflictsOpen: number; rejectedByReason: Record<string, number>; maxBacklogSeconds: number; rejectedDevices: string[] }

const S = '/synchronisation';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const dTone = (s: string) => (s === 'ENROLLED' ? 'success' : s === 'EXPIRED' ? 'warning' : 'danger') as 'success' | 'warning' | 'danger';
const oTone = (s: string) => (s === 'APPLIED' ? 'success' : s === 'CONFLICT' ? 'warning' : 'danger') as 'success' | 'warning' | 'danger';
function DState({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`syncd.${s}` as Key)} tone={dTone(s)} />; }
const reasonLabel = (t: ReturnType<typeof useSession>['t'], r: string) => t(`syncr.${r}` as Key);

export function SyncWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const devices = usePagedList<Device>(`${S}/devices`, 15);
  const enrol = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ label: '', operatorSubject: '', publicKey: '', expiresAt: '' });
  const submit = async () => {
    const deviceRef = key.forContent(f);
    const v = await enrol.run(() => api<Device>('POST', `${S}/devices`, { deviceRef, ...f, publicKey: f.publicKey.trim(), expiresAt: new Date(f.expiresAt).toISOString() }));
    if (v) { key.done(); nav(paths.record('synchronisation', v.deviceRef)); }
  };
  return (
    <Page areaKey="synchronisation" kind="workspace" title={t('nav.synchronisation')} description={t('desc.synchronisation')}>
      <ReportBoard<Rep> areaKey="synchronisation" charts={(r) => [
        { title: t('syncDeviceStates'), empty: t('syncNone'), rows: barsOf(r.devicesByState, (k) => t(`syncd.${k}` as Key), (k) => (k === 'ENROLLED' ? 'ok' : k === 'EXPIRED' ? 'wait' : 'act')) },
        { title: t('opsRefusedByReason'), empty: t('opsNoRefusals'), rows: barsOf(r.rejectedByReason, (k) => reasonLabel(t, k), () => 'act') }]}>
        {(r) => (r.conflictsOpen > 0 || r.wipeOutstanding > 0) && (
          <div>
            {r.conflictsOpen > 0 && <Notice kind="warning" role="status">{t('syncOpenConflicts', { n: String(r.conflictsOpen) })}</Notice>}
            {r.wipeOutstanding > 0 && <Notice kind="warning" role="status">{t('syncWipeOutstanding', { n: String(r.wipeOutstanding) })}</Notice>}
          </div>)}
      </ReportBoard>
      <Section title={t('syncDevices')}>
        <Async load={devices}>{(rows) => rows.length === 0 ? <p className="muted">{t('syncNone')}</p> : (
          <Table paged caption={t('syncDevices')} head={[t('syncLabel'), t('syncOperator'), t('status'), t('syncExpires'), t('syncLastSeq'), t('actions')]}
            rows={rows.map((d) => [d.label, personText(d.operatorSubject), <DState key="s" s={d.state} />, when(d.expiresAt, lang), String(d.lastLocalSeq), <Link key={d.deviceRef} className="btn small" to={paths.record('synchronisation', d.deviceRef)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={devices} count={devices.data?.length ?? 0} />
      </Section>
      {can('synchronisation.enroll') && (
        <Entry title={t('syncEnrol')}>
          <p className="muted">{t('syncEnrolHelp')}</p>
          <Form busy={enrol.busy} submitLabel={t('syncEnrolDo')} onSubmit={submit}>
            <Field label={t('syncLabel')}>{(id) => <input id={id} value={f.label} onChange={(e) => setF({ ...f, label: e.target.value })} required maxLength={120} />}</Field>
            <Field label={t('syncOperator')}>{(id) => <input id={id} value={f.operatorSubject} onChange={(e) => setF({ ...f, operatorSubject: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            <Field label={t('syncPublicKey')}>{(id) => <textarea id={id} rows={3} value={f.publicKey} onChange={(e) => setF({ ...f, publicKey: e.target.value })} required />}</Field>
            <Field label={t('syncExpires')}>{(id) => <input id={id} type="datetime-local" value={f.expiresAt} onChange={(e) => setF({ ...f, expiresAt: e.target.value })} required />}</Field>
          </Form>{enrol.status}
        </Entry>)}
      <PageNote>{t('syncNotOfflineReady')}</PageNote>
    </Page>
  );
}

export function SyncRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const dev = useLoad(() => api<Device>('GET', `${S}/devices/${encodeURIComponent(id ?? '')}`), [id]);
  const txs = usePagedList<Tx>(`${S}/devices/${encodeURIComponent(id ?? '')}/transactions`);
  const step = useAction();
  const [cur, setCur] = useState<Device | null>(null);
  const [ref, setRef] = useState('');
  const v = cur ?? dev.data;
  const base = `${S}/devices/${encodeURIComponent(id ?? '')}`;
  const device = async (path: string, body: unknown) => { const r = await step.run(() => api<Device>('POST', `${base}/${path}`, body)); if (r) setCur(r); };
  const resolve = async (seq: number, decision: string) => { const r = await step.run(() => api<Tx>('POST', `${base}/transactions/${seq}/resolution`, { decision, rationaleRef: ref })); if (r) txs.reload(); };
  return (
    <Page areaKey="synchronisation" kind="record" title={t('recordTitle', { area: t('nav.synchronisation') })} recordLabel={v?.label}>
      <Async load={dev}>{() => null}</Async>
      {v && (<>
        <Section title={v.label}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><DState s={v.state} /></dd></div>
            <div><dt>{t('syncOperator')}</dt><dd>{personText(v.operatorSubject)}</dd></div>
            <div><dt>{t('syncKeyId')}</dt><dd><Mono>{v.keyId}</Mono></dd></div>
            <div><dt>{t('syncExpires')}</dt><dd>{when(v.expiresAt, lang)}</dd></div>
          </dl>
          <Field label={t('syncReference')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <div className="row-actions">
            {['ENROLLED', 'EXPIRED'].includes(v.state) && can('synchronisation.revoke') && <ConfirmButton label={t('syncRevoke')} disabled={!ref || step.busy} onConfirm={() => device('revocation', { reasonRef: ref })} />}
            {v.state === 'REVOKED' && can('synchronisation.revoke') && <ConfirmButton label={t('syncWipe')} disabled={!ref || step.busy} onConfirm={() => device('wipe-confirmation', { evidenceRef: ref })} />}
          </div>
          {v.state === 'REVOKED' && <Notice kind="warning" role="status">{t('syncWipeNote')}</Notice>}
          {step.status}
        </Section>
        <Section title={t('syncTransactions')}>
          <Async load={txs}>{(rows) => rows.length === 0 ? <p className="muted">{t('syncNone')}</p> : (
            <Table paged caption={t('syncTransactions')} head={[t('syncSeq'), t('syncSubject'), t('syncCaptured'), t('syncOutcome'), t('actions')]}
              rows={rows.map((x) => [String(x.localSeq), `${x.subjectRef} (v${x.baseVersion}${x.appliedVersion ? ` → v${x.appliedVersion}` : ''})`, when(x.capturedAt, lang),
                <span key="o"><StatusBadge text={t(`synco.${x.outcome}` as Key)} tone={oTone(x.outcome)} />{x.reason ? ` ${reasonLabel(t, x.reason)}` : ''}{x.resolution ? ` · ${t(`syncres.${x.resolution}` as Key)}` : ''}</span>,
                x.outcome === 'CONFLICT' && !x.resolution && can('synchronisation.resolve')
                  ? <span key="a" className="row-actions"><button className="btn small" disabled={!ref || step.busy} onClick={() => resolve(x.localSeq, 'ACCEPT_DEVICE')}>{t('syncAccept')}</button>
                    <button className="btn small" disabled={!ref || step.busy} onClick={() => resolve(x.localSeq, 'KEEP_SERVER')}>{t('syncKeep')}</button></span> : ''])} />
          )}</Async><Pager list={txs} count={txs.data?.length ?? 0} />
          <p className="muted">{t('syncOrderNote')}</p>
        </Section>
      </>)}
    </Page>
  );
}

const age = (s: number) => (s >= 86400 ? `${Math.floor(s / 86400)} d` : s >= 3600 ? `${Math.floor(s / 3600)} h` : `${s} s`);

export function SyncReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${S}/report`));
  return (
    <Page areaKey="synchronisation" kind="reports" title={t('reportsTitle', { area: t('nav.synchronisation') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('syncBacklog')}>
          <Table caption={t('syncBacklog')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('syncTotal'), String(x.transactions)], [t('syncApplied'), String(x.applied)], [t('syncConflictsOpen'), String(x.conflictsOpen)],
            [t('syncOldest'), age(x.maxBacklogSeconds)], [t('syncWipeOut'), String(x.wipeOutstanding)]]} />
        </Section>
        <Section title={t('syncRejected')}>
          {Object.keys(x.rejectedByReason ?? {}).length === 0 ? <p className="muted">{t('syncNone')}</p> : (
            <Table caption={t('syncRejected')} head={[t('perfReason'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.rejectedByReason ?? {}).map(([k, n]) => [reasonLabel(t, k), String(n)])} />)}
          <Table caption={t('syncDeviceStates')} head={[t('status'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.devicesByState ?? {}).map(([k, n]) => [t(`syncd.${k}` as Key), String(n)])} />
          {(x.rejectedDevices ?? []).length > 0 && <ul>{(x.rejectedDevices ?? []).map((d) => <li key={d}><Link to={paths.record('synchronisation', d)}>{t('syncRevokedDevice')}</Link></li>)}</ul>}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${S}/report/export`} filename="synchronisation-report.csv" />}
    </Page>
  );
}
