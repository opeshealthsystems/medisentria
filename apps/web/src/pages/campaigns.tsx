import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, Person, useAreaReport, useDay, usePlaces, vaccineText, WorkList, Two, type Bar } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { loc, refText, decimalText } from '../format';
import { ExportCsv } from '../components/ExportCsv';

interface Target { targetId: string; areaRef: string; targetSize: number; sourceRef: string; proposedBy: string; state: string; decidedBy: string | null; approvalRef: string | null }
interface Evidence { evidenceId: string; assignmentId: string; day: string; administered: number; wasted: number; returned: number; evidenceRef: string; recordedBy: string; voided: boolean }
interface Assignment { assignmentId: string; siteRef: string; teamRef: string; siteLead: string; lotRef: string; dosesIssued: number; administered: number; wasted: number; returned: number; writtenOff: number; unaccounted: number; reconciled: boolean; writeOffReason: string | null }
interface Campaign {
  campaignId: string; campaignRef: string; name: string; vaccineCode: string; scheduleVersion: string; roundLabel: string; startsOn: string; endsOn: string; planner: string; status: string;
  targets: Target[]; assignments: Assignment[]; evidence: Evidence[]; approvedDenominator: number | null; issued: number; administered: number; wasted: number; returned: number;
  coveragePercent: string | null; wastagePercent: string | null; reviewRef: string | null;
}
interface Round { roundLabel: string; campaigns: number; closed: number; issued: number; administered: number; wasted: number; returned: number; approvedDenominator: number | null; campaignsWithoutApprovedDenominator: number; coveragePercent: string | null; wastagePercent: string | null }
interface Exc { campaignId: string; campaignRef: string; assignmentId: string | null; siteRef: string | null; lotRef: string | null; dosesIssued: number; difference: number; code: string; reasonCode: string | null }
interface Rep { rounds: Round[]; exceptions: Exc[] }

const C = '/programmes/vaccination-campaigns';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' || s === 'CLOSED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info') as 'danger' | 'success' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`vcs.${s}` as Key)} tone={tone(s)} />; }
/** A missing figure is shown as unavailable, never as zero. */
const pct = (v: string | null, na: string, lang: string) => (v === null ? na : `${decimalText(v, lang)} %`);
const REFRE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const OPAQUE = '[A-Za-z0-9_.:\\-]{1,255}';
const CODERE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';

function PlanForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const plan = useAction();
  const [f, setF] = useState({ campaignRef: '', name: '', vaccineCode: '', roundLabel: '', startsOn: '', endsOn: '' });
  const go = async () => {
    const campaignId = key.forContent(f);
    const v = await plan.run(() => api<Campaign>('POST', `${C}/campaigns`, { campaignId, ...f }));
    if (v) { key.done(); onDone(v.campaignId); }
  };
  return (<>
    <Form busy={plan.busy} submitLabel={t('vcPlanDo')} onSubmit={go}>
      <Field label={t('vcRef')}>{(id) => <input id={id} value={f.campaignRef} onChange={(e) => setF({ ...f, campaignRef: e.target.value })} required pattern={CODERE} />}</Field>
      <Field label={t('vcName')}>{(id) => <input id={id} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} required maxLength={200} />}</Field>
      <Field label={t('vcVaccine')}>{(id) => <input id={id} value={f.vaccineCode} onChange={(e) => setF({ ...f, vaccineCode: e.target.value })} required pattern={CODERE} />}</Field>
      <Field label={t('vcRound')}>{(id) => <input id={id} value={f.roundLabel} onChange={(e) => setF({ ...f, roundLabel: e.target.value })} required pattern={CODERE} />}</Field>
      <Field label={t('vcStarts')}>{(id) => <input id={id} type="date" value={f.startsOn} onChange={(e) => setF({ ...f, startsOn: e.target.value })} required />}</Field>
      <Field label={t('vcEnds')}>{(id) => <input id={id} type="date" value={f.endsOn} onChange={(e) => setF({ ...f, endsOn: e.target.value })} required />}</Field>
    </Form>
    {plan.status}
  </>);
}

