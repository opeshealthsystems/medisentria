import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, barsOf } from '../components/OpsBoard';
import { readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface In { seq: number; sourceNamespace: string; eventId: string; sourceRef: string; sourceVersion: number; outcome: string; reason: string | null; receivedAt: string }
interface Out { eventId: string; destination: string; purpose: string; contractVersion: string; state: string; attempts: number; createdAt: string }
interface Rep { outboxPending: number; outboxDeadLettered: number; oldestPendingSeconds: number; quarantined: number; rejectedByReason: Record<string, number>; appliedBySource: Record<string, number>; highestVersionBySource: Record<string, number> }

const X = '/integrations/exchanges';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const iTone = (s: string) => (s === 'APPLIED' ? 'success' : s === 'QUARANTINED' ? 'warning' : 'danger') as 'success' | 'warning' | 'danger';
const oTone = (s: string) => (s === 'ACKNOWLEDGED' ? 'success' : s === 'SENT' ? 'info' : s === 'DEAD_LETTERED' ? 'danger' : s === 'FAILED' ? 'warning' : 'neutral') as 'success' | 'info' | 'danger' | 'warning' | 'neutral';
function OState({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`exo.${s}` as Key)} tone={oTone(s)} />; }

export function ExchangesWorkspace() {
  const { t, lang, can } = useSession();
  const key = useRequestKey();
  const inbox = usePagedList<In>(`${X}/inbound`, 10);
  const outbox = usePagedList<Out>(`${X}/outbound`, 10);
  const act = useAction(); const enq = useAction();
  const [f, setF] = useState({ destination: 'mock:ok', purpose: '', payload: '' });
  const [note, setNote] = useState<string | null>(null);
  const redrive = async () => { const n = await act.run(() => api<number>('POST', `${X}/inbound/redrive`, {})); if (n !== undefined) { setNote(t('exApplied', { n: String(n) })); inbox.reload(); } };
  const deliver = async (o: Out) => { const r = await act.run(() => api<Out>('POST', `${X}/outbound/${o.eventId}/delivery`, { attemptId: key.forContent({ id: o.eventId, n: o.attempts }) })); if (r) outbox.reload(); };
  const ack = async (o: Out) => { const r = await act.run(() => api<Out>('POST', `${X}/outbound/${o.eventId}/acknowledgement`, { receiptRef: `receipt:${Date.now()}` })); if (r) outbox.reload(); };
  const requeue = async (o: Out) => { const r = await act.run(() => api<Out>('POST', `${X}/outbound/${o.eventId}/requeue`, {})); if (r) outbox.reload(); };
  const doEnq = async () => { const eventId = key.forContent(f); const r = await enq.run(() => api<Out>('POST', `${X}/outbound`, { eventId, ...f, contractVersion: 'v1' })); if (r) { key.done(); outbox.reload(); } };
  return (
    <Page areaKey="integrationsExchanges" kind="workspace" title={t('nav.integrationsExchanges')} description={t('desc.integrationsExchanges')}>
      <ReportBoard<Rep> areaKey="integrationsExchanges" charts={(r) => [
        { title: t('exCompleteness'), empty: t('opsNoneReceived'), rows: barsOf(r.appliedBySource, readable) },
        { title: t('opsRefusedByReason'), empty: t('opsNoRefusals'), rows: barsOf(r.rejectedByReason, (k) => t(`exr.${k}` as Key), () => 'act') }]} />
      <Section title={t('exOutbound')}>
        <Async load={outbox}>{(rows) => rows.length === 0 ? <p className="muted">{t('exNone')}</p> : (
          <Table caption={t('exOutbound')} head={[t('exDestination'), t('exPurpose'), t('ntWhen'), t('exAttempts'), t('status'), t('actions')]}
            rows={rows.map((o) => [t(`exd.${o.destination}` as Key).startsWith('exd.') ? readable(o.destination) : t(`exd.${o.destination}` as Key), readable(o.purpose), when(o.createdAt, lang), String(o.attempts), <OState key="s" s={o.state} />,
              <span key="a" className="row-actions"><Link className="btn small" to={paths.record('integrationsExchanges', o.eventId)}>{t('openRecord')}</Link>
                {can('integrations.exchanges.operate') && ['PENDING', 'FAILED', 'REQUEUED'].includes(o.state) && <button className="btn small" disabled={act.busy} onClick={() => deliver(o)}>{t('exDeliver')}</button>}
                {can('integrations.exchanges.operate') && o.state === 'SENT' && <button className="btn small" disabled={act.busy} onClick={() => ack(o)}>{t('exAck')}</button>}
                {can('integrations.exchanges.operate') && o.state === 'DEAD_LETTERED' && <button className="btn small" disabled={act.busy} onClick={() => requeue(o)}>{t('exRequeue')}</button>}</span>])} paged />
        )}</Async><Pager list={outbox} count={outbox.data?.length ?? 0} />{act.status}
      </Section>
      <Section title={t('exInbound')}>
        {can('integrations.exchanges.operate') && <div className="row-actions"><button className="btn small" disabled={act.busy} onClick={redrive}>{t('exRedrive')}</button></div>}
        {note && <p role="status">{note}</p>}
        <Async load={inbox}>{(rows) => rows.length === 0 ? <p className="muted">{t('exNone')}</p> : (
          <Table caption={t('exInbound')} head={[t('exSource'), t('exRecord'), t('exVersion'), t('status'), t('ntWhen')]}
            rows={rows.map((i) => [readable(i.sourceNamespace), i.sourceRef, `v${i.sourceVersion}`, <span key="s"><StatusBadge text={t(`exi.${i.outcome}` as Key)} tone={iTone(i.outcome)} />{i.reason ? ` ${t(`exr.${i.reason}` as Key)}` : ''}</span>, when(i.receivedAt, lang)])} paged />
        )}</Async>
        <Pager list={inbox} count={inbox.data?.length ?? 0} />
      </Section>
      {can('integrations.exchanges.operate') && (
        <Entry title={t('exEnqueue')}>
          <Form busy={enq.busy} submitLabel={t('exEnqueueDo')} onSubmit={doEnq}>
            <Field label={t('exDestination')}>{(id) => <select id={id} value={f.destination} onChange={(e) => setF({ ...f, destination: e.target.value })}>{['mock:ok', 'mock:fail', 'mock:down'].map((d) => <option key={d} value={d}>{d}</option>)}</select>}</Field>
            <Field label={t('exPurpose')}>{(id) => <input id={id} value={f.purpose} onChange={(e) => setF({ ...f, purpose: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('exPayload')}>{(id) => <textarea id={id} rows={3} value={f.payload} onChange={(e) => setF({ ...f, payload: e.target.value })} required maxLength={4000} />}</Field>
          </Form>{enq.status}
        </Entry>)}
      <PageNote>{t('exTestRoute')}</PageNote>
    </Page>
  );
}

export function ExchangesRecordPage({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const list = useLoad(() => api<Out>('GET', `${X}/outbound/${encodeURIComponent(id ?? '')}`), [id]);
  return (
    <Page areaKey="integrationsExchanges" kind="record" title={t('recordTitle', { area: t('nav.integrationsExchanges') })} recordLabel={id?.slice(0, 8)}>
      <Async load={list}>{(o) => {
        return (
          <Section title={o.destination}>
            <dl className="facts across">
              <div><dt>{t('status')}</dt><dd><OState s={o.state} /></dd></div><div><dt>{t('exPurpose')}</dt><dd>{readable(o.purpose)}</dd></div><div><dt>{t('exAttempts')}</dt><dd>{o.attempts}</dd></div><div><dt>{t('ntWhen')}</dt><dd>{when(o.createdAt, lang)}</dd></div>
            </dl>
            {o.state === 'ACKNOWLEDGED' && <Notice kind="info" role="status">{t('exAckNote')}</Notice>}
            <p className="muted">{t('exTestRoute')}</p>
          </Section>);
      }}</Async>
    </Page>
  );
}

export function ExchangesReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${X}/report`));
  return (
    <Page areaKey="integrationsExchanges" kind="reports" title={t('reportsTitle', { area: t('nav.integrationsExchanges') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('exLag')}><Table caption={t('exLag')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('exPending'), String(x.outboxPending)], [t('exDead'), String(x.outboxDeadLettered)], [t('exOldest'), `${x.oldestPendingSeconds} s`], [t('exQuarantined'), String(x.quarantined)]]} /></Section>
        <Section title={t('exRejected')}>{Object.keys(x.rejectedByReason ?? {}).length === 0 ? <p className="muted">{t('exNone')}</p> : <Table caption={t('exRejected')} head={[t('perfReason'), t('sumCount')]} numeric={[1]} rows={Object.entries(x.rejectedByReason ?? {}).map(([k, n]) => [t(`exr.${k}` as Key), String(n)])} />}</Section>
        <Section title={t('exCompleteness')}><Table caption={t('exCompleteness')} head={[t('exSource'), t('exAppliedCount'), t('exHighest')]} rows={Object.entries(x.appliedBySource ?? {}).map(([k, n]) => [k, String(n), `v${x.highestVersionBySource?.[k]}`])} /></Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${X}/report/export`} filename="exchanges-report.csv" />}
    </Page>
  );
}
