import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, FilterBar, Form, Notice, Pager, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { conditionText, refText } from '../format';
import { Entry } from '../components/AreaBoard';
import { Clip, When } from '../components/SurvBoard';
import { codeText, who } from '../names';

interface ResultRevision { resultId: string | null; testCode: string; version: number; state: string; interpretation: string | null; value: string | null; methodCode: string | null; receivedAt: string; verifiedAt: string | null; cited: boolean; changed: string[] }
interface CaseRevision { signalId: string; sourceVersion: string; conditionCode: string; patientLink: string; eventTime: string; onsetDate: string | null; state: string; classification: string | null; reportedAt: string; changed: string[] }
interface Evidence { status: string; conflictsWithClassification: boolean; conflictingResults: boolean; conflictingCases: string[]; reviewNeeded: boolean; basis: string; results: ResultRevision[]; caseRevisions: CaseRevision[];
  reviews: { decision: string; reasonCode: string; actor: string; at: string; current: boolean }[] }
interface ReviewItem { signalId: string; conditionCode: string; eventTime: string; classification: string | null; status: string; conflictsWithClassification: boolean; conflictingResults: boolean }
interface Suggestion { suggestionId: string; resultVersion: number; specimenRef: string; testCode: string; interpretation: string; conditionCode: string; state: string; signalId: string | null; receivedAt: string }
interface LabLink { linkId: string; systemUri: string; testCode: string; interpretation: string; codeSystem: string; codeVersion: string; conditionCode: string; basisRef: string; version: number; state: string; effective: boolean }

const S = '/surveillance';
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const tone = (s: string) => (s === 'VERIFIED' ? 'success' : ['AMENDED', 'WITHDRAWN', 'REJECTED'].includes(s) ? 'danger' : 'warning') as 'success' | 'danger' | 'warning';
/** The browser's local date and time, as a datetime-local field wants it. */
const localInput = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);

