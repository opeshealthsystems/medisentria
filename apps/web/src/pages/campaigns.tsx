import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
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
const pct = (v: string | null, na: string) => (v === null ? na : `${v} %`);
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

export function CampaignsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const list = usePagedList<Campaign>(`${C}/campaigns`);
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="workspace" title={t('nav.programmesVaccinationCampaigns')} description={t('desc.programmesVaccinationCampaigns')}>
      <Notice kind="info" role="note">{t('vcNote')}</Notice>
      <Async load={list}>{(rows) => (<>
        {can('programmes.vaccination-campaigns.plan') && <Section title={t('vcPlanTitle')}><PlanForm onDone={(id) => nav(paths.record('programmesVaccinationCampaigns', id))} /></Section>}
        <Section title={t('vcList')}>
          {rows.length === 0 ? <p className="muted">{t('vcNone')}</p> : (
            <Table paged caption={t('vcList')} head={[t('vcRef'), t('vcName'), t('vcRound'), t('vcVaccine'), t('vcCoverage'), t('vcStatus'), t('actions')]}
              rows={rows.map((x) => [x.campaignRef, x.name, x.roundLabel, x.vaccineCode, pct(x.coveragePercent, t('vcNotAvailable')), <State key="s" s={x.status} />,
                <Link key={x.campaignId} className="btn small" to={paths.record('programmesVaccinationCampaigns', x.campaignId)}>{t('openRecord')}</Link>])} />)}
        </Section>
      </>)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
    </Page>
  );
}

