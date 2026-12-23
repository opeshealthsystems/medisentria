import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Notice, Pager, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { reasonText } from '../codes';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Intake { intakeId: string; sender: string; notificationReference: string | null; codeSystem: string | null; codeVersion: string | null; conditionCode: string | null; facilityOfficialCode: string | null; eventTime: string | null;
  classification: string | null; deadline: string | null; legalBasis: string | null; facilityVerified: boolean; state: string; problems: string[]; correctable: boolean; receiptRef: string | null; receivedAt: string; decisionReason: string | null;
  classificationNow?: string | null; withdrawn?: boolean; corrections?: Correction[] }
interface Correction { number: number; kind: string; classification: string | null; receivedAt: string; receiptRef: string }
interface Summary { counted: number; byClassification: Record<string, number>; corrected: number; withdrawn: number; held: number }

const I = '/surveillance/notification-intake';
const STATES = ['HELD', 'ACCEPTED', 'REJECTED'] as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];

/** Notifications that other systems sent here, and the review of those that were held. */
export function NotificationIntake() {
  const { t, lang } = useSession();
  const [state, setState] = useState('HELD');
  const [open, setOpen] = useState<Intake | null>(null);
  const [shown, setShown] = useState<Intake | null>(null);
  const totals = useLoad(() => api<Summary>('GET', `${I}/summary`), []);
  const now = (i: Intake) => (i.withdrawn ? <StatusBadge text={t('niWithdrawn')} tone="neutral" /> : <>{i.classificationNow ?? i.classification ? label(STATE_LABELS, i.classificationNow ?? i.classification ?? '', lang) : '—'}{i.corrections?.length ? <> <StatusBadge text={t('niCorrected')} tone="info" /></> : null}</>);
  const list = usePagedList<Intake>(`${I}${state ? `?state=${state}` : ''}`);
  return (
    <Section title={t('niTitle')}>
      <p className="muted">{t('niHelp')}</p>
      {totals.data?.byClassification && <p>{t('niTotals', { n: String(totals.data.counted), corrected: String(totals.data.corrected), withdrawn: String(totals.data.withdrawn) })}{Object.entries(totals.data.byClassification).map(([k, n]) => ` ${label(STATE_LABELS, k, lang)}: ${n}.`)}</p>}
      <Field label={t('niShow')}>{(id) => <select id={id} value={state} onChange={(e) => { setState(e.target.value); setOpen(null); setShown(null); }}><option value="">{t('filterAll')}</option>{STATES.map((s) => <option key={s} value={s}>{t(`nis.${s}` as Key)}</option>)}</select>}</Field>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('niNone')}</p> : (
        <Table paged caption={t('niTitle')} head={[t('niReference'), t('sigCondition'), t('niFacility'), t('niReceived'), t('niNow'), t('status'), t('niProblems'), t('actions')]}
          rows={rows.map((i) => [i.notificationReference ?? '—', i.conditionCode ?? '—', <span key="f">{i.facilityOfficialCode ?? '—'}{!i.facilityVerified && i.facilityOfficialCode && !i.problems.includes('FACILITY_UNKNOWN') && <> <StatusBadge text={t('niUnverified')} tone="warning" /></>}</span>, when(i.receivedAt, lang), <span key="n">{now(i)}</span>,
            <StatusBadge key="s" text={t(`nis.${i.state}` as Key)} tone={i.state === 'ACCEPTED' ? 'success' : i.state === 'HELD' ? 'warning' : 'danger'} />,
            i.problems.map((x) => reasonText(x, lang)).join('; ') || '—',
            i.state === 'HELD' ? <button key="a" type="button" className="btn small" onClick={() => setOpen(i)}>{t('niReview')}</button> : <span key="r">{i.receiptRef ?? ''}{i.corrections?.length ? <> <button type="button" className="btn small" onClick={() => setShown(i)}>{t('niHistory')}</button></> : null}</span>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {open && <Review key={open.intakeId} item={open} onDone={() => { setOpen(null); list.reload(); totals.reload(); }} />}
      {shown && <div role="group" aria-label={t('niHistoryOf')}><h3>{t('niHistoryOf')}: {shown.notificationReference}</h3>
        <Table caption={t('niHistoryOf')} head={[t('niMessage'), t('niSaid'), t('niReceived'), t('notReceipt')]}
          rows={[[t('niFirst'), shown.classification ? label(STATE_LABELS, shown.classification, lang) : '—', when(shown.receivedAt, lang), shown.receiptRef ?? '—'],
            ...(shown.corrections ?? []).map((c) => [`${t('ncWhat')} ${c.number}`, c.classification ? label(STATE_LABELS, c.classification, lang) : t('niWithdrawn'), when(c.receivedAt, lang), c.receiptRef])]} /></div>}
    </Section>
  );
}

function Review({ item, onDone }: { item: Intake; onDone: () => void }) {
  const { t, lang } = useSession();
  const act = useAction();
  const [f, setF] = useState({ facility: '', condition: '', reason: '' });
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const decide = async (decision: 'ACCEPT' | 'REJECT') => {
    const r = await act.run(() => api<Intake>('POST', `${I}/${encodeURIComponent(item.intakeId)}/decision`, { decision, reasonCode: f.reason, facilityOfficialCode: f.facility || null, conditionCode: f.condition || null }));
    if (r) onDone();
  };
  return (
    <div role="group" aria-label={t('niReviewing')}>
      <h3>{t('niReviewing')}</h3>
      <dl className="facts">
        <dt>{t('niReference')}</dt><dd>{item.notificationReference ?? '—'}</dd>
        <dt>{t('sigCondition')}</dt><dd>{`${item.conditionCode ?? '—'} (${item.codeSystem ?? '—'} ${item.codeVersion ?? '—'})`}</dd>
        <dt>{t('niFacility')}</dt><dd>{item.facilityOfficialCode ?? '—'}</dd>
        <dt>{t('sigEventTime')}</dt><dd>{item.eventTime ? when(item.eventTime, lang) : '—'}</dd>
        <dt>{t('sigClassification')}</dt><dd>{item.classification ? label(STATE_LABELS, item.classification, lang) : '—'}</dd>
        <dt>{t('notDeadline')}</dt><dd>{item.deadline ? when(item.deadline, lang) : '—'}</dd>
        <dt>{t('polLegal')}</dt><dd>{item.legalBasis ?? '—'}</dd>
        <dt>{t('niProblems')}</dt><dd><ul>{item.problems.map((x) => <li key={x}>{reasonText(x, lang)}</li>)}</ul></dd>
      </dl>
      {!item.correctable && <Notice kind="warning">{t('niInvalid')}</Notice>}
      <div className="row-actions">
        {item.correctable && <>
          <Field label={t('niUseFacility')}>{(id) => <input id={id} value={f.facility} maxLength={50} onChange={set('facility')} />}</Field>
          <Field label={t('niUseCondition')}>{(id) => <input id={id} value={f.condition} maxLength={80} onChange={set('condition')} />}</Field></>}
        <Field label={t('niReason')} hint={t('niReasonHint')}>{(id) => <input id={id} value={f.reason} maxLength={60} onChange={set('reason')} />}</Field>
        {item.correctable && <button type="button" className="btn small" disabled={act.busy || !f.reason} onClick={() => decide('ACCEPT')}>{t('niAccept')}</button>}
        <button type="button" className="btn small" disabled={act.busy || !f.reason} onClick={() => decide('REJECT')}>{t('niReject')}</button>
      </div>
      {act.status}
    </div>
  );
}