const sum = (rows: Round[], k: 'issued' | 'administered' | 'wasted' | 'returned') => rows.reduce((a, r) => a + r[k], 0);
const pctBar = (name: string, v: string | null, na: string, lang: string): Bar => ({ name, value: v === null ? null : Number(v), word: na, text: v === null ? undefined : `${Number(v).toLocaleString(loc(lang))} %` });
/** The next allowed step of a campaign, in the order the work goes: target, approval, sites, counts, reconciliation, close. */
const nextStep = (v: Campaign): Key => (v.status === 'CLOSED' ? 'pgx.campDone' : (v.targets ?? []).some((g) => g.state === 'PROPOSED') ? 'pgx.campTarget' : v.approvedDenominator === null ? 'pgx.campPropose' : (v.assignments ?? []).length === 0 ? 'pgx.campSites' : (v.evidence ?? []).length === 0 ? 'pgx.campCounts' : (v.assignments ?? []).some((a) => !a.reconciled) ? 'pgx.campReconcile' : 'pgx.campClose');

export function CampaignsWorkspace() {
  const { t, lang, can } = useSession();
  const day = useDay();
  const report = useAreaReport<Rep>('programmesVaccinationCampaigns');
  const nav = useNavigate();
  const list = usePagedList<Campaign>(`${C}/campaigns`);
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="workspace" title={t('nav.programmesVaccinationCampaigns')} description={t('desc.programmesVaccinationCampaigns')}>
      <AreaStrip areaKey="programmesVaccinationCampaigns" />
      {report && (report.rounds ?? []).length > 0 && <div className="pg-cols">
        <Section title={t('pgx.covRound')}><Bars label={t('pgx.covRound')} max={100} bars={report.rounds.slice(0, 8).map((o) => pctBar(o.roundLabel, o.coveragePercent, t('vcNotAvailable'), lang))} /></Section>
        <Section title={t('pgx.dosesUse')}><Bars label={t('pgx.dosesUse')} bars={[{ name: t('vcIssued'), value: sum(report.rounds, 'issued') }, { name: t('vcAdministered'), value: sum(report.rounds, 'administered') }, { name: t('vcReturned'), value: sum(report.rounds, 'returned') }, { name: t('vcWasted'), value: sum(report.rounds, 'wasted'), act: true }]} /></Section>
      </div>}
      <Section title={t('vcList')}>
        <WorkList list={list} caption={t('vcList')} text={(x) => `${x.campaignRef} ${x.name} ${x.roundLabel}`} searchLabel={t('pgx.campSearch')} emptyTitle={t('vcNone')} emptyText={t('pgx.campNoneSay')}
          chips={['OPEN', 'CLOSED'].map((v) => ({ value: v, label: t(`vcs.${v}` as Key), test: (x: Campaign) => x.status === v }))}
          head={[t('vcName'), t('vcRound'), t('vcVaccine'), t('pgx.period'), t('vcCoverage'), t('vcStatus'), t('pgx.next'), t('actions')]}
          row={(x) => [<Two key="n" main={<strong>{x.name}</strong>} sub={x.campaignRef} />, x.roundLabel, vaccineText(x.vaccineCode, lang), `${day(x.startsOn)} – ${day(x.endsOn)}`, pct(x.coveragePercent, t('vcNotAvailable'), lang), <State key="s" s={x.status} />, t(nextStep(x)),
            <Link key={x.campaignId} className="btn small" to={paths.record('programmesVaccinationCampaigns', x.campaignId)}>{t('openRecord')}</Link>]} />
        <p className="muted pg-note">{t('vcNote')}</p>
      </Section>
      {can('programmes.vaccination-campaigns.plan') && <Entry title={t('vcPlanTitle')}><PlanForm onDone={(id) => nav(paths.record('programmesVaccinationCampaigns', id))} /></Entry>}
    </Page>
  );
}

