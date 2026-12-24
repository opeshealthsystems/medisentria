import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { AreaStrip, BarList, Charts, Entry, Facts, useAreaReport } from '../components/AreaBoard';
import { conditionText, dayText, refText, today } from '../format';

interface Fixture { fixtureId: string; label: string; codeSystem: string; codeVersion: string; conditionCode: string; hoursToNotify: number | null; expectMatch: boolean; expectOnTime: boolean | null; passed: boolean | null }
interface RunSummary { runId: string; total: number; failed: number; passed: boolean; at: string }
interface Ev { state: string; actor: string; approvalRef: string | null; effectiveFrom: string | null; effectiveTo: string | null; at: string }
interface Pack {
  packId: string; programmeRef: string; versionLabel: string; environment: string; state: string; casePolicyId: string; diseaseCode: string; codeSystem: string; codeVersion: string; notifyWithinHours: number;
  workflowDefId: string; workflowKey: string; workflowVersion: number; formId: string | null; formKey: string | null; formVersion: number | null; valueSetReleaseId: string | null; valueSetSystem: string | null; valueSetVersion: string | null;
  reportPolicyRef: string; authoredBy: string; clinicalSigner: string | null; authorityApprover: string | null; approvalRef: string | null; effectiveFrom: string | null; effectiveTo: string | null;
  run: RunSummary | null; fixtures: Fixture[]; history: Ev[];
}
interface RefItem { id: string; label: string }
interface Refs { policies: RefItem[]; workflows: RefItem[]; forms: RefItem[]; valueSets: RefItem[] }
interface ActiveAt { programmeRef: string; date: string; pack: Pack | null }
interface Rep {
  packs: number; byState: Record<string, number>; fixtureRuns: number; failedFixtureRuns: number;
  active: { programmeRef: string; packId: string; versionLabel: string; environment: string; effectiveFrom: string }[];
  approvals: { packId: string; programmeRef: string; versionLabel: string; clinicalSigner: string; authorityApprover: string | null; approvalRef: string | null }[];
}