export function CampaignsRecordPage({ id }: { id?: string }) {
  const { t, can } = useSession();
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
  const live = v && v.status !== 'CLOSED';
  const plan = can('programmes.vaccination-campaigns.plan');
  const na = t('vcNotAvailable');
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="record" title={t('recordTitle', { area: t('nav.programmesVaccinationCampaigns') })} recordLabel={v ? `${v.campaignRef} ${v.name}` : undefined}>
      <Async load={camp}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.campaignRef} · ${v.name}`}>
          <dl className="facts">
            <dt>{t('vcStatus')}</dt><dd><State s={v.status} /></dd><dt>{t('vcVaccine')}</dt><dd>{v.vaccineCode}</dd><dt>{t('vcSchedule')}</dt><dd>{v.scheduleVersion}</dd>
            <dt>{t('vcRound')}</dt><dd>{v.roundLabel}</dd><dt>{t('vcStarts')}</dt><dd>{v.startsOn}</dd><dt>{t('vcEnds')}</dt><dd>{v.endsOn}</dd><dt>{t('vcPlanner')}</dt><dd>{v.planner}</dd>
            <dt>{t('vcDenominator')}</dt><dd>{v.approvedDenominator === null ? na : String(v.approvedDenominator)}</dd>
            <dt>{t('vcAdministered')}</dt><dd>{v.administered}</dd><dt>{t('vcCoverage')}</dt><dd>{pct(v.coveragePercent, na)}</dd>
            <dt>{t('vcWastage')}</dt><dd>{pct(v.wastagePercent, na)}</dd><dt>{t('vcReviewIs')}</dt><dd>{v.reviewRef ?? '—'}</dd>
          </dl>
          {v.approvedDenominator === null && <Notice kind="info" role="note">{t('vcNoDenominator')}</Notice>}
          {step.status}
        </Section>

        <Section title={t('vcTargets')}>
          {(v.targets ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcTargets')} head={[t('vcArea'), t('vcTargetSize'), t('vcSource'), t('vcProposedBy'), t('vcStatus'), t('actions')]}
              rows={(v.targets ?? []).map((g) => [g.areaRef, String(g.targetSize), g.sourceRef, g.proposedBy, <State key="s" s={g.state} />,
                live && g.state === 'PROPOSED' && can('programmes.vaccination-campaigns.approve') ? (<span key="a" className="row-actions">
                  <button className="btn small" disabled={!approval || step.busy} onClick={() => send(`targets/${g.targetId}/decision`, { decision: 'APPROVE', approvalRef: approval })}>{t('vcApprove')}</button>
                  <button className="btn small" disabled={!approval || step.busy} onClick={() => send(`targets/${g.targetId}/decision`, { decision: 'REJECT', approvalRef: approval })}>{t('vcReject')}</button>
                </span>) : g.approvalRef ?? ''])} />)}
          {live && can('programmes.vaccination-campaigns.approve') && (v.targets ?? []).some((g) => g.state === 'PROPOSED') && <Field label={t('vcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field>}
          {plan && live && (
            <Form busy={step.busy} submitLabel={t('vcProposeTarget')} onSubmit={() => send('targets', { targetId: keys.target.forContent(tg), areaRef: tg.areaRef, targetSize: Number(tg.targetSize), sourceRef: tg.sourceRef }, () => { keys.target.done(); setTg({ areaRef: '', targetSize: '', sourceRef: '' }); })}>
              <Field label={t('vcArea')}>{(fid) => <input id={fid} value={tg.areaRef} onChange={(e) => setTg({ ...tg, areaRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcTargetSize')}>{(fid) => <input id={fid} type="number" min={1} value={tg.targetSize} onChange={(e) => setTg({ ...tg, targetSize: e.target.value })} required />}</Field>
              <Field label={t('vcSource')}>{(fid) => <input id={fid} value={tg.sourceRef} onChange={(e) => setTg({ ...tg, sourceRef: e.target.value })} required pattern={REFRE} />}</Field>
            </Form>)}
        </Section>

        <Section title={t('vcAssignments')}>
          {(v.assignments ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcAssignments')} head={[t('vcSite'), t('vcTeam'), t('vcLead'), t('vcLot'), t('vcIssued'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcUnaccounted'), t('actions')]}
              rows={(v.assignments ?? []).map((a) => [a.siteRef, a.teamRef, a.siteLead, a.lotRef, String(a.dosesIssued), String(a.administered), String(a.wasted), String(a.returned), String(a.unaccounted),
                a.reconciled ? <StatusBadge key="r" text={t('vcReconciled')} tone="success" /> : live && can('programmes.vaccination-campaigns.reconcile') ? (
                  <button key="b" className="btn small" disabled={step.busy || (a.unaccounted > 0 && !reason)} onClick={() => send('reconcile', { assignmentId: a.assignmentId, reasonCode: a.unaccounted > 0 ? reason : null })}>{t('vcReconcile')}</button>) : ''])} />)}
          {live && can('programmes.vaccination-campaigns.reconcile') && (v.assignments ?? []).some((a) => !a.reconciled && a.unaccounted > 0) && <Field label={t('vcWriteOffReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODERE} />}</Field>}
          {plan && live && (
            <Form busy={step.busy} submitLabel={t('vcAssign')} onSubmit={() => send('assignments', { assignmentId: keys.assign.forContent(as), ...as, dosesIssued: Number(as.dosesIssued) }, () => { keys.assign.done(); setAs({ siteRef: '', teamRef: '', siteLead: '', lotRef: '', dosesIssued: '' }); })}>
              <Field label={t('vcSite')}>{(fid) => <input id={fid} value={as.siteRef} onChange={(e) => setAs({ ...as, siteRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcTeam')}>{(fid) => <input id={fid} value={as.teamRef} onChange={(e) => setAs({ ...as, teamRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcLead')}>{(fid) => <input id={fid} value={as.siteLead} onChange={(e) => setAs({ ...as, siteLead: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcLot')}>{(fid) => <input id={fid} value={as.lotRef} onChange={(e) => setAs({ ...as, lotRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('vcIssued')}>{(fid) => <input id={fid} type="number" min={1} value={as.dosesIssued} onChange={(e) => setAs({ ...as, dosesIssued: e.target.value })} required />}</Field>
            </Form>)}
        </Section>

        <Section title={t('vcEvidence')}>
          <Notice kind="info" role="note">{t('vcEvidenceNote')}</Notice>
          {(v.evidence ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vcEvidence')} head={[t('vcDay'), t('vcSite'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcEvidenceRef'), t('vcStatus'), t('actions')]}
              rows={(v.evidence ?? []).map((e) => [e.day, (v.assignments ?? []).find((a) => a.assignmentId === e.assignmentId)?.siteRef ?? '', String(e.administered), String(e.wasted), String(e.returned), e.evidenceRef,
                e.voided ? <StatusBadge key="v" text={t('vcVoided')} tone="danger" /> : '',
                live && !e.voided && can('programmes.vaccination-campaigns.reconcile') && !(v.assignments ?? []).find((a) => a.assignmentId === e.assignmentId)?.reconciled ? <ConfirmButton key="x" className="btn small" label={t('vcVoid')} disabled={!voidReason || step.busy} onConfirm={() => send(`evidence/${e.evidenceId}/void`, { reasonCode: voidReason })} /> : ''])} />)}
          {live && can('programmes.vaccination-campaigns.reconcile') && (v.evidence ?? []).some((e) => !e.voided) && <Field label={t('vcVoidReason')}>{(fid) => <input id={fid} value={voidReason} onChange={(e) => setVoidReason(e.target.value)} pattern={CODERE} />}</Field>}
          {live && can('programmes.vaccination-campaigns.evidence') && (v.assignments ?? []).length > 0 && (
            <Form busy={step.busy} submitLabel={t('vcRecord')} onSubmit={() => send('evidence', { evidenceId: keys.evidence.forContent(ev), assignmentId: ev.assignmentId, day: ev.day, administered: Number(ev.administered), wasted: Number(ev.wasted), returned: Number(ev.returned), evidenceRef: ev.evidenceRef }, () => { keys.evidence.done(); setEv({ ...ev, day: '', administered: '0', wasted: '0', returned: '0', evidenceRef: '' }); })}>
              <Field label={t('vcSite')}>{(fid) => <select id={fid} value={ev.assignmentId} onChange={(e) => setEv({ ...ev, assignmentId: e.target.value })} required><option value="">—</option>{(v.assignments ?? []).map((a) => <option key={a.assignmentId} value={a.assignmentId}>{`${a.siteRef} / ${a.teamRef} / ${a.lotRef}`}</option>)}</select>}</Field>
              <Field label={t('vcDay')}>{(fid) => <input id={fid} type="date" value={ev.day} onChange={(e) => setEv({ ...ev, day: e.target.value })} required />}</Field>
              <Field label={t('vcAdministered')}>{(fid) => <input id={fid} type="number" min={0} value={ev.administered} onChange={(e) => setEv({ ...ev, administered: e.target.value })} required />}</Field>
              <Field label={t('vcWasted')}>{(fid) => <input id={fid} type="number" min={0} value={ev.wasted} onChange={(e) => setEv({ ...ev, wasted: e.target.value })} required />}</Field>
              <Field label={t('vcReturned')}>{(fid) => <input id={fid} type="number" min={0} value={ev.returned} onChange={(e) => setEv({ ...ev, returned: e.target.value })} required />}</Field>
              <Field label={t('vcEvidenceRef')}>{(fid) => <input id={fid} value={ev.evidenceRef} onChange={(e) => setEv({ ...ev, evidenceRef: e.target.value })} required pattern={REFRE} />}</Field>
            </Form>)}
        </Section>

        {live && can('programmes.vaccination-campaigns.close') && (
          <Section title={t('vcClose')}>
            <Field label={t('vcReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern={REFRE} />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('vcCloseDo')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
          </Section>)}
      </>)}
    </Page>
  );
}

export function CampaignsReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  const na = t('vcNotAvailable');
  return (
    <Page areaKey="programmesVaccinationCampaigns" kind="reports" title={t('reportsTitle', { area: t('nav.programmesVaccinationCampaigns') })}>
      <ExportCsv path={`${C}/report/export`} filename="vaccination-campaigns-report.csv" />
      <Async load={r}>{(x) => (<>
        <Section title={t('vcByRound')}>
          <Notice kind="info" role="note">{t('vcCoverageNote')}</Notice>
          {(x.rounds ?? []).length === 0 ? <p className="muted">{t('vcNone')}</p> : (
            <Table caption={t('vcByRound')} head={[t('vcRound'), t('vcCampaigns'), t('vcIssued'), t('vcAdministered'), t('vcWasted'), t('vcReturned'), t('vcDenominator'), t('vcCoverage'), t('vcWastage')]}
              rows={(x.rounds ?? []).map((o) => [o.roundLabel, `${o.closed} / ${o.campaigns}`, String(o.issued), String(o.administered), String(o.wasted), String(o.returned), o.approvedDenominator === null ? na : String(o.approvedDenominator), pct(o.coveragePercent, na), pct(o.wastagePercent, na)])} />)}
        </Section>
        <Section title={t('vcExceptions')}>
          {(x.exceptions ?? []).length === 0 ? <p className="muted">{t('vcNoExceptions')}</p> : (
            <Table caption={t('vcExceptions')} head={[t('vcRef'), t('vcSite'), t('vcLot'), t('vcIssued'), t('vcDifference'), t('what'), t('vcReason')]}
              rows={(x.exceptions ?? []).map((e) => [e.campaignRef, e.siteRef ?? '—', e.lotRef ?? '—', String(e.dosesIssued), String(e.difference), reasonText(e.code, lang), e.reasonCode ?? '—'])} />)}
        </Section>
      </>)}</Async>
    </Page>
  );
}
