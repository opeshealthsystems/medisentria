import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Field, Form, Notice, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { paths, type AreaKey } from '../routes';
import { useSession } from '../session';

// One page set for every programme that runs on the shared programme engine. A programme is only a configuration here (its area, URL name and capability namespace);
// its milestones, outcomes and indicators come from the approved definition returned by the server, in both languages. Nothing clinical is written in this file.

interface Prog { area: AreaKey; slug: string; ns: string }
const HIV: Prog = { area: 'programmesHiv', slug: 'hiv', ns: 'programmes.hiv' };
const TB: Prog = { area: 'programmesTuberculosis', slug: 'tuberculosis', ns: 'programmes.tuberculosis' };

interface Code { listKind: 'MILESTONE' | 'OUTCOME'; code: string; labelEn: string; labelFr: string; requiresEvidence: boolean }
interface IndicatorDef { key: string; labelEn: string; labelFr: string; numerator: string; denominator: string; exclusions: string }
interface Definition { definitionId: string; programmeRef: string; versionLabel: string; nameEn: string; nameFr: string; sourceKind: string; sourceLabel: string; sourceActive: boolean; state: string;
  requiresEpisode: boolean; synthetic: boolean; proposedBy: string; codes: Code[]; indicators: IndicatorDef[] }
interface Event { eventId: string; kind: string; code: string; evidenceRef: string | null; occurredOn: string; reasonCode: string | null; actor: string; at: string; review: string | null }
interface FollowUp { followUpId: string; assignedTo: string; dueOn: string; reasonCode: string; done: boolean; overdue: boolean; outcomeRef: string | null }
interface Transfer { transferId: string; toActor: string; toFacilityRef: string; reasonCode: string; requestedBy: string; acknowledged: boolean; newEnrolmentId: string | null }
interface Enrolment { enrolmentId: string; patientLink: string; episodeId: string | null; definitionId: string; policyVersion: string; facilityRef: string; enrolledOn: string; sourceEvidence: string; transferredFrom: string | null;
  status: string; assignedTo: string | null; latestOutcome: string | null; outcomeAwaitingReview: boolean; milestones: string[]; events: Event[]; followUps: FollowUp[]; transfers: Transfer[] }
interface Row { enrolmentId: string; patientLink: string; status: string; assignedTo: string | null; facilityRef: string; enrolledOn: string; latestOutcome: string | null; overdueFollowUps: number; outcomeAwaitingReview: boolean }
interface Workspace { rows: Row[]; nextCursor: string | null; freshness: string; asOf: string | null; exceptions: { overdueFollowUps: number; pendingTransfers: number; outcomesAwaitingReview: number; lostToFollowUp: number }; definitionVersion: string | null }
interface Eligible { episodeId: string; conditionCode: string; patientLink: string }
interface Figure { key: string; value: number | null; status: string }
interface IndicatorFigure { key: string; labelEn: string; labelFr: string; numerator: Figure; denominator: Figure; percent: string | null; status: string }
interface Report { definitionVersion: string | null; nameEn: string | null; nameFr: string | null; from: string | null; to: string | null; asOf: string | null; freshness: string; threshold: number;
  enrolled: Figure; indicators: IndicatorFigure[]; followUp: Figure[]; flags: string[] }

const EMPTY: Workspace = { rows: [], nextCursor: null, freshness: 'NO_DATA', asOf: null, exceptions: { overdueFollowUps: 0, pendingTransfers: 0, outcomesAwaitingReview: 0, lostToFollowUp: 0 }, definitionVersion: null };
const STATUSES = ['ACTIVE', 'TRANSFER_PENDING', 'TRANSFERRED_OUT', 'LOST_TO_FOLLOW_UP', 'OUTCOME_RECORDED'];
const LOST_REASONS = ['NO_CONTACT', 'MOVED_UNKNOWN', 'DECLINED_CONTACT'];
const CORRECTION_REASONS = ['CORRECTED', 'DATA_ENTRY_ERROR'];
const FOLLOW_UP_REASONS = ['MISSED_VISIT', 'MISSED_COLLECTION', 'RESULT_FOLLOW_UP'];
const TRANSFER_REASONS = ['MOVED_AREA', 'REFERRED_SERVICE'];
const RECONCILE_REASONS = ['VERIFIED_AGAINST_REGISTER', 'WRONG_PERSON', 'EVIDENCE_MISSING'];
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const OPAQUE = '[A-Za-z0-9_.:\\-]{1,255}';
const today = () => new Date().toISOString().slice(0, 10);

