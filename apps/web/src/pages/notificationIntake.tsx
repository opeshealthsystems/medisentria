import { useState } from 'react';
import { api } from '../api';
import { Async, Field, FilterBar, Notice, Pager, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { reasonText } from '../codes';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';
import { conditionText, refText } from '../format';
import { Clip, When } from '../components/SurvBoard';

interface Intake { intakeId: string; sender: string; notificationReference: string | null; codeSystem: string | null; codeVersion: string | null; conditionCode: string | null; facilityOfficialCode: string | null; eventTime: string | null;
  classification: string | null; deadline: string | null; legalBasis: string | null; facilityVerified: boolean; state: string; problems: string[]; correctable: boolean; receiptRef: string | null; receivedAt: string; decisionReason: string | null }

const I = '/surveillance/notification-intake';
const STATES = ['HELD', 'ACCEPTED', 'REJECTED'] as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];

/** Notifications that other systems sent here, and the review of those that were held. */
export function NotificationIntake() {
  const { t, lang } = useSession();
  const [state, setState] = useState('HELD');
  const [open, setOpen] = useState<Intake | null>(null);
  const list = usePagedList<Intake>(`${I}${state ? `?state=${state}` : ''}`, 10);
  return (
    <Section title={t('niTitle')}>
      <FilterBar><Field label={t('niShow')}>{(id) => <select id={id} value={state} onChange={(e) => { setState(e.target.value); setOpen(null); }}><option value="">{t('filterAll')}</option>{STATES.map((s) => <option key={s} value={s}>{t(`nis.${s}` as Key)}</option>)}</select>}</Field></FilterBar>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('niNone')}</p> : (
        <Table paged caption={t('niTitle')} head={[t('niReference'), t('sigCondition'), t('niFacility'), t('niReceived'), t('status'), t('niProblems'), t('actions')]}
          rows={rows.map((i) => [<Clip key="r">{i.notificationReference}</Clip>, conditionText(i.conditionCode, lang), <span key="f">{i.facilityOfficialCode ?? '—'}{!i.facilityVerified && i.facilityOfficialCode && !i.problems.includes('FACILITY_UNKNOWN') && <> <StatusBadge text={t('niUnverified')} tone="warning" /></>}</span>, <When key="w28" at={i.receivedAt} />,
            <StatusBadge key="s" text={t(`nis.${i.state}` as Key)} tone={i.state === 'ACCEPTED' ? 'success' : i.state === 'HELD' ? 'warning' : 'danger'} />,
            i.problems.map((x) => reasonText(x, lang)).join('; ') || '—',
            i.state === 'HELD' ? <button key="a" type="button" className="btn small" onClick={() => setOpen(i)}>{t('niReview')}</button> : <Clip key="p">{i.receiptRef}</Clip>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {open && <Review key={open.intakeId} item={open} onDone={() => { setOpen(null); list.reload(); }} />}
      <p className="muted">{t('niHelp')}</p>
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
      <dl className="facts sb-facts">
        <div><dt>{t('niReference')}</dt><dd>{item.notificationReference ?? '—'}</dd></div>
        <div><dt>{t('sigCondition')}</dt><dd title={`${item.codeSystem ?? ''} ${item.codeVersion ?? ''}`.trim() || undefined}>{conditionText(item.conditionCode, lang)}</dd></div>
        <div><dt>{t('niFacility')}</dt><dd>{item.facilityOfficialCode ?? '—'}</dd></div>
        <div><dt>{t('sigEventTime')}</dt><dd>{item.eventTime ? when(item.eventTime, lang) : '—'}</dd></div>
        <div><dt>{t('sigClassification')}</dt><dd>{item.classification ? label(STATE_LABELS, item.classification, lang) : '—'}</dd></div>
        <div><dt>{t('notDeadline')}</dt><dd>{item.deadline ? when(item.deadline, lang) : '—'}</dd></div>
        <div><dt>{t('polLegal')}</dt><dd>{refText(item.legalBasis) || '—'}</dd></div>
        <div><dt>{t('niProblems')}</dt><dd><ul>{item.problems.map((x) => <li key={x}>{reasonText(x, lang)}</li>)}</ul></dd></div>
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