/** Whether the case's evidence reference is a verified laboratory result held here, its revisions side by side, and the record of who decided what about a change. key it by the case's state so it is read again after a step. */
export function EvidencePanel({ signalId, closed }: { signalId: string; closed: boolean }) {
  const { t, lang, can } = useSession();
  const id = encodeURIComponent(signalId);
  const load = useLoad(() => api<Evidence>('GET', `${S}/signals/${id}/evidence`), [signalId]);
  const [current, setCurrent] = useState<Evidence | null>(null);
  const step = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ decision: 'CASE_STANDS', reasonCode: '' });
  const send = async (basis: string) => {
    const reviewId = key.forContent({ ...f, basis });
    const r = await step.run(() => api<Evidence>('POST', `${S}/signals/${id}/evidence-review`, { reviewId, basis, ...f }));
    if (r) { key.done(); setCurrent(r); } else load.reload();
  };
  const mark = (row: { changed: string[] }, field: string, text: string) => (row.changed.includes(field) ? <strong key={field}>{text} ({t('evcChanged')})</strong> : text);
  const cls = (c: string | null) => (c ? label(STATE_LABELS, c, lang) : '—');
  return (
    <Section title={t('evcTitle')}>
      <Async load={load}>{(loaded) => {
        const v = current ?? loaded;
        const results = v.results ?? [], cases = v.caseRevisions ?? [], reviews = v.reviews ?? [];
        if (!v.status) return null;
        return (<>
          <p><StatusBadge text={t(`evs.${v.status}` as Key)} tone={tone(v.status)} /> {t(`evh.${v.status}` as Key)}</p>
          {v.conflictsWithClassification && <Notice kind="warning" role="status">{t('evcContradicts')}</Notice>}
          {v.conflictingResults && <Notice kind="warning" role="status">{t('evcMixed')}{' '}
            {(v.conflictingCases ?? []).map((c, i) => <Link key={c} className="btn small" to={paths.record('surveillanceCases', c)}>{t('evcOtherCase', { n: String(i + 1) })}</Link>)}</Notice>}
          {v.reviewNeeded && <Notice kind="info" role="status">{t('evcReviewNeeded')}</Notice>}
          {results.length > 0 && <>
            <h3>{t('evcResults')}</h3>
            {results.some((r) => r.interpretation === null) && <p className="muted">{t('evcValuesHidden')}</p>}
            <Table caption={t('evcResults')} head={[t('lbTest'), cap(t('evcVersion')), t('status'), t('lbInterp'), t('lbValue'), t('lbMethod'), t('lbVerifiedAt')]}
              rows={results.map((r) => [codeText(r.testCode, lang), `${r.version}${r.cited ? ` (${t('evcCited')})` : ''}`, r.resultId ? <Link key="s" to={paths.record('surveillanceLaboratory', r.resultId)}>{t(`lbs.${r.state}` as Key)}</Link> : t(`lbs.${r.state}` as Key),
                mark(r, 'interpretation', r.interpretation ? t(`lbi.${r.interpretation}` as Key) : t('evcHidden')), mark(r, 'value', r.value ?? t('evcHidden')), mark(r, 'methodCode', r.methodCode ?? t('evcHidden')), r.verifiedAt ? when(r.verifiedAt, lang) : '—'])} /></>}
          {cases.length > 1 && <>
            <h3>{t('evcCases')}</h3>
            <Table caption={t('evcCases')} head={[cap(t('evcVersion')), t('sigCondition'), t('sigPatientLink'), t('sigEventTime'), t('sigOnset'), t('status'), t('sigClassification'), t('actions')]}
              rows={cases.map((c) => [c.sourceVersion, mark(c, 'conditionCode', c.conditionCode), mark(c, 'patientLink', c.patientLink), mark(c, 'eventTime', when(c.eventTime, lang)), mark(c, 'onsetDate', c.onsetDate ?? '—'),
                label(STATE_LABELS, c.state, lang), mark(c, 'classification', cls(c.classification)), c.signalId === signalId ? t('evcThis') : <Link key="o" className="btn small" to={paths.record('surveillanceCases', c.signalId)}>{t('openRecord')}</Link>])} /></>}
          {v.reviewNeeded && !closed && can('surveillance.cases.review') && (
            <Form busy={step.busy} submitLabel={t('evcDecide')} onSubmit={() => send(v.basis)}>
              <Field label={t('evcDecision')}>{(fid) => <select id={fid} value={f.decision} onChange={(e) => setF({ ...f, decision: e.target.value })}>{['CASE_STANDS', 'CASE_TO_CHANGE'].map((d) => <option key={d} value={d}>{t(`evd.${d}` as Key)}</option>)}</select>}</Field>
              <Field label={t('evcWhy')} hint={t('evcWhyHint')}>{(fid) => <input id={fid} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>)}
          {step.status}
          {reviews.length > 0 && <Table caption={t('evcReviews')} head={[t('evcDecisionShort'), t('evcWhy'), t('evcBy'), t('evcAt'), t('evcStill')]}
            rows={reviews.map((r) => [t(`evd.${r.decision}` as Key), codeText(r.reasonCode, lang), who(r.actor), <When key="w24" at={r.at} />, r.current ? t('fmYes') : t('evcEarlier')])} />}
        </>);
      }}</Async>
    </Section>
  );
}

