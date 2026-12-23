import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Pager, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { reasonText } from '../codes';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { isSystem } from './notificationAutomation';
import { useSession } from '../session';

interface Correction { correctionId: string; notificationId: string; signalId: string; conditionCode: string; recipientRef: string; kind: string; classification: string | null; reasonCode: string; state: string; route: string | null; receiptRef: string | null; createdBy: string; createdAt: string;
  originalReceiptRef?: string | null; sendingPossible?: boolean; sentBy?: string | null; delivery?: { state: string; attempts: number; maxAttempts: number; nextAttemptAt: string | null; reason: string | null; authorityReason: string | null } | null }

const C = '/surveillance/notification-corrections';
const TONE: Record<string, 'warning' | 'info' | 'success' | 'neutral'> = { TO_SEND: 'warning', SENT: 'info', ACKNOWLEDGED: 'success', REPLACED: 'neutral' };

function useWhat() {
  const { t, lang } = useSession();
  return (c: Correction) => (c.classification ? `${t('ncKind.RECLASSIFIED')}: ${label(STATE_LABELS, c.classification, lang)}` : t('ncKind.WITHDRAWN'));
}
function CorrectionBadge({ state }: { state: string }) {
  const { t } = useSession();
  return <StatusBadge text={t(`ncState.${state}` as Key)} tone={TONE[state] ?? 'neutral'} />;
}
/** Where a correction stands, in one badge: the state of its delivery while this system is sending it, otherwise its own. */
export function CorrectionStatus({ status }: { status: string }) {
  const { t } = useSession();
  return TONE[status] ? <CorrectionBadge state={status} /> : <StatusBadge text={t(`ntd.${status}` as Key)} tone={['REFUSED', 'FAILED'].includes(status) ? 'danger' : status === 'RETRY' ? 'warning' : 'info'} />;
}
const status = (c: Correction) => (c.delivery && !['ACKNOWLEDGED', 'REPLACED'].includes(c.state) && !['DELIVERED', 'CANCELLED'].includes(c.delivery.state) ? c.delivery.state : c.state);

/** Corrections nobody has finished: not sent yet, or sent without a receipt. */
export function CorrectionSection() {
  const { t, lang } = useSession();
  const what = useWhat();
  const list = usePagedList<Correction>(C);
  return (
    <Section title={t('ncListTitle')}>
      <p className="muted">{t('ncHelp')}</p>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('ncNone')}</p> : (
        <Table paged caption={t('ncListTitle')} head={[t('notRecipient'), t('sigCondition'), t('ncWhat'), t('status'), t('ncSince'), t('actions')]}
          rows={rows.map((c) => [c.recipientRef, c.conditionCode, what(c), <CorrectionStatus key="s" status={status(c)} />, when(c.createdAt, lang),
            <Link key={c.correctionId} className="btn small" to={paths.record('surveillanceNotifications', c.notificationId)}>{t('openRecord')}</Link>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}

/** The corrections of one notification, with the next step for whoever may take it. Nothing is shown when there are none. */
export function CorrectionPanel({ notificationId }: { notificationId: string }) {
  const { t, lang, can } = useSession();
  const what = useWhat();
  const list = usePagedList<Correction>(`${C}?notificationId=${encodeURIComponent(notificationId)}`);
  const step = useAction();
  const [route, setRoute] = useState('FACILITY');
  const [receipt, setReceipt] = useState('');
  const post = async (c: Correction, path: string, body: unknown) => { if (await step.run(() => api('POST', `${C}/${encodeURIComponent(c.correctionId)}/${path}`, body))) { setReceipt(''); list.reload(); } };
  const rows = Array.isArray(list.data) ? list.data : [];
  if (!rows.length && !list.error) return null;
  const toSend = rows.find((c) => c.state === 'TO_SEND');
  const open = rows.find((c) => ['TO_SEND', 'SENT'].includes(c.state));
  const d = open?.delivery ?? null;
  const stopped = d !== null && ['REFUSED', 'FAILED'].includes(d.state);
  const direct = open && open.sendingPossible && (stopped || (open.state === 'TO_SEND' && (!d || d.state === 'CANCELLED')));
  const sent = rows.find((c) => c.state === 'SENT');
  return (
    <Section title={t('ncTitle')}>
      <Async load={list}>{() => (<>
        <p className="muted">{t('ncHelp')}</p>
        <Table caption={t('ncTitle')} head={[t('ncWhat'), t('sigReason'), t('status'), t('notRoute'), t('notReceipt'), t('ncSince')]}
          rows={rows.map((c) => [what(c), reasonText(c.reasonCode, lang), <CorrectionStatus key="s" status={status(c)} />, c.route ? label(STATE_LABELS, c.route, lang) : '—', c.receiptRef ?? '—', when(c.createdAt, lang)])} />
        {open && <dl className="facts">
          <dt>{t('ncOriginal')}</dt><dd>{open.originalReceiptRef ?? t('ncOriginalWaiting')}</dd>
          {open.sentBy && <><dt>{t('naSentBy')}</dt><dd>{isSystem(open.sentBy) ? t('naSystem') : open.sentBy}</dd></>}
          {d && <><dt>{t('notAttempts')}</dt><dd>{t('notAttemptsOf', { n: String(d.attempts), max: String(d.maxAttempts) })}</dd></>}
          {d?.nextAttemptAt && <><dt>{t(d.state === 'HELD' ? 'notHeldCheck' : 'notNextAttempt')}</dt><dd>{when(d.nextAttemptAt, lang)}</dd></>}
          {d?.reason && <><dt>{t('notWhy')}</dt><dd>{reasonText(d.reason, lang)}</dd></>}
          {d?.authorityReason && <><dt>{t('notAuthorityReason')}</dt><dd>{reasonText(d.authorityReason, lang)}</dd></>}
        </dl>}
        {open && direct && can('surveillance.notifications.send') && <div className="row-actions"><button type="button" className="btn small primary" disabled={step.busy} onClick={() => post(open, 'dispatch', { route: 'DIRECT' })}>{t(stopped ? 'ncDirectAgain' : 'ncDirect')}</button></div>}
        {toSend && toSend.delivery?.state !== 'SENDING' && can('surveillance.notifications.send') && <div className="row-actions">
          <Field label={t('ncRoute')}>{(fid) => <select id={fid} value={route} onChange={(e) => setRoute(e.target.value)}>{['FACILITY', 'OHN'].map((r) => <option key={r} value={r}>{label(STATE_LABELS, r, lang)}</option>)}</select>}</Field>
          <button type="button" className="btn small" disabled={step.busy} onClick={() => post(toSend, 'dispatch', { route })}>{t('ncSend')}</button></div>}
        {sent && can('surveillance.notifications.receipt') && <div className="row-actions">
          <Field label={t('ncReceipt')}>{(fid) => <input id={fid} value={receipt} onChange={(e) => setReceipt(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <button type="button" className="btn small" disabled={step.busy || !receipt} onClick={() => post(sent, 'receipt', { receiptRef: receipt })}>{t('ncRecordReceipt')}</button></div>}
      </>)}</Async>
      {step.status}
      <Pager list={list} count={rows.length} />
    </Section>
  );
}