const P = '/reports/programme-definitions';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'RETIRED' ? 'neutral' : s === 'DRAFT' ? 'info' : 'warning') as 'success' | 'neutral' | 'info' | 'warning';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pks.${s}` as Key)} tone={sTone(s)} />; }
/** "yellow-fever" as "Yellow fever", "hiv" as "HIV". */
const programme = (ref: string) => (/^[a-z][a-z-]*$/.test(ref) ? ref.length <= 3 ? ref.toUpperCase() : ref[0].toUpperCase() + ref.slice(1).replaceAll('-', ' ') : ref);
const yn = (v: boolean | null, t: (k: Key) => string) => (v === null ? '—' : v ? t('pkYes') : t('pkNo'));

const STEPS = ['DRAFT', 'FIXTURES_PASSED', 'CLINICALLY_SIGNED', 'AUTHORITY_APPROVED', 'ACTIVE', 'RETIRED'] as const;
/** Where the definitions stand on their way to being in force, and what is in force now. */
function PackCharts({ x }: { x: Rep }) {
  const { t, lang } = useSession();
  return (
    <Charts>
      <BarList title={t('vizPackSteps')} bars={STEPS.map((s) => ({ key: s, label: t(`pks.${s}` as Key), value: x.byState?.[s] ?? 0, tone: s === 'ACTIVE' ? 'good' as const : s === 'RETIRED' ? undefined : 'wait' as const }))} />
      <figure className="bars"><figcaption>{t('pkActiveHdr')}</figcaption>{(x.active ?? []).length === 0 ? <p className="muted">{t('pkNone')}</p> : <ul>{x.active.slice(0, 8).map((a) => <li key={a.packId}><span className="bars-label"><Link to={paths.record('reportsProgrammeDefinitions', a.packId)}>{programme(a.programmeRef)} {a.versionLabel}</Link></span><span className="bars-word">{dayText(a.effectiveFrom, lang)}</span></li>)}</ul>}</figure>
    </Charts>
  );
}

export function PacksWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const packs = usePagedList<Pack>(P, 25);
  const report = useAreaReport<Rep>('reportsProgrammeDefinitions');
  const refs = useLoad(() => (can('reports.programme-definitions.draft') ? api<Refs>('GET', `${P}/references`) : Promise.resolve(null as Refs | null)));
  const draft = useAction(); const look = useAction();
  const [f, setF] = useState({ programmeRef: '', versionLabel: '', environment: 'SYNTHETIC', casePolicyId: '', workflowDefId: '', formId: '', valueSetReleaseId: '', reportPolicyRef: '', fixtures: '' });
  const [q, setQ] = useState({ programmeRef: '', date: today() });
  const [found, setFound] = useState<ActiveAt | null>(null);
  const doDraft = async () => {
    const fixtures = parseLines(f.fixtures).map(([fixtureId, label, codeSystem, codeVersion, conditionCode, hours, match, onTime]) => ({
      fixtureId, label, codeSystem, codeVersion, conditionCode, hoursToNotify: hours ? Number(hours) : null, expectMatch: (match ?? '').toLowerCase() === 'yes', expectOnTime: onTime ? onTime.toLowerCase() === 'yes' : null }));
    const packId = key.forContent(f);
    const v = await draft.run(() => api<Pack>('POST', P, { packId, programmeRef: f.programmeRef, versionLabel: f.versionLabel, environment: f.environment, casePolicyId: f.casePolicyId, workflowDefId: f.workflowDefId,
      formId: f.formId || null, valueSetReleaseId: f.valueSetReleaseId || null, reportPolicyRef: f.reportPolicyRef, fixtures }));
    if (v) { key.done(); nav(paths.record('reportsProgrammeDefinitions', v.packId)); }
  };
  const doLook = async () => { setFound(null); const r = await look.run(() => api<ActiveAt>('GET', `${P}/active?programmeRef=${encodeURIComponent(q.programmeRef)}&date=${encodeURIComponent(q.date)}`)); if (r) setFound(r); };
  const opts = (xs: RefItem[] | undefined) => (xs ?? []).map((x) => <option key={x.id} value={x.id}>{x.label}</option>);
  return (
    <Page areaKey="reportsProgrammeDefinitions" kind="workspace" title={t('nav.reportsProgrammeDefinitions')} description={t('desc.reportsProgrammeDefinitions')}>
      <AreaStrip areaKey="reportsProgrammeDefinitions" report={report} />
      {report.data && !report.error && <PackCharts x={report.data} />}
      <Section title={t('pkPacks')}>
        <Async load={packs}>{(rows) => rows.length === 0 ? <p className="muted">{t('pkNone')}</p> : (
          <Table paged caption={t('pkPacks')} head={[t('pkProgramme'), t('pkVersion'), t('pkEnv'), t('status'), t('pkInForceFrom'), t('actions')]}
            rows={rows.map((x) => [<strong key="p">{programme(x.programmeRef)}</strong>, x.versionLabel, t(`pke.${x.environment}` as Key), <State key="s" s={x.state} />, dayText(x.effectiveFrom, lang), <Link key={x.packId} className="btn small" to={paths.record('reportsProgrammeDefinitions', x.packId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={packs} count={packs.data?.length ?? 0} />
      </Section>
      <Section title={t('pkAtDate')}>
        <p className="muted">{t('pkKeeps')}</p>
        <Form busy={look.busy} submitLabel={t('pkLookup')} onSubmit={doLook}>
          <Field label={t('pkProgramme')}>{(id) => <input id={id} value={q.programmeRef} onChange={(e) => setQ({ ...q, programmeRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
          <Field label={t('pkDate')}>{(id) => <input id={id} type="date" value={q.date} onChange={(e) => setQ({ ...q, date: e.target.value })} required />}</Field>
        </Form>{look.status}
        {found && <Notice kind="info" role="status">{found.pack ? t('pkInForce', { programme: found.pack.programmeRef, version: found.pack.versionLabel, date: found.date }) : t('pkNoPack')}</Notice>}
      </Section>
      {can('reports.programme-definitions.draft') && (
        <Entry title={t('pkDraft')}>
          <Async load={refs}>{(r) => (
            <Form busy={draft.busy} submitLabel={t('pkDraftDo')} onSubmit={doDraft}>
              <Field label={t('pkProgramme')}>{(id) => <input id={id} value={f.programmeRef} onChange={(e) => setF({ ...f, programmeRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('pkVersion')}>{(id) => <input id={id} value={f.versionLabel} onChange={(e) => setF({ ...f, versionLabel: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <Field label={t('pkEnv')}>{(id) => <select id={id} value={f.environment} onChange={(e) => setF({ ...f, environment: e.target.value })}><option value="SYNTHETIC">{t('pke.SYNTHETIC')}</option><option value="PRODUCTION">{t('pke.PRODUCTION')}</option></select>}</Field>
              <Field label={t('pkPolicy')}>{(id) => <select id={id} value={f.casePolicyId} onChange={(e) => setF({ ...f, casePolicyId: e.target.value })} required><option value="">—</option>{opts(r?.policies)}</select>}</Field>
              <Field label={t('pkWorkflow')}>{(id) => <select id={id} value={f.workflowDefId} onChange={(e) => setF({ ...f, workflowDefId: e.target.value })} required><option value="">—</option>{opts(r?.workflows)}</select>}</Field>
              <Field label={t('pkForm')}>{(id) => <select id={id} value={f.formId} onChange={(e) => setF({ ...f, formId: e.target.value })}><option value="">—</option>{opts(r?.forms)}</select>}</Field>
              <Field label={t('pkValueSet')}>{(id) => <select id={id} value={f.valueSetReleaseId} onChange={(e) => setF({ ...f, valueSetReleaseId: e.target.value })}><option value="">—</option>{opts(r?.valueSets)}</select>}</Field>
              <Field label={t('pkReportPolicy')}>{(id) => <input id={id} value={f.reportPolicyRef} onChange={(e) => setF({ ...f, reportPolicyRef: e.target.value })} required />}</Field>
              <Field label={t('pkFixtures')} hint={t('pkFixturesHelp')}>{(id) => <textarea id={id} rows={5} value={f.fixtures} onChange={(e) => setF({ ...f, fixtures: e.target.value })} required />}</Field>
            </Form>)}</Async>{draft.status}
        </Entry>)}
      <Notice kind="info" role="note">{t('pkNote')}</Notice>
    </Page>
  );
}

export function PacksRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const pk = useLoad(() => api<Pack>('GET', `${P}/${encodeURIComponent(id ?? '')}`), [id]);
  const key = useRequestKey();
  const step = useAction();
  const [cur, setCur] = useState<Pack | null>(null);
  const [approval, setApproval] = useState('');
  const [from, setFrom] = useState(today());
  const [to, setTo] = useState(today());
  const v = cur ?? pk.data;
  const base = `${P}/${encodeURIComponent(id ?? '')}`;
  const go = async (path: string, body: unknown) => { const r = await step.run(() => api<Pack>('POST', `${base}/${path}`, body)); if (r) { key.done(); setCur(r); } };
  const run = () => go('fixture-runs', { runId: key.forContent({ id, n: (v?.history ?? []).length ?? 0, runs: v?.run?.runId ?? '' }) });
  return (
    <Page areaKey="reportsProgrammeDefinitions" kind="record" title={t('recordTitle', { area: t('nav.reportsProgrammeDefinitions') })} recordLabel={v ? `${v.programmeRef} ${v.versionLabel}` : undefined}>
      <Async load={pk}>{() => null}</Async>
      {v && (<>
        <Section title={`${programme(v.programmeRef)} · ${v.versionLabel}`}>
          {v.run && !v.run?.passed && <Notice kind="error" role="alert">{t('pkRunFail', { n: v.run?.failed, m: v.run?.total })}</Notice>}
          {v.run && v.run?.passed && <Notice kind="success" role="status">{t('pkRunPass')}</Notice>}
          <Facts items={[{ label: t('status'), value: <State s={v.state} /> }, { label: t('pkEnv'), value: t(`pke.${v.environment}` as Key) }, { label: t('pkPolicy'), value: `${conditionText(v.diseaseCode, lang)} · ${v.notifyWithinHours} h` }, { label: t('pkWorkflow'), value: `${v.workflowKey} v${v.workflowVersion}` },
            { label: t('pkForm'), value: v.formKey ? `${v.formKey} v${v.formVersion}` : '—' }, { label: t('pkValueSet'), value: v.valueSetSystem ? `${v.valueSetSystem} ${v.valueSetVersion}` : '—' }, { label: t('pkReportPolicy'), value: refText(v.reportPolicyRef) }, { label: t('pkInForceFrom'), value: dayText(v.effectiveFrom, lang) }, { label: t('pkInForceUntil'), value: dayText(v.effectiveTo, lang) },
            { label: t('pkAuthor'), value: v.authoredBy }, { label: t('pkClinical'), value: v.clinicalSigner ?? '—' }, { label: t('pkAuthority'), value: v.authorityApprover ?? '—' }, { label: t('grantApproval'), value: v.approvalRef ?? '—' }]} />
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && can('reports.programme-definitions.fixtures') && <button className="btn small" disabled={step.busy} onClick={run}>{t('pkRunDo')}</button>}
            {['FIXTURES_PASSED', 'CLINICALLY_SIGNED', 'AUTHORITY_APPROVED', 'ACTIVE'].includes(v.state) && (
              (v.state === 'FIXTURES_PASSED' && can('reports.programme-definitions.sign')) || (v.state === 'CLINICALLY_SIGNED' && can('reports.programme-definitions.approve'))
              || (v.state === 'AUTHORITY_APPROVED' && can('reports.programme-definitions.activate')) || (v.state === 'ACTIVE' && can('reports.programme-definitions.retire'))) && (
              <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>)}
            {v.state === 'FIXTURES_PASSED' && can('reports.programme-definitions.sign') && <button className="btn small" disabled={!approval || step.busy} onClick={() => go('clinical-sign-off', { approvalRef: approval })}>{t('pkSignDo')}</button>}
            {v.state === 'CLINICALLY_SIGNED' && can('reports.programme-definitions.approve') && <button className="btn small" disabled={!approval || step.busy} onClick={() => go('authority-approval', { approvalRef: approval })}>{t('pkApproveDo')}</button>}
            {v.state === 'AUTHORITY_APPROVED' && can('reports.programme-definitions.activate') && (<>
              <Field label={t('pkInForceFrom')}>{(fid) => <input id={fid} type="date" value={from} min={today()} onChange={(e) => setFrom(e.target.value)} />}</Field>
              <button className="btn small" disabled={!approval || !from || step.busy} onClick={() => go('activation', { approvalRef: approval, effectiveFrom: from })}>{t('pkActivateDo')}</button></>)}
            {v.state === 'ACTIVE' && can('reports.programme-definitions.retire') && (<>
              <Field label={t('pkInForceUntil')}>{(fid) => <input id={fid} type="date" value={to} onChange={(e) => setTo(e.target.value)} />}</Field>
              <ConfirmButton className="btn small" label={t('pkRetireDo')} disabled={!approval || !to || step.busy} onConfirm={() => go('retirement', { approvalRef: approval, effectiveTo: to })} /></>)}
          </div>
          {step.status}
        </Section>
        <Section title={t('pkSamples')}>
          <Table caption={t('pkSamples')} head={[t('pkLabel'), t('pkCondition'), t('pkHours'), t('pkExpectMatch'), t('pkExpectOnTime'), t('pkResult')]}
            rows={(v.fixtures ?? []).map((x) => [x.label, `${x.conditionCode} (${x.codeSystem} ${x.codeVersion})`, x.hoursToNotify === null ? '—' : String(x.hoursToNotify), yn(x.expectMatch, t), yn(x.expectOnTime, t),
              x.passed === null ? '—' : <StatusBadge key="r" text={x.passed ? t('pkPass') : t('pkFail')} tone={x.passed ? 'success' : 'danger'} />])} />
        </Section>
        <Section title={t('pkHistory')}>
          <Table caption={t('pkHistory')} head={[t('status'), t('pkBy'), t('grantApproval'), t('pkInForceFrom'), t('pkInForceUntil'), t('pkAt')]}
            rows={(v.history ?? []).length === 0 ? [[<State key="d" s="DRAFT" />, v.authoredBy, '—', '—', '—', '—']] : [[<State key="d" s="DRAFT" />, v.authoredBy, '—', '—', '—', '—'], ...(v.history ?? []).map((e) => [<State key={e.at + e.state} s={e.state} />, e.actor, e.approvalRef ?? '—', e.effectiveFrom ?? '—', e.effectiveTo ?? '—', when(e.at, lang)])]} />
        </Section>
      </>)}
    </Page>
  );
}

export function PacksReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${P}/report`));
  return (
    <Page areaKey="reportsProgrammeDefinitions" kind="reports" title={t('reportsTitle', { area: t('nav.reportsProgrammeDefinitions') })}>
      <Async load={r}>{(x) => (<>
        <PackCharts x={x} />
        <Section title={t('pkSummary')}>
          <Table caption={t('pkSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('pkTotal'), String(x.packs)], ...Object.entries(x.byState ?? {}).map(([s, n]) => [t(`pks.${s}` as Key), String(n)]), [t('pkRuns'), String(x.fixtureRuns)], [t('pkFailedRuns'), String(x.failedFixtureRuns)]]} />
        </Section>
        <Section title={t('pkActiveHdr')}>
          {(x.active ?? []).length === 0 ? <p className="muted">{t('pkNone')}</p> : (
            <Table caption={t('pkActiveHdr')} head={[t('pkProgramme'), t('pkVersion'), t('pkEnv'), t('pkInForceFrom')]}
              rows={(x.active ?? []).map((a) => [programme(a.programmeRef), a.versionLabel, t(`pke.${a.environment}` as Key), a.effectiveFrom])} />)}
        </Section>
        <Section title={t('pkApprovals')}>
          {(x.approvals ?? []).length === 0 ? <p className="muted">{t('pkNone')}</p> : (
            <Table caption={t('pkApprovals')} head={[t('pkProgramme'), t('pkVersion'), t('pkClinical'), t('pkAuthority'), t('grantApproval')]}
              rows={(x.approvals ?? []).map((a) => [programme(a.programmeRef), a.versionLabel, a.clinicalSigner, a.authorityApprover ?? '—', a.approvalRef ?? '—'])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${P}/report/export`} filename="programme-definitions-report.csv" />}
    </Page>
  );
}