const tone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'LOST_TO_FOLLOW_UP' ? 'warning' : s === 'TRANSFER_PENDING' ? 'info' : 'neutral') as 'success' | 'warning' | 'info' | 'neutral';
function Status({ state }: { state: string }) { const { lang } = useSession(); return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={tone(state)} />; }
const reasonLabel = (t: (k: Key) => string, code: string) => t(`pgr.${code}` as Key);

/** The approved definition in force, or null when none is approved (a missing definition is a state, not an error). */
function loadDefinition(prog: Prog): Promise<{ def: Definition | null }> {
  return api<Definition>('GET', `/programmes/${prog.slug}/definition`).then((def) => ({ def })).catch((e) => (e instanceof ApiError && e.status === 404 ? { def: null } : Promise.reject(e)));
}
function codeLabel(def: Definition | null, kind: string, code: string, lang: 'en' | 'fr'): string {
  const hit = def?.codes.find((c) => c.listKind === kind && c.code === code);
  return hit ? (lang === 'fr' ? hit.labelFr : hit.labelEn) : code.replaceAll('_', ' ').toLowerCase();
}
const query = (o: Record<string, string>) => { const p = new URLSearchParams(); for (const [k, v] of Object.entries(o)) if (v) p.set(k, v); const s = p.toString(); return s ? `?${s}` : ''; };

// ---------------------------------------------------------------- workspace
function ProgrammeWorkspace({ prog }: { prog: Prog }) {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const base = `/programmes/${prog.slug}`;
  const canRead = can(`${prog.ns}.read`), canEnrol = can(`${prog.ns}.enrol`);
  const [f, setF] = useState({ status: '', search: '', from: '', to: '' });
  const [applied, setApplied] = useState(f);
  const ws = useLoad(() => (canRead ? api<Workspace>('GET', `${base}/records${query(applied)}`) : Promise.resolve(EMPTY)), [applied, canRead]);
  const [more, setMore] = useState<Row[]>([]);
  const [next, setNext] = useState<string | null>(null);
  useEffect(() => { if (ws.data) { setMore([]); setNext(ws.data.nextCursor); } }, [ws.data]);
  const loadMore = useAction();
  const fetchMore = async () => {
    const r = await loadMore.run(() => api<Workspace>('GET', `${base}/records${query({ ...applied, cursor: next ?? '' })}`));
    if (r) { setMore((m) => [...m, ...r.rows]); setNext(r.nextCursor); }
  };
  const defBox = useLoad(() => (canRead || canEnrol ? loadDefinition(prog) : Promise.resolve({ def: null as Definition | null })), [canRead, canEnrol]);
  return (
    <Page areaKey={prog.area} kind="workspace" title={t(`nav.${prog.area}` as Key)} description={t(`desc.${prog.area}` as Key)}>
      <Notice kind="info">{t('pgRefNote')}</Notice>
      {!canRead && <Notice kind="info">{t('pgNoIdentifiable')} {can(`${prog.ns}.report.read`) && <Link to={paths.reports(prog.area)}>{t('viewReports')}</Link>}</Notice>}
      {canRead && (<>
        <Async load={defBox}>{({ def }) => (
          <Section title={t('pgPolicy')}>
            {def ? (
              <dl className="facts">
                <dt>{t('pgVersion')}</dt><dd>{def.versionLabel}{def.synthetic ? ` · ${t('pgSyntheticTag')}` : ''}</dd>
                <dt>{t('pgDefSource')}</dt><dd>{def.sourceLabel}</dd>
              </dl>) : <Notice kind="info">{t('pgNoDefinition')}</Notice>}
            {def?.synthetic && <p className="muted">{t('pgSynthetic')}</p>}
          </Section>)}</Async>
        <Async load={ws}>{(w) => (
          <Section title={t('pgAttention')}>
            <dl className="facts">
              <dt>{t('pgOverdue')}</dt><dd>{w.exceptions.overdueFollowUps}</dd>
              <dt>{t('pgPendingTransfers')}</dt><dd>{w.exceptions.pendingTransfers}</dd>
              <dt>{t('pgAwaitingReview')}</dt><dd>{w.exceptions.outcomesAwaitingReview}</dd>
              <dt>{t('pgLost')}</dt><dd>{w.exceptions.lostToFollowUp}</dd>
              <dt>{t('pgFreshness')}</dt><dd>{w.asOf ? when(w.asOf, lang) : t('repNoData')}</dd>
            </dl>
          </Section>)}</Async>
      </>)}
      {canEnrol && <EnrolSection prog={prog} defBox={defBox} onDone={(id) => nav(paths.record(prog.area, id))} />}
      {canRead && (
        <Section title={t('pgList')}>
          <Form busy={false} submitLabel={t('pgApply')} onSubmit={() => setApplied(f)}>
            <Field label={t('status')}>{(id) => (
              <select id={id} value={f.status} onChange={(e) => setF({ ...f, status: e.target.value })}>
                <option value="">{t('pgAnyStatus')}</option>{STATUSES.map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}
              </select>)}</Field>
            <Field label={t('pgSearch')}>{(id) => <input id={id} value={f.search} maxLength={100} onChange={(e) => setF({ ...f, search: e.target.value })} />}</Field>
            <Field label={t('pgFrom')}>{(id) => <input id={id} type="date" value={f.from} onChange={(e) => setF({ ...f, from: e.target.value })} />}</Field>
            <Field label={t('pgTo')}>{(id) => <input id={id} type="date" value={f.to} onChange={(e) => setF({ ...f, to: e.target.value })} />}</Field>
          </Form>
          <Async load={ws}>{(w) => (
            <>
              <Table caption={t('pgList')} head={[t('pgPersonCol'), t('status'), t('pgAssigned'), t('pgFacilityCol'), t('pgOutcome'), t('pgOverdueCol'), t('actions')]}
                rows={[...w.rows, ...more].map((r) => [r.patientLink, <Status key="s" state={r.status} />, r.assignedTo ?? t('pgNotAssigned'), r.facilityRef,
                  r.latestOutcome ? codeLabel(defBox.data?.def ?? null, 'OUTCOME', r.latestOutcome, lang) : t('pgNoOutcome'), String(r.overdueFollowUps),
                  <Link key="o" className="btn small" to={paths.record(prog.area, r.enrolmentId)}>{t('openRecord')}</Link>])} />
              {next && <button className="btn" onClick={fetchMore} disabled={loadMore.busy}>{t('pgMore')}</button>}
              {loadMore.status}
            </>)}</Async>
        </Section>
      )}
      {(canRead || can(`${prog.ns}.definitions.propose`) || can(`${prog.ns}.definitions.decide`)) && <DefinitionsSection prog={prog} />}
    </Page>
  );
}

