import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Form, Notice, Pager, Section, StatusBadge, Table, useAction, useRequestKey } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Setting { settingId: string; kind: 'RULE' | 'RECIPIENT'; codeSystem: string | null; codeVersion: string | null; diseaseCode: string | null; mode: string; recipientRef: string | null; proposedBy: string; state: string; decidedBy: string | null; inForce: boolean }

const A = '/surveillance/notification-settings';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';

/** The system's own name in the records, in words. */
export const isSystem = (actor: string | null | undefined) => Boolean(actor?.startsWith('system:'));

/** Which notifications the system prepares or sends, and to whom corrections go out, by itself. Proposed by one person, approved by another. */
export function NotificationAutomation() {
  const { t, lang, can } = useSession();
  const list = usePagedList<Setting>(A);
  const propose = useAction(); const decide = useAction();
  const recipientKey = useRequestKey(); const ruleKey = useRequestKey();
  const [r, setR] = useState({ recipientRef: '', mode: 'BY_HAND' });
  const [f, setF] = useState({ codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: '', mode: 'PREPARE', recipientRef: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const post = async (key: typeof ruleKey, body: Record<string, unknown>) => {
    const v = await propose.run(() => api<Setting>('POST', A, { settingId: key.forContent(body), ...body }));
    if (v) { key.done(); list.reload(); }
  };
  const act = async (id: string, decision: string) => { if (await decide.run(() => api<Setting>('POST', `${A}/${encodeURIComponent(id)}/decision`, { decision, approvalRef: approval }))) list.reload(); };
  const mayPropose = can('surveillance.cases.policies.propose'), mayDecide = can('surveillance.cases.policies.decide');
  const rows = Array.isArray(list.data) ? list.data : [];
  const known = rows.filter((s) => s.kind === 'RECIPIENT' && s.inForce).map((s) => s.recipientRef ?? '');
  const button = (id: string, decision: string, text: string) => <button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(id, decision)}>{text}</button>;
  return (
    <Section title={t('naTitle')}>
      <p className="muted">{t('naHelp')}</p>
      {mayPropose && (<>
        <h3>{t('naRecipientTitle')}</h3>
        <Form busy={propose.busy} submitLabel={t('naRecipientPropose')} onSubmit={() => post(recipientKey, { kind: 'RECIPIENT', ...r })}>
          <Field label={t('naRecipient')}>{(id) => <input id={id} value={r.recipientRef} onChange={(e) => setR({ ...r, recipientRef: e.target.value })} required pattern={REF} />}</Field>
          <Field label={t('naCorrections')}>{(id) => <select id={id} value={r.mode} onChange={(e) => setR({ ...r, mode: e.target.value })}>{['BY_HAND', 'AUTOMATIC'].map((m) => <option key={m} value={m}>{t(`naMode.${m}` as Key)}</option>)}</select>}</Field>
        </Form>
        <h3>{t('naRuleTitle')}</h3>
        <Form busy={propose.busy} submitLabel={t('naRulePropose')} onSubmit={() => post(ruleKey, { kind: 'RULE', ...f, recipientRef: f.mode === 'OFF' ? null : f.recipientRef })}>
          <Field label={t('naCondition')}>{(id) => <input id={id} value={f.diseaseCode} onChange={set('diseaseCode')} required />}</Field>
          <Field label={t('naCodeList')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
          <Field label={t('naEdition')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
          <Field label={t('naWhat')}>{(id) => <select id={id} value={f.mode} onChange={set('mode')}>{['OFF', 'PREPARE', 'PREPARE_AND_SEND'].map((m) => <option key={m} value={m}>{t(`naMode.${m}` as Key)}</option>)}</select>}</Field>
          {f.mode !== 'OFF' && <Field label={t('naTo')} hint={t('naToHint')}>{(id) => <><input id={id} value={f.recipientRef} onChange={set('recipientRef')} required pattern={REF} list={`${id}-known`} /><datalist id={`${id}-known`}>{known.map((k) => <option key={k} value={k} />)}</datalist></>}</Field>}
        </Form>
        {f.mode === 'PREPARE_AND_SEND' && <Notice kind="warning">{t('naSendWarning')}</Notice>}
      </>)}
      {propose.status}
      {mayDecide && <Field label={t('naApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(all) => all.length === 0 ? <p className="muted">{t('naNone')}</p> : (
        <Table paged caption={t('naTitle')} head={[t('naFor'), t('naWhat'), t('naTo'), t('status'), t('actions')]}
          rows={all.map((s) => [s.kind === 'RULE' ? `${s.diseaseCode} (${s.codeSystem} ${s.codeVersion})` : t('naCorrections'), t(`naMode.${s.mode}` as Key), s.recipientRef ?? '—',
            <span key="s"><StatusBadge text={s.state === 'ENDED' ? t('lnkEnded') : label(STATE_LABELS, s.state, lang)} tone={s.state === 'APPROVED' ? 'success' : s.state === 'PROPOSED' ? 'info' : 'neutral'} /> {s.inForce ? <strong>{t('polInForce')}</strong> : s.state === 'APPROVED' && <span className="muted">{t('polSuperseded')}</span>}</span>,
            mayDecide && s.state === 'PROPOSED' ? <span key="a" className="row-actions">{button(s.settingId, 'APPROVE', t('approve'))}{button(s.settingId, 'REJECT', t('reject'))}</span>
              : mayDecide && s.inForce ? button(s.settingId, 'END', t('naEnd')) : ''])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
    </Section>
  );
}
