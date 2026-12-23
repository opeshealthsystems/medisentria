import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice } from '../components/ui';
import { PageNote, ChartCard, ChartRow } from '../components/OpsBoard';
import { personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import './dashboards.css';
import { isOwnRequest } from './myApprovals';

interface Change { proposalId: string; key: string; value: string; previousValue: number; reason: string; proposedBy: string; proposedAt: string; state: string; decidedBy: string | null; decisionReason: string | null; decidedAt: string | null }
interface Setting { key: string; group: string; unit: string; value: number; source: string; defaultValue: number; floor: number; ceiling: number; raiseOnly: boolean; nameEn: string; nameFr: string; descriptionEn: string; descriptionFr: string; pending: Change[] }
interface Catalogue { settings: Setting[]; deployment: { stepUpSeconds: number; supportAccessMinutes: number } }

const S = '/settings';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];

export function SettingsWorkspace() {
  const { t } = useSession();
  const catalogue = useLoad(() => api<Catalogue>('GET', S));
  return (
    <Page areaKey="administrationSettings" kind="workspace" title={t('nav.administrationSettings')} description={t('desc.administrationSettings')}>
      <Async load={catalogue}>{(c) => (<>
        <ChartRow><ChartCard chart={{ title: t('opsSettingsState'), rows: [{ label: t('setApproved'), value: (c.settings ?? []).filter((x) => x.source === 'APPROVED').length, tone: 'ok' }, { label: t('setDefault'), value: (c.settings ?? []).filter((x) => x.source !== 'APPROVED').length }, { label: t('opsSettingsPending'), value: (c.settings ?? []).reduce((n, x) => n + (x.pending ?? []).length, 0), tone: 'wait' }] }} /></ChartRow>
        <div className="ops-settings">{(c.settings ?? []).map((s) => <SettingCard key={s.key} s={s} reload={catalogue.reload} />)}</div>
        {c.deployment && (
          <Section title={t('setFixed')}>
            <p className="muted">{t('setFixedNote')}</p>
            <dl className="facts across">
              <div><dt>{t('setStepUp')}</dt><dd>{t('setSeconds', { n: c.deployment.stepUpSeconds })}</dd></div>
              <div><dt>{t('setSupportAccess')}</dt><dd>{t('setMinutes', { n: c.deployment.supportAccessMinutes })}</dd></div>
            </dl>
          </Section>)}
      </>)}</Async>
      <PageNote>{t('setRule')}</PageNote>
    </Page>
  );
}

function SettingCard({ s, reload }: { s: Setting; reload: () => void }) {
  const { t, lang, can, subject, profile } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [value, setValue] = useState('');
  const [reason, setReason] = useState('');
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [history, setHistory] = useState<Change[] | null>(null);
  const name = lang === 'fr' ? s.nameFr : s.nameEn;
  const unit = (n: number | string) => `${n} ${t(`setUnit.${s.unit}` as Key)}`;
  const when = (iso: string | null) => (iso ? new Date(iso).toLocaleString(`${lang}-${profile.countryCode}`, { timeZone: profile.timezone }) : '—');
  const min = s.raiseOnly ? s.value : s.floor;

  const loadHistory = async () => { const h = await act.run(() => api<Change[]>('GET', `${S}/history/${s.key}`)); if (h) setHistory(h); };
  const propose = async () => {
    const body = { key: s.key, value: Number(value), reason };
    const done = await act.run(() => api<Change>('POST', `${S}/proposals`, { proposalId: key.forContent(body), ...body }));
    if (done) { key.done(); setValue(''); setReason(''); setHistory(null); reload(); }
  };
  const decide = async (c: Change, decision: 'APPROVE' | 'REJECT') => {
    const done = await act.run(() => api<Change>('POST', `${S}/proposals/${c.proposalId}/decision`, { decision, reason: notes[c.proposalId] ?? '' }));
    if (done) { setHistory(null); reload(); }
  };

  return (
    <Section title={name}>
      <p>{lang === 'fr' ? s.descriptionFr : s.descriptionEn}</p>
      <dl className="facts across">
        <div><dt>{t('setCurrent')}</dt><dd><strong>{unit(s.value)}</strong> <StatusBadge text={t(s.source === 'APPROVED' ? 'setApproved' : 'setDefault')} tone={s.source === 'APPROVED' ? 'success' : 'neutral'} /></dd></div>
        <div><dt>{t('setRange')}</dt><dd>{t('setRangeValue', { min: s.floor, max: s.ceiling })}</dd></div>
      </dl>
      {(s.pending ?? []).map((c) => (
        <Notice key={c.proposalId} kind="warning" role="note">
          <p>{t('setProposed', { from: c.previousValue, to: c.value, who: personText(c.proposedBy) })}</p>
          <p>{t('setReason')}: {c.reason}</p>
          {can('administration.settings.decide') && (isOwnRequest(c.proposedBy, subject)
            ? <p>{t('setOwn')}</p>
            : (<div className="row-actions">
              <Field label={t('setDecisionReason')}>{(id) => <input id={id} value={notes[c.proposalId] ?? ''} maxLength={1000} onChange={(e) => setNotes({ ...notes, [c.proposalId]: e.target.value })} />}</Field>
              <button type="button" className="btn small" disabled={act.busy || !(notes[c.proposalId] ?? '').trim()} onClick={() => decide(c, 'APPROVE')}>{t('approve')}</button>
              <button type="button" className="btn small" disabled={act.busy || !(notes[c.proposalId] ?? '').trim()} onClick={() => decide(c, 'REJECT')}>{t('setReject')}</button>
            </div>))}
        </Notice>))}
      {can('administration.settings.propose') && (
        <details className="dash-more"><summary>{t('opsChangeValue')}</summary><Form busy={act.busy} submitLabel={t('setProposeDo')} onSubmit={propose}>
          <Field label={t('setNewValue')} hint={s.raiseOnly ? t('setRaiseOnly') : undefined}>{(id) => <input id={id} type="number" inputMode="numeric" step={1} min={min} max={s.ceiling} required value={value} onChange={(e) => setValue(e.target.value)} />}</Field>
          <Field label={t('setReason')}>{(id) => <input id={id} required maxLength={1000} value={reason} onChange={(e) => setReason(e.target.value)} />}</Field>
        </Form></details>)}
      <div className="row-actions"><button type="button" className="btn small" aria-expanded={history !== null} onClick={() => (history === null ? loadHistory() : setHistory(null))}>{t(history === null ? 'setShowHistory' : 'setHideHistory')}</button></div>
      {act.status}
      {history !== null && (history.length === 0 ? <p className="muted">{t('setNoHistory')}</p> : (
        <Table caption={`${t('setHistory')}: ${name}`} head={[t('setChange'), t('setProposedBy'), t('setReason'), t('setOutcome'), t('setDecidedBy')]}
          rows={history.map((c) => [`${c.previousValue} → ${c.value}`, `${personText(c.proposedBy)} · ${when(c.proposedAt)}`, c.reason, t(`setState.${c.state}` as Key), c.decidedBy ? `${personText(c.decidedBy)} · ${when(c.decidedAt)} · ${c.decisionReason ?? ''}` : '—'])} />))}
    </Section>
  );
}
