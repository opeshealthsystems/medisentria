import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, barsOf } from '../components/OpsBoard';
import { readable, personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Template { templateId: string; templateKey: string; version: number; channelClass: string; bodyEn: string; bodyFr: string; state: string; proposedBy: string }
interface Attempt { attemptId: string; httpStatus: number; occurredAt: string }
interface Message { messageId: string; templateId: string; recipientRef: string; channel: string; expiresAt: string; ackBy: string | null; state: string; detail: string | null; params: Record<string, string>; attempts: Attempt[]; body: string }
interface Rep { byState: Record<string, number>; deliveryFailures: number; acknowledgedOnTime: number; acknowledgedLate: number; overdueUnacknowledged: number }

const N = '/administration/notifications';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (['ACKNOWLEDGED'].includes(s) ? 'success' : ['DELIVERED', 'SENT', 'APPROVED'].includes(s) ? 'info' : ['FAILED_FINAL', 'REJECTED', 'ESCALATED', 'EXPIRED'].includes(s) ? 'danger' : ['FAILED'].includes(s) ? 'warning' : 'neutral') as 'success' | 'info' | 'danger' | 'warning' | 'neutral';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`ntst.${s}` as Key)} tone={tone(s)} />; }

export function CommsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const tpls = usePagedList<Template>(can('administration.notifications.read') ? `${N}/templates` : null, 10);
  const msgs = usePagedList<Message>(can('administration.notifications.read') ? `${N}/messages` : null, 15);
  const inbox = usePagedList<Message>(can('administration.notifications.acknowledge') ? `${N}/inbox?lang=${lang}` : null, 10);
  const propose = useAction(); const decide = useAction(); const consent = useAction(); const queue = useAction(); const ack = useAction();
  const [tf, setTf] = useState({ templateKey: '', version: '1', channelClass: 'PUBLIC', bodyEn: '', bodyFr: '' });
  const [approval, setApproval] = useState('');
  const [cf, setCf] = useState({ recipientRef: '', channel: 'SMS', state: 'GRANTED', evidenceRef: '' });
  const [qf, setQf] = useState({ templateId: '', recipientRef: '', address: 'mock:ok', channel: 'SMS', expiresAt: '', ackBy: '', lines: '' });
  const doPropose = async () => { const templateId = key.forContent(tf); const v = await propose.run(() => api<Template>('POST', `${N}/templates`, { templateId, ...tf, version: Number(tf.version) })); if (v) { key.done(); tpls.reload(); } };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<Template>('POST', `${N}/templates/${id}/decision`, { decision, approvalRef: approval })); if (v) tpls.reload(); };
  const doConsent = async () => { await consent.run(() => api<void>('POST', `${N}/consents`, cf)); };
  const doQueue = async () => {
    const params = Object.fromEntries(parseLines(qf.lines).map(([k, v]) => [k, v]));
    const messageId = key.forContent(qf);
    const v = await queue.run(() => api<Message>('POST', `${N}/messages`, { messageId, ...qf, expiresAt: new Date(qf.expiresAt).toISOString(), ackBy: qf.ackBy ? new Date(qf.ackBy).toISOString() : null, params }));
    if (v) { key.done(); nav(paths.record('notificationsAdmin', v.messageId)); }
  };
  const doAck = async (id: string) => { const v = await ack.run(() => api<Message>('POST', `${N}/messages/${id}/acknowledgement`, {})); if (v) inbox.reload(); };
  return (
    <Page areaKey="notificationsAdmin" kind="workspace" title={t('nav.notificationsAdmin')} description={t('desc.notificationsAdmin')}>
      <ReportBoard<Rep> areaKey="notificationsAdmin" charts={(r) => [
        { title: t('opsMessagesByState'), empty: t('ntNone'), rows: barsOf(r.byState, (k) => t(`ntst.${k}` as Key), (k) => (k === 'ACKNOWLEDGED' ? 'ok' : ['FAILED', 'FAILED_FINAL', 'EXPIRED', 'ESCALATED'].includes(k) ? 'act' : undefined)) },
        { title: t('opsAnswers'), rows: [{ label: t('ntOnTime'), value: r.acknowledgedOnTime, tone: 'ok' }, { label: t('ntLate'), value: r.acknowledgedLate, tone: 'wait' }, { label: t('ntOverdue'), value: r.overdueUnacknowledged, tone: 'act' }] }]} />
      {can('administration.notifications.acknowledge') && (
        <Section title={t('ntInbox')}>
          <Async load={inbox}>{(rows) => rows.length === 0 ? <p className="muted">{t('ntNone')}</p> : (
            <Table caption={t('ntInbox')} head={[t('ntBody'), t('status'), t('actions')]}
              rows={rows.map((m) => [m.body, <State key="s" s={m.state} />, ['SENT', 'DELIVERED', 'ESCALATED'].includes(m.state) ? <button key="a" className="btn small" disabled={ack.busy} onClick={() => doAck(m.messageId)}>{t('ntAck')}</button> : ''])} paged />
          )}</Async><Pager list={inbox} count={inbox.data?.length ?? 0} />{ack.status}
        </Section>)}
      {can('administration.notifications.read') && (
        <Section title={t('ntMessages')}>
          <Async load={msgs}>{(rows) => rows.length === 0 ? <p className="muted">{t('ntNone')}</p> : (
            <Table caption={t('ntMessages')} head={[t('ntRecipient'), t('ntChannel'), t('ntExpires'), t('status'), t('actions')]}
              rows={rows.map((m) => [personText(m.recipientRef), t(`ntch.${m.channel}` as Key), when(m.expiresAt, lang), <State key="s" s={m.state} />, <Link key={m.messageId} className="btn small" to={paths.record('notificationsAdmin', m.messageId)}>{t('openRecord')}</Link>])} paged />
          )}</Async>
          <Pager list={msgs} count={msgs.data?.length ?? 0} />
        </Section>)}
      {can('administration.notifications.read') && (
        <Section title={t('ntTemplates')}>
          {can('administration.notifications.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
          <Async load={tpls}>{(rows) => rows.length === 0 ? <p className="muted">{t('ntNone')}</p> : (
            <Table paged caption={t('ntTemplates')} head={[t('ntKey'), t('ntClass'), t('ntBody'), t('status'), t('actions')]}
              rows={rows.map((x) => [`${readable(x.templateKey)} v${x.version}`, t(`ntClass${x.channelClass}` as Key), lang === 'fr' ? x.bodyFr : x.bodyEn, <State key="s" s={x.state} />,
                x.state === 'PROPOSED' && can('administration.notifications.decide') ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.templateId, 'APPROVE')}>{t('approve')}</button>
                  <button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.templateId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
          )}</Async><Pager list={tpls} count={tpls.data?.length ?? 0} />{decide.status}
        </Section>)}
      {can('administration.notifications.operate') && (<>
        <Entry title={t('ntConsent')}>
          <p className="muted">{t('ntConsentHelp')}</p>
          <Form busy={consent.busy} submitLabel={t('ntConsentDo')} onSubmit={doConsent}>
            <Field label={t('ntRecipient')}>{(id) => <input id={id} value={cf.recipientRef} onChange={(e) => setCf({ ...cf, recipientRef: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            <Field label={t('ntChannel')}>{(id) => <select id={id} value={cf.channel} onChange={(e) => setCf({ ...cf, channel: e.target.value })}>{['SMS', 'EMAIL', 'IN_APP'].map((c) => <option key={c} value={c}>{t(`ntch.${c}` as Key)}</option>)}</select>}</Field>
            <Field label={t('ntConsentState')}>{(id) => <select id={id} value={cf.state} onChange={(e) => setCf({ ...cf, state: e.target.value })}><option value="GRANTED">{t('ntGranted')}</option><option value="WITHDRAWN">{t('ntWithdrawn')}</option></select>}</Field>
            <Field label={t('ntEvidence')}>{(id) => <input id={id} value={cf.evidenceRef} onChange={(e) => setCf({ ...cf, evidenceRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          </Form>{consent.status}
        </Entry>
        <Entry title={t('ntQueue')}>
          <Async load={tpls}>{(rows) => (
            <Form busy={queue.busy} submitLabel={t('ntQueueDo')} onSubmit={doQueue}>
              <Field label={t('ntTemplate')}>{(id) => <select id={id} value={qf.templateId} onChange={(e) => setQf({ ...qf, templateId: e.target.value })} required><option value="">—</option>{rows.filter((x) => x.state === 'APPROVED').map((x) => <option key={x.templateId} value={x.templateId}>{x.templateKey} v{x.version}</option>)}</select>}</Field>
              <Field label={t('ntRecipient')}>{(id) => <input id={id} value={qf.recipientRef} onChange={(e) => setQf({ ...qf, recipientRef: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
              <Field label={t('ntAddress')}>{(id) => <input id={id} value={qf.address} onChange={(e) => setQf({ ...qf, address: e.target.value })} required />}</Field>
              <Field label={t('ntChannel')}>{(id) => <select id={id} value={qf.channel} onChange={(e) => setQf({ ...qf, channel: e.target.value })}>{['SMS', 'EMAIL', 'IN_APP'].map((c) => <option key={c} value={c}>{t(`ntch.${c}` as Key)}</option>)}</select>}</Field>
              <Field label={t('ntExpires')}>{(id) => <input id={id} type="datetime-local" value={qf.expiresAt} onChange={(e) => setQf({ ...qf, expiresAt: e.target.value })} required />}</Field>
              <Field label={t('ntAckBy')}>{(id) => <input id={id} type="datetime-local" value={qf.ackBy} onChange={(e) => setQf({ ...qf, ackBy: e.target.value })} />}</Field>
              <Field label={t('ntParams')}>{(id) => <textarea id={id} rows={2} value={qf.lines} onChange={(e) => setQf({ ...qf, lines: e.target.value })} />}</Field>
            </Form>)}</Async>{queue.status}
        </Entry></>)}
      {can('administration.notifications.propose') && (
        <Entry title={t('ntPropose')}>
          <p className="muted">{t('ntProposeHelp')}</p>
          <Form busy={propose.busy} submitLabel={t('ntProposeDo')} onSubmit={doPropose}>
            <Field label={t('ntKey')}>{(id) => <input id={id} value={tf.templateKey} onChange={(e) => setTf({ ...tf, templateKey: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('ntVersion')}>{(id) => <input id={id} type="number" min={1} value={tf.version} onChange={(e) => setTf({ ...tf, version: e.target.value })} required />}</Field>
            <Field label={t('ntClass')}>{(id) => <select id={id} value={tf.channelClass} onChange={(e) => setTf({ ...tf, channelClass: e.target.value })}><option value="PUBLIC">{t('ntClassPUBLIC')}</option><option value="SECURE">{t('ntClassSECURE')}</option></select>}</Field>
            <Field label={t('ntBodyEn')}>{(id) => <textarea id={id} rows={2} value={tf.bodyEn} onChange={(e) => setTf({ ...tf, bodyEn: e.target.value })} required maxLength={480} />}</Field>
            <Field label={t('ntBodyFr')}>{(id) => <textarea id={id} rows={2} value={tf.bodyFr} onChange={(e) => setTf({ ...tf, bodyFr: e.target.value })} required maxLength={480} />}</Field>
          </Form>{propose.status}
        </Entry>)}
      <PageNote>{t('ntTestRoute')}</PageNote>
    </Page>
  );
}

export function CommsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const m = useLoad(() => api<Message>('GET', `${N}/messages/${encodeURIComponent(id ?? '')}?lang=${lang}`), [id, lang]);
  const step = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Message | null>(null);
  const [text, setText] = useState('');
  const v = cur ?? m.data;
  const base = `${N}/messages/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Message>('POST', `${base}/${path}`, body)); if (r) { setCur(r); key.done(); } };
  return (
    <Page areaKey="notificationsAdmin" kind="record" title={t('recordTitle', { area: t('nav.notificationsAdmin') })} recordLabel={v?.recipientRef}>
      <Async load={m}>{() => null}</Async>
      {v && (<>
        <Section title={personText(v.recipientRef)}>
          <dl className="facts across">
            <div><dt>{t('status')}</dt><dd><State s={v.state} /></dd></div>
            <div><dt>{t('ntChannel')}</dt><dd>{t(`ntch.${v.channel}` as Key)}</dd></div>
            <div><dt>{t('ntBody')}</dt><dd>{v.body}</dd></div>
            <div><dt>{t('ntExpires')}</dt><dd>{when(v.expiresAt, lang)}</dd></div>
            <div><dt>{t('ntAckBy')}</dt><dd>{v.ackBy ? when(v.ackBy, lang) : '—'}</dd></div>
          </dl>
          {v.state === 'SENT' && <Notice kind="info" role="status">{t('ntSentNotAck')}</Notice>}
          {can('administration.notifications.operate') && (<>
            <div className="row-actions" aria-live="polite">
              {['QUEUED', 'FAILED'].includes(v.state) && <button className="btn small" disabled={step.busy} onClick={() => run('dispatch', { attemptId: key.forContent({ id, n: (v.attempts ?? []).length }) })}>{t('ntSend')}</button>}
              {v.state === 'SENT' && <button className="btn small" disabled={step.busy} onClick={() => run('receipt', { deliveryRef: `receipt:${Date.now()}` })}>{t('ntReceipt')}</button>}
            </div>
            {['SENT', 'DELIVERED', 'FAILED_FINAL'].includes(v.state) && (
              <div className="row-actions">
                <Field label={t('ntEscalateTo')}>{(fid) => <input id={fid} value={text} onChange={(e) => setText(e.target.value)} pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
                <button className="btn small" disabled={!text || step.busy} onClick={() => run('escalation', { toRecipient: text })}>{t('ntEscalate')}</button>
              </div>)}
          </>)}
          {step.status}
        </Section>
        <Section title={t('ntAttempts')}>
          {(v.attempts ?? []).length === 0 ? <p className="muted">{t('ntNone')}</p> : <Table caption={t('ntAttempts')} head={[t('ntHttp'), t('ntWhen')]} rows={(v.attempts ?? []).map((a) => [String(a.httpStatus), when(a.occurredAt, lang)])} />}
        </Section>
      </>)}
    </Page>
  );
}

export function CommsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${N}/report`));
  return (
    <Page areaKey="notificationsAdmin" kind="reports" title={t('reportsTitle', { area: t('nav.notificationsAdmin') })}>
      <Async load={r}>{(x) => (
        <Section title={t('ntSummary')}>
          <Table caption={t('ntSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('ntFailures'), String(x.deliveryFailures)], [t('ntOnTime'), String(x.acknowledgedOnTime)], [t('ntLate'), String(x.acknowledgedLate)], [t('ntOverdue'), String(x.overdueUnacknowledged)],
            ...Object.entries(x.byState ?? {}).map(([k, n]) => [t(`ntst.${k}` as Key), String(n)])]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${N}/report/export`} filename="notifications-report.csv" />}
    </Page>
  );
}