/** Cases whose laboratory evidence changed or conflicts and that nobody has looked at since. */
export function EvidenceReviewSection() {
  const { t, lang } = useSession();
  const list = usePagedList<ReviewItem>(`${S}/evidence-reviews`, 10);
  const why = (r: ReviewItem) => [['AMENDED', 'WITHDRAWN'].includes(r.status) ? t(`evs.${r.status}` as Key) : '', r.conflictsWithClassification ? t('evcContradictsShort') : '', r.conflictingResults ? t('evcMixedShort') : ''].filter(Boolean).join(' · ');
  return (
    <Section title={t('evcQueue')}>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('evcQueueNone')}</p> : (
        <Table paged caption={t('evcQueue')} head={[t('sigCondition'), t('sigEventTime'), t('evcReason'), t('actions')]}
          rows={rows.map((r) => [conditionText(r.conditionCode, lang), <When key="w25" at={r.eventTime} />, why(r), <Link key="o" className="btn small" to={paths.record('surveillanceCases', r.signalId)}>{t('openRecord')}</Link>])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      <p className="muted">{t('evcQueueHelp')}</p>
    </Section>
  );
}

/** Verified results that an approved laboratory link says may be a case. An officer turns one into an ordinary candidate case or dismisses it. */
export function SuggestionSection() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const [state, setState] = useState('OPEN');
  const list = usePagedList<Suggestion>(`${S}/case-suggestions?state=${state}`, 10);
  const step = useAction();
  const key = useRequestKey();
  const [chosen, setChosen] = useState<Suggestion | null>(null);
  const [f, setF] = useState({ patientLink: '', eventTime: '', onsetDate: '' });
  const [reason, setReason] = useState('');
  const pick = (g: Suggestion) => { setChosen(g); setF({ patientLink: '', eventTime: localInput(new Date(g.receivedAt)), onsetDate: '' }); setReason(''); };
  const accept = async (g: Suggestion) => {
    const signalId = key.forContent({ g: g.suggestionId, ...f });
    const r = await step.run(() => api<Suggestion>('POST', `${S}/case-suggestions/${g.suggestionId}/acceptance`, { signalId, patientLink: f.patientLink, eventTime: new Date(f.eventTime).toISOString(), onsetDate: f.onsetDate || null }));
    if (r) { key.done(); nav(paths.record('surveillanceCases', signalId)); }
  };
  const dismiss = async (g: Suggestion) => { const r = await step.run(() => api<Suggestion>('POST', `${S}/case-suggestions/${g.suggestionId}/dismissal`, { reasonCode: reason })); if (r) { setChosen(null); list.reload(); } };
  return (
    <Section title={t('sugTitle')}>
      <FilterBar><Field label={t('sugShow')}>{(id) => <select id={id} value={state} onChange={(e) => { setState(e.target.value); setChosen(null); }}>{['OPEN', 'LAPSED', 'ACCEPTED', 'DISMISSED'].map((s) => <option key={s} value={s}>{t(`sugs.${s}` as Key)}</option>)}</select>}</Field></FilterBar>
      <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('sugNone')}</p> : (
        <Table paged caption={t('sugTitle')} head={[t('sigCondition'), t('lbSpecimen'), t('sugResult'), t('lbReceivedAt'), t('actions')]}
          rows={rows.map((g) => [conditionText(g.conditionCode, lang), <Clip key="s">{g.specimenRef}</Clip>, `${codeText(g.testCode, lang)}: ${t(`lbi.${g.interpretation}` as Key)} (${t('evcVersion')} ${g.resultVersion})`, <When key="w26" at={g.receivedAt} />,
            g.signalId ? <Link key="o" className="btn small" to={paths.record('surveillanceCases', g.signalId)}>{t('sigOpen')}</Link>
              : g.state === 'OPEN' && can('surveillance.cases.ingest') ? <button key="p" className="btn small" type="button" onClick={() => pick(g)}>{t('sugHandle')}</button> : t(`sugs.${g.state}` as Key)])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {chosen && <>
        <h3>{t('sugFor', { condition: conditionText(chosen.conditionCode, lang), specimen: chosen.specimenRef })}</h3>
        <Form busy={step.busy} submitLabel={t('sugAccept')} onSubmit={() => accept(chosen)}>
          <Field label={t('sugPerson')}>{(id) => <input id={id} value={f.patientLink} onChange={(e) => setF({ ...f, patientLink: e.target.value })} required pattern={REF} />}</Field>
          <Field label={t('sugWhen')}>{(id) => <input id={id} type="datetime-local" value={f.eventTime} onChange={(e) => setF({ ...f, eventTime: e.target.value })} required />}</Field>
          <Field label={t('sugOnset')}>{(id) => <input id={id} type="date" max={localInput(new Date()).slice(0, 10)} value={f.onsetDate} onChange={(e) => setF({ ...f, onsetDate: e.target.value })} />}</Field>
        </Form>
        <Form busy={step.busy} submitLabel={t('sugDismiss')} onSubmit={() => dismiss(chosen)}>
          <Field label={t('sugWhy')} hint={t('evcWhyHint')}>{(id) => <input id={id} value={reason} onChange={(e) => setReason(e.target.value)} required pattern={CODE} />}</Field>
        </Form>
      </>}
      {step.status}
      <p className="muted">{t('sugHelp')}</p>
    </Section>
  );
}

/** Which laboratory code and result suggests which condition: proposed by one person, approved by another. */
export function LaboratoryLinkSection() {
  const { t, lang, can } = useSession();
  const list = usePagedList<LabLink>(`${S}/laboratory-links`);
  const propose = useAction(); const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ systemUri: '', testCode: '', interpretation: 'POSITIVE', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: '', basisRef: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => { const linkId = key.forContent(f); const r = await propose.run(() => api<LabLink>('POST', `${S}/laboratory-links`, { linkId, ...f })); if (r) { key.done(); list.reload(); } };
  const act = async (id: string, decision: string) => { const r = await decide.run(() => api<LabLink>('POST', `${S}/laboratory-links/${id}/decision`, { decision, approvalRef: approval })); if (r) list.reload(); };
  const mayDecide = can('surveillance.cases.policies.decide');
  return (
    <>
    <Section title={t('lnkTitle')}>
      {mayDecide && (list.data ?? []).some((k) => k.state === 'PROPOSED' || k.effective) && <Field label={t('lnkApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(rows) => (
        <Table paged caption={t('lnkTitle')} head={[t('lnkTest'), t('lnkResult'), t('lnkCondition'), t('lnkBasis'), t('status'), t('actions')]}
          rows={rows.map((k) => [<span key="t" title={k.systemUri}>{codeText(k.testCode, lang)}</span>, t(`lbi.${k.interpretation}` as Key), <span key="c" title={`${k.codeSystem} ${k.codeVersion}`}>{conditionText(k.conditionCode, lang)}</span>, <Clip key="b">{refText(k.basisRef)}</Clip>,
            <span key="s">{k.state === 'ENDED' ? t('lnkEnded') : label(STATE_LABELS, k.state, lang)} v{k.version}{k.effective ? <> <strong>{t('polInForce')}</strong></> : null}</span>,
            mayDecide && k.state === 'PROPOSED' ? <span key="a" className="row-actions"><button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(k.linkId, 'APPROVE')}>{t('lnkApprove')}</button>
              <button type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(k.linkId, 'REJECT')}>{t('lnkReject')}</button></span>
              : mayDecide && k.effective ? <button key="e" type="button" className="btn small" disabled={!approval || decide.busy} onClick={() => act(k.linkId, 'END')}>{t('lnkEnd')}</button> : ''])} />)}</Async>
      <Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
      <p className="muted">{t('lnkHelp')}</p>
    </Section>
    {can('surveillance.cases.policies.propose') && <Entry title={t('sv.newLabLink')}><Form busy={propose.busy} submitLabel={t('lnkPropose')} onSubmit={submit}>
          <Field label={t('lnkSystem')}>{(id) => <input id={id} value={f.systemUri} onChange={set('systemUri')} required placeholder="http://loinc.org" />}</Field>
          <Field label={t('lnkTest')}>{(id) => <input id={id} value={f.testCode} onChange={set('testCode')} required pattern={CODE} />}</Field>
          <Field label={t('lnkResult')}>{(id) => <select id={id} value={f.interpretation} onChange={set('interpretation')}>{['POSITIVE', 'INDETERMINATE'].map((x) => <option key={x} value={x}>{t(`lbi.${x}` as Key)}</option>)}</select>}</Field>
          <Field label={t('lnkCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required />}</Field>
          <Field label={t('lnkCodeList')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
          <Field label={t('lnkEdition')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
          <Field label={t('lnkBasis')}>{(id) => <input id={id} value={f.basisRef} onChange={set('basisRef')} required pattern={REF} />}</Field>
        </Form>{propose.status}</Entry>}
    </>
  );
}
