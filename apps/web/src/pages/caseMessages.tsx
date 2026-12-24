import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';
import { When } from '../components/SurvBoard';
import { conditionText } from '../format';
import { Entry } from '../components/AreaBoard';
import { who } from '../names';

interface Message { messageId: string; signalId: string; conditionCode: string; kind: string; reasonCode: string; sentBy: string; sentAt: string; outcome: string | null; answerReason: string | null; evidenceRef: string | null; answeredBy: string | null; answeredAt: string | null; sentByMe: boolean }
interface FollowUp { severity: string | null; severityBy: string | null; severityAt: string | null; messages: Message[] }

const S = '/surveillance';
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const SEVERITIES = ['MILD', 'MODERATE', 'SEVERE', 'UNKNOWN'];

/** How severe a case is and the messages about it. key it by the case's state, so it is read again after a step. */
export function FollowUpPanel({ signalId, closed }: { signalId: string; closed: boolean }) {
  const { t, lang, can } = useSession();
  const id = encodeURIComponent(signalId);
  const load = useLoad(() => api<FollowUp>('GET', `${S}/signals/${id}/follow-up`), [signalId]);
  const [current, setCurrent] = useState<FollowUp | null>(null);
  const step = useAction();
  const key = useRequestKey();
  const [severity, setSeverity] = useState('MODERATE');
  const [reason, setReason] = useState('');
  const [answer, setAnswer] = useState({ outcome: 'CORRECTED', reasonCode: '', evidenceRef: '' });
  const post = async (path: string, body: unknown) => { const r = await step.run(() => api<FollowUp>('POST', `${S}/${path}`, body)); if (r) { setCurrent(r); key.done(); } return r; };
  return (
    <Section title={t('cmTitle')}>
      <Async load={load}>{(loaded) => {
        const v = current ?? loaded;
        const messages = v.messages ?? [];
        const open = messages.filter((m) => !m.outcome);
        const asked = open.find((m) => m.kind === 'CORRECTION_REQUEST');
        const canAnswer = can('surveillance.cases.ingest');
        return (<>
          <dl className="facts sb-facts"><div><dt>{t('cmSeverity')}</dt><dd>{v.severity ? `${t(`cmSev.${v.severity}` as Key)} · ${who(v.severityBy)} · ${when(v.severityAt ?? '', lang)}` : t('cmNotStated')}</dd></div></dl>
          {!closed && can('surveillance.cases.review') && (<>
            <div className="row-actions">
              <Field label={t('cmSeverity')}>{(fid) => <select id={fid} value={severity} onChange={(e) => setSeverity(e.target.value)}>{SEVERITIES.map((s) => <option key={s} value={s}>{t(`cmSev.${s}` as Key)}</option>)}</select>}</Field>
              <button type="button" className="btn small" disabled={step.busy} onClick={() => post(`signals/${id}/severity`, { severity })}>{t('cmSaveSeverity')}</button>
            </div>
            {!asked && (
              <Entry title={t('sv.askSource')}><Form busy={step.busy} submitLabel={t('cmAsk')} onSubmit={async () => { if (await post(`signals/${id}/correction-requests`, { messageId: key.forContent({ signalId, reason }), reasonCode: reason })) setReason(''); }}>
                <Field label={t('cmWhy')} hint={t('cmWhyHint')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} required pattern={CODE} />}</Field>
              </Form></Entry>)}
          </>)}
          {messages.length > 0 && <Table caption={t('cmMessages')} head={[t('cmWhat'), t('sigReason'), t('cmFrom'), t('cmAnswer'), t('actions')]}
            rows={messages.map((m) => [t(`cmKind.${m.kind}` as Key), cap(reasonText(m.reasonCode, lang)), `${who(m.sentBy)} · ${when(m.sentAt, lang)}`,
              m.outcome ? [t(`cmOut.${m.outcome}` as Key), m.evidenceRef ?? (m.answerReason && reasonText(m.answerReason, lang)), m.answeredBy && who(m.answeredBy)].filter(Boolean).join(' · ') : <StatusBadge key="w" text={t('cmWaiting')} tone="warning" />,
              !m.outcome && m.kind !== 'CORRECTION_REQUEST' && canAnswer && !m.sentByMe ? <button key="s" type="button" className="btn small" disabled={step.busy} onClick={() => post(`case-messages/${encodeURIComponent(m.messageId)}/answer`, { outcome: 'SEEN' })}>{t('cmSeen')}</button> : ''])} />}
          {asked && canAnswer && !asked.sentByMe && (
            <Form busy={step.busy} submitLabel={t('cmSend')} onSubmit={() => post(`case-messages/${encodeURIComponent(asked.messageId)}/answer`, { outcome: answer.outcome, ...(answer.outcome === 'CORRECTED' ? { evidenceRef: answer.evidenceRef } : { reasonCode: answer.reasonCode }) })}>
              <Field label={t('cmAnswer')}>{(fid) => <select id={fid} value={answer.outcome} onChange={(e) => setAnswer({ ...answer, outcome: e.target.value })}>{['CORRECTED', 'UNCHANGED'].map((o) => <option key={o} value={o}>{t(`cmOut.${o}` as Key)}</option>)}</select>}</Field>
              {answer.outcome === 'CORRECTED'
                ? <Field label={t('cmNewEvidence')} hint={t('cmNewEvidenceHint')}>{(fid) => <input id={fid} value={answer.evidenceRef} onChange={(e) => setAnswer({ ...answer, evidenceRef: e.target.value })} required pattern={REF} />}</Field>
                : <Field label={t('sigReason')}>{(fid) => <input id={fid} value={answer.reasonCode} onChange={(e) => setAnswer({ ...answer, reasonCode: e.target.value })} required pattern={CODE} />}</Field>}
            </Form>)}
          {step.status}
        </>);
      }}</Async>
    </Section>
  );
}

/** Messages about cases that nobody has answered yet. */
export function CaseMessageSection() {
  const { t, lang } = useSession();
  const list = usePagedList<Message>(`${S}/case-messages`, 10);
  return (
    <Section title={t('cmListTitle')}>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('cmNone')}</p> : (
        <Table paged caption={t('cmListTitle')} head={[t('sigCondition'), t('cmWhat'), t('sigReason'), t('cmFrom'), t('actions')]}
          rows={rows.map((m) => [conditionText(m.conditionCode, lang), t(`cmKind.${m.kind}` as Key), cap(reasonText(m.reasonCode, lang)), <When key="w27" at={m.sentAt} />, <Link key={m.messageId} className="btn small" to={paths.record('surveillanceCases', m.signalId)}>{t('openRecord')}</Link>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
    </Section>
  );
}