interface EnrolForm { patientLink: string; episodeId: string; facilityRef: string; enrolledOn: string; sourceEvidence: string }

function EnrolSection({ prog, defBox, onDone }: { prog: Prog; defBox: ReturnType<typeof useLoad<{ def: Definition | null }>>; onDone: (id: string) => void }) {
  const { t } = useSession();
  const base = `/programmes/${prog.slug}`;
  const act = useAction();
  const key = useRequestKey();
  const [f, setF] = useState<EnrolForm>({ patientLink: '', episodeId: '', facilityRef: '', enrolledOn: today(), sourceEvidence: '' });
  const eligible = useLoad(() => (defBox.data?.def?.requiresEpisode ? api<Eligible[]>('GET', `${base}/eligible-episodes`) : Promise.resolve([] as Eligible[])), [defBox.data]);
  const def = defBox.data?.def ?? null;
  const submit = async () => {
    const enrolmentId = key.forContent(f);
    const v = await act.run(() => api<Enrolment>('POST', `${base}/records`, { enrolmentId, patientLink: def?.requiresEpisode ? null : f.patientLink, episodeId: def?.requiresEpisode ? f.episodeId : null,
      facilityRef: f.facilityRef, enrolledOn: f.enrolledOn, sourceEvidence: f.sourceEvidence }));
    if (v) { key.done(); onDone(v.enrolmentId); }
  };
  if (!def) return null;
  return (
    <Section title={t('pgEnrolTitle')}>
      {def.requiresEpisode ? (
        <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('pgNoEligible')}</p> : (
          <Form busy={act.busy} submitLabel={t('pgEnrol')} onSubmit={submit}>
            <Field label={t('pgEpisode')}>{(id) => (
              <select id={id} value={f.episodeId} onChange={(e) => setF({ ...f, episodeId: e.target.value })} required>
                <option value="">—</option>{rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{e.patientLink}</option>)}
              </select>)}</Field>
            <EnrolFields f={f} setF={setF} />
          </Form>)}</Async>
      ) : (
        <Form busy={act.busy} submitLabel={t('pgEnrol')} onSubmit={submit}>
          <Field label={t('pgPerson')} hint={t('pgPersonHint')}>{(id) => <input id={id} value={f.patientLink} onChange={(e) => setF({ ...f, patientLink: e.target.value })} required pattern={OPAQUE} />}</Field>
          <EnrolFields f={f} setF={setF} />
        </Form>
      )}
      {act.status}
    </Section>
  );
}