export function CampaignsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay(), place = usePlaces();
  const cid = encodeURIComponent(id ?? '');
  const camp = useLoad(() => api<Campaign>('GET', `${C}/campaigns/${cid}`), [id]);
  const step = useAction();
  const keys = { target: useRequestKey(), assign: useRequestKey(), evidence: useRequestKey() };
  const [cur, setCur] = useState<Campaign | null>(null);
  const [tg, setTg] = useState({ areaRef: '', targetSize: '', sourceRef: '' });
  const [approval, setApproval] = useState('');
  const [as, setAs] = useState({ siteRef: '', teamRef: '', siteLead: '', lotRef: '', dosesIssued: '' });
  const [ev, setEv] = useState({ assignmentId: '', day: '', administered: '0', wasted: '0', returned: '0', evidenceRef: '' });
  const [reason, setReason] = useState('');
  const [voidReason, setVoidReason] = useState('');
  const [review, setReview] = useState('');
  const v = cur ?? camp.data;
  const send = async (path: string, body?: unknown, after?: () => void) => { const r = await step.run(() => api<Campaign>('POST', `${C}/campaigns/${cid}/${path}`, body ?? {})); if (r) { setCur(r); after?.(); } };
  const n = (x: number) => x.toLocaleString(loc(lang));
  const live = v && v.status !== 'CLOSED';
  const plan = can('programmes.vaccination-campaigns.plan');
  const na = t('vcNotAvailable');
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="record" title={t('recordTitle', { area: t('nav.programmesVaccinationCampaigns') })} recordLabel={v ? `${v.campaignRef} ${v.name}` : undefined}>
      <Async load={camp}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.campaignRef} · ${v.name}`}>
          <Facts items={[[t('vcStatus'), <State key="s" s={v.status} />], [t('vcVaccine'), vaccineText(v.vaccineCode, lang)], [t('vcRound'), v.roundLabel], [t('pgx.period'), `${day(v.startsOn)} – ${day(v.endsOn)}`],
            [t('vcDenominator'), v.approvedDenominator === null ? na : v.approvedDenominator.toLocaleString(loc(lang))], [t('vcAdministered'), v.administered.toLocaleString(loc(lang))], [t('vcCoverage'), pct(v.coveragePercent, na, lang)], [t('vcWastage'), pct(v.wastagePercent, na, lang)],
            [t('vcPlanner'), <Person key="p">{v.planner}</Person>], [t('vcSchedule'), <Clip key="c">{v.scheduleVersion}</Clip>], !!v.reviewRef && [t('vcReviewIs'), <Clip key="r">{v.reviewRef}</Clip>]]} />
          <NextStep>{t(nextStep(v))}</NextStep>
          {v.approvedDenominator === null && <p className="muted pg-note">{t('vcNoDenominator')}</p>}
          {step.status}
        </Section>
        {plan && live && <Entry title={t('vcProposeTarget')} open={nextStep(v) === 'pgx.campPropose'}>
            <Form busy={step.busy} submitLabel={t('vcProposeTarget')} onSubmit={() => send('targets', { targetId: keys.target.forContent(tg), areaRef: tg.areaRef, targetSize: Number(tg.targetSize), sourceRef: tg.sourceRef }, () => { keys.target.done(); setTg({ areaRef: '', targetSize: '', sourceRef: '' }); })}>
              <Field label={t('vcArea')}>{(fid) => <input id={fid} value={tg.areaRef} onChange={(e) => setTg({ ...tg, areaRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcTargetSize')}>{(fid) => <input id={fid} type="number" min={1} value={tg.targetSize} onChange={(e) => setTg({ ...tg, targetSize: e.target.value })} required />}</Field>
              <Field label={t('vcSource')}>{(fid) => <input id={fid} value={tg.sourceRef} onChange={(e) => setTg({ ...tg, sourceRef: e.target.value })} required pattern={REFRE} />}</Field>
            </Form>
        </Entry>}
        {plan && live && <Entry title={t('vcAssign')} open={nextStep(v) === 'pgx.campSites'}>
            <Form busy={step.busy} submitLabel={t('vcAssign')} onSubmit={() => send('assignments', { assignmentId: keys.assign.forContent(as), ...as, dosesIssued: Number(as.dosesIssued) }, () => { keys.assign.done(); setAs({ siteRef: '', teamRef: '', siteLead: '', lotRef: '', dosesIssued: '' }); })}>
              <Field label={t('vcSite')}>{(fid) => <input id={fid} value={as.siteRef} onChange={(e) => setAs({ ...as, siteRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcTeam')}>{(fid) => <input id={fid} value={as.teamRef} onChange={(e) => setAs({ ...as, teamRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcLead')}>{(fid) => <input id={fid} value={as.siteLead} onChange={(e) => setAs({ ...as, siteLead: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcLot')}>{(fid) => <input id={fid} value={as.lotRef} onChange={(e) => setAs({ ...as, lotRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcIssued')}>{(fid) => <input id={fid} type="number" min={1} value={as.dosesIssued} onChange={(e) => setAs({ ...as, dosesIssued: e.target.value })} required />}</Field>
            </Form>
        </Entry>}
        {live && can('programmes.vaccination-campaigns.evidence') && (v.assignments ?? []).length > 0 && <Entry title={t('vcRecord')} open={nextStep(v) === 'pgx.campCounts'}>
            <Form busy={step.busy} submitLabel={t('vcRecord')} onSubmit={() => send('evidence', { evidenceId: keys.evidence.forContent(ev), assignmentId: ev.assignmentId, day: ev.day, administered: Number(ev.administered), wasted: Number(ev.wasted), returned: Number(ev.returned), evidenceRef: ev.evidenceRef }, () => { keys.evidence.done(); setEv({ ...ev, day: '', administered: '0', wasted: '0', returned: '0', evidenceRef: '' }); })}>
              <Field label={t('vcSite')}>{(fid) => <select id={fid} value={ev.assignmentId} onChange={(e) => setEv({ ...ev, assignmentId: e.target.value })} required><option value="">—</option>{(v.assignments ?? []).map((a) => <option key={a.assignmentId} value={a.assignmentId}>{`${refText(a.siteRef)} / ${refText(a.teamRef)} / ${a.lotRef}`}</option>)}</select>}</Field>
              <Field label={t('vcDay')}>{(fid) => <input id={fid} type="date" value={ev.day} onChange={(e) => setEv({ ...ev, day: e.target.value })} required />}</Field>
              <Field label={t('vcAdministered')}>{(fid) => <input id={fid} type="number" min={0} value={ev.administered} onChange={(e) => setEv({ ...ev, administered: e.target.value })} required />}</Field>
              <Field label={t('vcWasted')}>{(fid) => <input id={fid} type="number" min={0} value={ev.wasted} onChange={(e) => setEv({ ...ev, wasted: e.target.value })} required />}</Field>
              <Field label={t('vcReturned')}>{(fid) => <input id={fid} type="number" min={0} value={ev.returned} onChange={(e) => setEv({ ...ev, returned: e.target.value })} required />}</Field>
              <Field label={t('vcEvidenceRef')}>{(fid) => <input id={fid} value={ev.evidenceRef} onChange={(e) => setEv({ ...ev, evidenceRef: e.target.value })} required pattern={REFRE} />}</Field>
            </Form>
        </Entry>}
        {live && can('programmes.vaccination-campaigns.close') && <Entry title={t('vcClose')} open={nextStep(v) === 'pgx.campClose'}>
            <Field label={t('vcReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern={REFRE} />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('vcCloseDo')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
        </Entry>}
        <Section title={t('vcTargets')}>
          {(v.targets ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcTargets')} head={[t('vcArea'), t('vcTargetSize'), t('vcSource'), t('vcProposedBy'), t('vcStatus'), t('actions')]}
              rows={(v.targets ?? []).map((g) => [place(g.areaRef), g.targetSize.toLocaleString(loc(lang)), <Clip key="r">{g.sourceRef}</Clip>, <Person key="p">{g.proposedBy}</Person>, <State key="s" s={g.state} />,
                live && g.state === 'PROPOSED' && can('programmes.vaccination-campaigns.approve') ? (<span key="a" className="row-actions">
                  <button className="btn small" disabled={!approval || step.busy} onClick={() => send(`targets/${g.targetId}/decision`, { decision: 'APPROVE', approvalRef: approval })}>{t('vcApprove')}</button>
                  <button className="btn small" disabled={!approval || step.busy} onClick={() => send(`targets/${g.targetId}/decision`, { decision: 'REJECT', approvalRef: approval })}>{t('vcReject')}</button>
                </span>) : g.approvalRef ?? ''])} />)}
          {live && can('programmes.vaccination-campaigns.approve') && (v.targets ?? []).some((g) => g.state === 'PROPOSED') && <div className="pg-reason"><Field label={t('vcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field></div>}
        </Section>
        <Section title={t('vcAssignments')}>
          {(v.assignments ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcAssignments')} head={[t('vcSite'), t('vcTeam'), t('vcLead'), t('vcLot'), t('vcIssued'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcUnaccounted'), t('actions')]}
              rows={(v.assignments ?? []).map((a) => [place(a.siteRef), refText(a.teamRef), <Person key="p">{a.siteLead}</Person>, a.lotRef, n(a.dosesIssued), n(a.administered), n(a.wasted), n(a.returned), n(a.unaccounted),
                a.reconciled ? <StatusBadge key="r" text={t('vcReconciled')} tone="success" /> : live && can('programmes.vaccination-campaigns.reconcile') ? (
                  <button key="b" className="btn small" disabled={step.busy || (a.unaccounted > 0 && !reason)} onClick={() => send('reconcile', { assignmentId: a.assignmentId, reasonCode: a.unaccounted > 0 ? reason : null })}>{t('vcReconcile')}</button>) : ''])} />)}
          {live && can('programmes.vaccination-campaigns.reconcile') && (v.assignments ?? []).some((a) => !a.reconciled && a.unaccounted > 0) && <div className="pg-reason"><Field label={t('vcWriteOffReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODERE} />}</Field></div>}
        </Section>
        <Section title={t('vcEvidence')}>
          {(v.evidence ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcEvidence')} head={[t('vcDay'), t('vcSite'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcEvidenceRef'), t('vcStatus'), t('actions')]}
              rows={[...(v.evidence ?? [])].sort((x, y) => y.day.localeCompare(x.day)).map((e) => [day(e.day), place((v.assignments ?? []).find((a) => a.assignmentId === e.assignmentId)?.siteRef), n(e.administered), n(e.wasted), n(e.returned), <Clip key="r">{e.evidenceRef}</Clip>,
                e.voided ? <StatusBadge key="v" text={t('vcVoided')} tone="danger" /> : <StatusBadge key="k" text={t('pcCounted')} tone="success" />,
                live && !e.voided && can('programmes.vaccination-campaigns.reconcile') && !(v.assignments ?? []).find((a) => a.assignmentId === e.assignmentId)?.reconciled ? <ConfirmButton key="x" className="btn small" label={t('vcVoid')} disabled={!voidReason || step.busy} onConfirm={() => send(`evidence/${e.evidenceId}/void`, { reasonCode: voidReason })} /> : ''])} />)}
          {live && can('programmes.vaccination-campaigns.reconcile') && (v.evidence ?? []).some((e) => !e.voided) && <div className="pg-reason"><Field label={t('vcVoidReason')}>{(fid) => <input id={fid} value={voidReason} onChange={(e) => setVoidReason(e.target.value)} pattern={CODERE} />}</Field></div>}
          <p className="muted pg-note">{t('vcEvidenceNote')}</p>
        </Section>
      </>)}
    </Page>
  );
}

export function CampaignsReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  const place = usePlaces();
  const na = t('vcNotAvailable');
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="reports" title={t('reportsTitle', { area: t('nav.programmesVaccinationCampaigns') })}>
      <ExportCsv path={`${C}/report/export`} filename="vaccination-campaigns-report.csv" />
      <Async load={r}>{(x) => (<>
        <Section title={t('vcByRound')}>
          {(x.rounds ?? []).length === 0 ? <p className="muted">{t('vcNone')}</p> : (<>
            <div className="pg-report-chart"><Bars label={t('pgx.covRound')} max={100} bars={x.rounds.map((o) => pctBar(o.roundLabel, o.coveragePercent, na, lang))} /></div>
            <Table caption={t('vcByRound')} head={[t('vcRound'), t('vcCampaigns'), t('vcIssued'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcDenominator'), t('vcCoverage'), t('vcWastage')]}
              rows={(x.rounds ?? []).map((o) => [o.roundLabel, `${o.closed} / ${o.campaigns}`, String(o.issued), String(o.administered), String(o.wasted), String(o.returned), o.approvedDenominator === null ? na : String(o.approvedDenominator), pct(o.coveragePercent, na, lang), pct(o.wastagePercent, na, lang)])} /></>)}
          <p className="muted pg-note">{t('vcCoverageNote')}</p>
        </Section>
        <Section title={t('vcExceptions')}>
          {(x.exceptions ?? []).length === 0 ? <p className="muted">{t('vcNoExceptions')}</p> : (
            <Table caption={t('vcExceptions')} head={[t('vcRef'), t('vcSite'), t('vcLot'), t('vcIssued'), t('vcDifference'), t('what'), t('vcReason')]}
              rows={(x.exceptions ?? []).map((e) => [e.campaignRef, place(e.siteRef), e.lotRef ?? '—', String(e.dosesIssued), String(e.difference), reasonText(e.code, lang), e.reasonCode ?? '—'])} />)}
        </Section>
      </>)}</Async>
    </Page>
  );
}