function EnrolFields({ f, setF: set }: { f: EnrolForm; setF: (v: EnrolForm) => void }) {
  const { t } = useSession();
  return (<>
    <Field label={t('pgFacility')}>{(id) => <input id={id} value={f.facilityRef} onChange={(e) => set({ ...f, facilityRef: e.target.value })} required pattern={REF} />}</Field>
    <Field label={t('pgEnrolledOn')}>{(id) => <input id={id} type="date" max={today()} value={f.enrolledOn} onChange={(e) => set({ ...f, enrolledOn: e.target.value })} required />}</Field>
    <Field label={t('pgSourceEvidence')}>{(id) => <input id={id} value={f.sourceEvidence} onChange={(e) => set({ ...f, sourceEvidence: e.target.value })} required pattern={REF} />}</Field>
  </>);
}

function DefinitionsSection({ prog }: { prog: Prog }) {
  const { t, can } = useSession();
  const base = `/programmes/${prog.slug}`;
  const defs = useLoad(() => api<Definition[]>('GET', `${base}/definitions`).catch((e) => (e instanceof ApiError && e.status === 403 ? [] : Promise.reject(e))));
  const decide = useAction();
  const [approval, setApproval] = useState('');
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Definition>('POST', `${base}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (r) defs.reload(); };
  return (
    <Section title={t('pgDefs')}>
      <p className="muted">{t('pgDefHelp')}</p>
      {can(`${prog.ns}.definitions.decide`) && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REF} />}</Field>}
      <Async load={defs}>{(rows) => (
        <Table caption={t('pgDefs')} head={[t('pgVersion'), t('pgDefSource'), t('pgDefCodes'), t('status'), t('actions')]}
          rows={rows.map((d) => [`${d.versionLabel}${d.synthetic ? ` · ${t('pgSyntheticTag')}` : ''}`, d.sourceLabel,
            `${d.codes.filter((c) => c.listKind === 'MILESTONE').length} / ${d.codes.filter((c) => c.listKind === 'OUTCOME').length}`, <Status key="s" state={d.state} />,
            d.state === 'PROPOSED' && can(`${prog.ns}.definitions.decide`)
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(d.definitionId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async>
      {decide.status}
    </Section>
  );
}

// ---------------------------------------------------------------- record
function ProgrammeRecord({ prog, id }: { prog: Prog; id?: string }) {
  const { t, lang, can, subject } = useSession();
  const nav = useNavigate();
  const base = `/programmes/${prog.slug}`;
  const rec = useLoad(() => api<Enrolment>('GET', `${base}/records/${encodeURIComponent(id ?? '')}`), [id]);
  const defBox = useLoad(() => loadDefinition(prog));
  const [current, setCurrent] = useState<Enrolment | null>(null);
  const v = current ?? rec.data;
  const def = defBox.data?.def ?? null;
  const at = `${base}/records/${encodeURIComponent(id ?? '')}`;
  return (
    <Page areaKey={prog.area} kind="record" title={t('recordTitle', { area: t(`nav.${prog.area}` as Key) })}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={t('pgFacts')}>
          <dl className="facts">
            <dt>{t('pgPersonCol')}</dt><dd>{v.patientLink}</dd>
            <dt>{t('status')}</dt><dd><Status state={v.status} /></dd>
            <dt>{t('pgPolicy')}</dt><dd>{v.policyVersion}</dd>
            <dt>{t('pgFacilityCol')}</dt><dd>{v.facilityRef}</dd>
            <dt>{t('pgEnrolledOn')}</dt><dd>{v.enrolledOn}</dd>
            <dt>{t('pgSourceEvidence')}</dt><dd>{v.sourceEvidence}</dd>
            <dt>{t('pgAssigned')}</dt><dd>{v.assignedTo ?? t('pgNotAssigned')}</dd>
            <dt>{t('pgOutcome')}</dt><dd>{v.latestOutcome ? codeLabel(def, 'OUTCOME', v.latestOutcome, lang) : t('pgNoOutcome')}</dd>
            {v.transferredFrom && <><dt>{t('pgTransfers')}</dt><dd><Link to={paths.record(prog.area, v.transferredFrom)}>{t('pgContinues')}</Link></dd></>}
          </dl>
          <p className="muted">{t('pgNoDose')}</p>
        </Section>
        <Timeline v={v} def={def} />
        {can(`${prog.ns}.record`) && v.status !== 'TRANSFERRED_OUT' && <RecordEvent at={at} v={v} def={def} onDone={setCurrent} />}
        {can(`${prog.ns}.reconcile`) && <Reconcile at={at} v={v} subject={subject} onDone={setCurrent} />}
        {can(`${prog.ns}.assign`) && v.status !== 'TRANSFERRED_OUT' && <AssignClinician at={at} onDone={setCurrent} />}
        <FollowUps at={at} v={v} canAssign={can(`${prog.ns}.assign`)} canRecord={can(`${prog.ns}.record`)} onDone={setCurrent} />
        <Transfers at={at} v={v} subject={subject} canTransfer={can(`${prog.ns}.transfer`)} onDone={setCurrent} onAcknowledged={(x) => nav(paths.record(prog.area, x.enrolmentId))} />
      </>)}
    </Page>
  );
}

function Timeline({ v, def }: { v: Enrolment; def: Definition | null }) {
  const { t, lang } = useSession();
  const kindText = (k: string) => (k === 'MILESTONE' ? t('pgKindMilestone') : k === 'OUTCOME' ? t('pgKindOutcome') : t('pgKindLost'));
  return (
    <Section title={t('pgTimeline')}>
      {v.events.length === 0 ? <p className="muted">{t('pgNoEvents')}</p> : (
        <Table caption={t('pgTimeline')} head={[t('pgKind'), t('pgCode'), t('pgEvidence'), t('pgDate'), t('pgBy'), t('pgReview')]}
          rows={v.events.map((e) => [kindText(e.kind), e.kind === 'LOST_TO_FOLLOW_UP' ? (e.reasonCode ? reasonLabel(t, e.reasonCode) : '') : codeLabel(def, e.kind, e.code, lang),
            e.evidenceRef ?? '—', e.occurredOn, e.actor, e.kind === 'OUTCOME' ? (e.review ? label(STATE_LABELS, e.review, lang) : t('pgNotReviewed')) : '—'])} />)}
    </Section>
  );
}

function RecordEvent({ at, v, def, onDone }: { at: string; v: Enrolment; def: Definition | null; onDone: (v: Enrolment) => void }) {
  const { t, lang } = useSession();
  const act = useAction();
  const key = useRequestKey();
  const kinds = v.status === 'OUTCOME_RECORDED' ? ['OUTCOME'] : v.status === 'TRANSFER_PENDING' ? ['MILESTONE'] : v.status === 'LOST_TO_FOLLOW_UP' ? ['MILESTONE', 'OUTCOME'] : ['MILESTONE', 'OUTCOME', 'LOST_TO_FOLLOW_UP'];
  const [f, setF] = useState({ kind: kinds[0], code: '', evidenceRef: '', occurredOn: today(), reasonCode: '' });
  const kind = kinds.includes(f.kind) ? f.kind : kinds[0];
  const codes = (def?.codes ?? []).filter((c) => c.listKind === kind);
  const hasOutcome = v.events.some((e) => e.kind === 'OUTCOME');
  const reasons = kind === 'LOST_TO_FOLLOW_UP' ? LOST_REASONS : kind === 'OUTCOME' && hasOutcome ? CORRECTION_REASONS : null;
  const submit = async () => {
    const eventId = key.forContent({ ...f, kind });
    const x = await act.run(() => api<Enrolment>('POST', `${at}/events`, { eventId, kind, code: kind === 'LOST_TO_FOLLOW_UP' ? null : f.code, evidenceRef: f.evidenceRef || null, occurredOn: f.occurredOn, reasonCode: reasons ? f.reasonCode : null }));
    if (x) { key.done(); onDone(x); setF({ ...f, code: '', evidenceRef: '', reasonCode: '' }); }
  };
  const kindText = (k: string) => (k === 'MILESTONE' ? t('pgKindMilestone') : k === 'OUTCOME' ? t('pgKindOutcome') : t('pgKindLost'));
  return (
    <Section title={t('pgRecordTitle')}>
      <Form busy={act.busy} submitLabel={t('pgRecord')} onSubmit={submit}>
        <Field label={t('pgKind')}>{(id) => <select id={id} value={kind} onChange={(e) => setF({ ...f, kind: e.target.value, code: '', reasonCode: '' })}>{kinds.map((k) => <option key={k} value={k}>{kindText(k)}</option>)}</select>}</Field>
        {kind !== 'LOST_TO_FOLLOW_UP' && (
          <Field label={t('pgCode')}>{(id) => (
            <select id={id} value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} required>
              <option value="">—</option>{codes.map((c) => <option key={c.code} value={c.code}>{lang === 'fr' ? c.labelFr : c.labelEn}</option>)}
            </select>)}</Field>)}
        <Field label={t('pgEvidence')}>{(id) => <input id={id} value={f.evidenceRef} onChange={(e) => setF({ ...f, evidenceRef: e.target.value })} pattern={REF} required={kind !== 'MILESTONE' || (codes.find((c) => c.code === f.code)?.requiresEvidence ?? true)} />}</Field>
        <Field label={t('pgDate')}>{(id) => <input id={id} type="date" max={today()} value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
        {reasons && (
          <Field label={t('pgReason')}>{(id) => (
            <select id={id} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })} required>
              <option value="">—</option>{reasons.map((r) => <option key={r} value={r}>{reasonLabel(t, r)}</option>)}
            </select>)}</Field>)}
      </Form>
      {act.status}
    </Section>
  );
}

function Reconcile({ at, v, subject, onDone }: { at: string; v: Enrolment; subject: string | null; onDone: (v: Enrolment) => void }) {
  const { t } = useSession();
  const act = useAction();
  const key = useRequestKey();
  const [reason, setReason] = useState('');
  const outcomes = v.events.filter((e) => e.kind === 'OUTCOME');
  const last = outcomes[outcomes.length - 1];
  if (!last || last.review || last.actor === subject) return null;
  const go = async (decision: 'CONFIRMED' | 'DISPUTED') => {
    const reconciliationId = key.forContent({ decision, reason, e: last.eventId });
    const x = await act.run(() => api<Enrolment>('POST', `${at}/reconciliation`, { reconciliationId, eventId: last.eventId, decision, reasonCode: reason }));
    if (x) { key.done(); onDone(x); }
  };
  return (
    <Section title={t('pgReconcile')}>
      <p className="muted">{t('pgReconcileNote')}</p>
      <Field label={t('pgReason')}>{(id) => (
        <select id={id} value={reason} onChange={(e) => setReason(e.target.value)}>
          <option value="">—</option>{RECONCILE_REASONS.map((r) => <option key={r} value={r}>{reasonLabel(t, r)}</option>)}
        </select>)}</Field>
      <span className="row-actions">
        <button className="btn" disabled={!reason || act.busy} onClick={() => go('CONFIRMED')}>{t('pgConfirm')}</button>
        <button className="btn" disabled={!reason || act.busy} onClick={() => go('DISPUTED')}>{t('pgDispute')}</button>
      </span>
      {act.status}
    </Section>
  );
}

function AssignClinician({ at, onDone }: { at: string; onDone: (v: Enrolment) => void }) {
  const { t } = useSession();
  const act = useAction();
  const key = useRequestKey();
  const [clinician, setClinician] = useState('');
  const submit = async () => {
    const assignmentId = key.forContent({ clinician });
    const x = await act.run(() => api<Enrolment>('POST', `${at}/assignment`, { assignmentId, clinician }));
    if (x) { key.done(); onDone(x); setClinician(''); }
  };
  return (
    <Section title={t('pgAssignTitle')}>
      <Form busy={act.busy} submitLabel={t('pgAssign')} onSubmit={submit}>
        <Field label={t('pgClinician')}>{(id) => <input id={id} value={clinician} onChange={(e) => setClinician(e.target.value)} required pattern={OPAQUE} />}</Field>
      </Form>
      {act.status}
    </Section>
  );
}

function FollowUps({ at, v, canAssign, canRecord, onDone }: { at: string; v: Enrolment; canAssign: boolean; canRecord: boolean; onDone: (v: Enrolment) => void }) {
  const { t } = useSession();
  const assign = useAction();
  const done = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ assignedTo: '', dueOn: today(), reasonCode: FOLLOW_UP_REASONS[0] });
  const [ref, setRef] = useState<Record<string, string>>({});
  const submit = async () => {
    const followUpId = key.forContent(f);
    const x = await assign.run(() => api<Enrolment>('POST', `${at}/follow-ups`, { followUpId, ...f }));
    if (x) { key.done(); onDone(x); }
  };
  const complete = async (id: string) => { const x = await done.run(() => api<Enrolment>('POST', `${at}/follow-ups/${id}/done`, { outcomeRef: ref[id] ?? '' })); if (x) onDone(x); };
  const open = v.status === 'ACTIVE' || v.status === 'LOST_TO_FOLLOW_UP';
  return (
    <Section title={t('pgFollowUps')}>
      {v.followUps.length === 0 ? <p className="muted">{t('pgNoEvents')}</p> : (
        <Table caption={t('pgFollowUps')} head={[t('pgAssignee'), t('pgDue'), t('pgReason'), t('status'), t('actions')]}
          rows={v.followUps.map((x) => [x.assignedTo, x.dueOn, reasonLabel(t, x.reasonCode), x.done ? t('pgDone') : x.overdue ? t('pgOverdueLbl') : t('pgOpenLbl'),
            !x.done && canRecord ? (
              <span key="a" className="row-actions">
                <input aria-label={t('pgOutcomeRef')} placeholder={t('pgOutcomeRef')} value={ref[x.followUpId] ?? ''} pattern={REF} onChange={(e) => setRef({ ...ref, [x.followUpId]: e.target.value })} />
                <button className="btn small" disabled={!(ref[x.followUpId] ?? '') || done.busy} onClick={() => complete(x.followUpId)}>{t('pgFollowUpDone')}</button>
              </span>) : ''])} />)}
      {done.status}
      {canAssign && open && (
        <Form busy={assign.busy} submitLabel={t('pgFollowUpAssign')} onSubmit={submit}>
          <Field label={t('pgAssignee')}>{(id) => <input id={id} value={f.assignedTo} onChange={(e) => setF({ ...f, assignedTo: e.target.value })} required pattern={OPAQUE} />}</Field>
          <Field label={t('pgDue')}>{(id) => <input id={id} type="date" value={f.dueOn} onChange={(e) => setF({ ...f, dueOn: e.target.value })} required />}</Field>
          <Field label={t('pgReason')}>{(id) => <select id={id} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })}>{FOLLOW_UP_REASONS.map((r) => <option key={r} value={r}>{reasonLabel(t, r)}</option>)}</select>}</Field>
        </Form>)}
      {assign.status}
    </Section>
  );
}

function Transfers({ at, v, subject, canTransfer, onDone, onAcknowledged }: { at: string; v: Enrolment; subject: string | null; canTransfer: boolean; onDone: (v: Enrolment) => void; onAcknowledged: (v: Enrolment) => void }) {
  const { t } = useSession();
  const req = useAction();
  const ack = useAction();
  const key = useRequestKey();
  const ackKey = useRequestKey();
  const [f, setF] = useState({ toActor: '', toFacilityRef: '', reasonCode: TRANSFER_REASONS[0] });
  const submit = async () => {
    const transferId = key.forContent(f);
    const x = await req.run(() => api<Enrolment>('POST', `${at}/transfers`, { transferId, ...f }));
    if (x) { key.done(); onDone(x); }
  };
  const acknowledge = async (tr: Transfer) => {
    const newEnrolmentId = ackKey.forContent(tr.transferId);
    const x = await ack.run(() => api<Enrolment>('POST', `${at}/transfers/${tr.transferId}/acknowledge`, { newEnrolmentId }));
    if (x) { ackKey.done(); onAcknowledged(x); }
  };
  if (v.transfers.length === 0 && !(canTransfer && v.status === 'ACTIVE')) return null;
  return (
    <Section title={t('pgTransfers')}>
      <p className="muted">{t('pgTransferNote')}</p>
      {v.transfers.length > 0 && (
        <Table caption={t('pgTransfers')} head={[t('pgTransferTo'), t('pgTransferFacility'), t('pgReason'), t('status'), t('actions')]}
          rows={v.transfers.map((x) => [x.toActor, x.toFacilityRef, reasonLabel(t, x.reasonCode), x.acknowledged ? t('pgAcknowledged') : t('pgAwaiting'),
            !x.acknowledged && x.toActor === subject ? <button key="a" className="btn small" disabled={ack.busy} onClick={() => acknowledge(x)}>{t('pgAcknowledge')}</button> : ''])} />)}
      {ack.status}
      {canTransfer && v.status === 'ACTIVE' && (
        <Form busy={req.busy} submitLabel={t('pgTransferRequest')} onSubmit={submit}>
          <Field label={t('pgTransferTo')}>{(id) => <input id={id} value={f.toActor} onChange={(e) => setF({ ...f, toActor: e.target.value })} required pattern={OPAQUE} />}</Field>
          <Field label={t('pgTransferFacility')}>{(id) => <input id={id} value={f.toFacilityRef} onChange={(e) => setF({ ...f, toFacilityRef: e.target.value })} required pattern={REF} />}</Field>
          <Field label={t('pgReason')}>{(id) => <select id={id} value={f.reasonCode} onChange={(e) => setF({ ...f, reasonCode: e.target.value })}>{TRANSFER_REASONS.map((r) => <option key={r} value={r}>{reasonLabel(t, r)}</option>)}</select>}</Field>
        </Form>)}
      {req.status}
    </Section>
  );
}

// ---------------------------------------------------------------- reports
function ProgrammeReports({ prog }: { prog: Prog }) {
  const { t, lang } = useSession();
  const [f, setF] = useState({ from: '', to: '' });
  const [applied, setApplied] = useState(f);
  const report = useLoad(() => api<Report>('GET', `/programmes/${prog.slug}/report${query(applied)}`), [applied]);
  const figure = (x: Figure) => (x.status === 'OK' && x.value !== null ? String(x.value) : x.status === 'NOT_CONFIGURED' ? t('pgNotConfigured') : t('pgSuppressed'));
  return (
    <Page areaKey={prog.area} kind="reports" title={t('reportsTitle', { area: t(`nav.${prog.area}` as Key) })}>
      <Notice kind="info">{t('pgRepNote', { n: 5 })}</Notice>
      <Form busy={false} submitLabel={t('pgApply')} onSubmit={() => setApplied(f)}>
        <Field label={t('pgFrom')}>{(id) => <input id={id} type="date" value={f.from} onChange={(e) => setF({ ...f, from: e.target.value })} />}</Field>
        <Field label={t('pgTo')}>{(id) => <input id={id} type="date" value={f.to} onChange={(e) => setF({ ...f, to: e.target.value })} />}</Field>
      </Form>
      <Async load={report}>{(r) => (
        <>
          {r.flags.map((x) => <Notice key={x} kind="info">{t(`pgFlag.${x}` as Key)}</Notice>)}
          <Section title={t('pgRepTitle')}>
            <dl className="facts">
              <dt>{t('pgVersion')}</dt><dd>{r.definitionVersion ?? t('repNoData')}</dd>
              <dt>{t('pgFreshness')}</dt><dd>{r.freshness}{r.asOf ? ` · ${t('pgLatest')}: ${when(r.asOf, lang)}` : ''}</dd>
              <dt>{t('pgPeriod')}</dt><dd>{r.from ?? '…'} – {r.to ?? '…'}</dd>
              <dt>{t('pgFig.enrolled')}</dt><dd>{figure(r.enrolled)}</dd>
            </dl>
            <Table caption={t('pgRepTitle')} head={[t('pgIndicator'), t('pgNumerator'), t('pgDenominator'), t('pgPercent')]}
              rows={r.indicators.map((x) => [lang === 'fr' ? x.labelFr : x.labelEn, figure(x.numerator), figure(x.denominator),
                x.status === 'OK' ? `${x.percent} %` : x.status === 'NO_DENOMINATOR' ? t('pgNoDenominator') : t('pgSuppressed')])} />
          </Section>
          <Section title={t('pgOtherFigures')}>
            <Table caption={t('pgOtherFigures')} head={[t('what'), '#']} rows={r.followUp.map((x) => [t(`pgFig.${x.key}` as Key), figure(x)])} />
          </Section>
        </>)}</Async>
    </Page>
  );
}

export const HivWorkspace = () => <ProgrammeWorkspace prog={HIV} />;
export const HivRecordPage = ({ id }: { id?: string }) => <ProgrammeRecord key={id} prog={HIV} id={id} />;
export const HivReports = () => <ProgrammeReports prog={HIV} />;
export const TbWorkspace = () => <ProgrammeWorkspace prog={TB} />;
export const TbRecordPage = ({ id }: { id?: string }) => <ProgrammeRecord key={id} prog={TB} id={id} />;
export const TbReports = () => <ProgrammeReports prog={TB} />;
