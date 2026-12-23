import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiText } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, Person, Two, useAreaReport, useDay, usePlaces, WorkList, type Bar } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { loc, placeText, refText } from '../format';
import { paths } from '../routes';
import { useSession } from '../session';

interface Delivery { deliveryId: string; allocationId: string; deliveryRef: string; evidenceKind: string; cohortRef: string | null; personsReached: number; quantity: number; day: string; recordedBy: string; voided: boolean; voidReason: string | null }
interface Allocation { allocationId: string; siteRef: string; lotRef: string; supervisor: string; quantity: number; delivered: number; unusedReturned: number; writtenOff: number; unaccounted: number; reconciled: boolean; writeOffReason: string | null }
interface Campaign {
  campaignId: string; campaignRef: string; name: string; interventionCode: string; roundRef: string; areaCode: string; ageBand: string; sex: string; populationYear: number;
  startsOn: string; endsOn: string; plannedBy: string; status: string; approvedBy: string | null; approvalRef: string | null; denominatorVersionId: string | null; denominator: number | null;
  allocations: Allocation[]; deliveries: Delivery[]; allocated: number; delivered: number; personsAggregate: number; personsIndividual: number; coveragePercent: string | null;
  reachExceedsDenominator: boolean; reviewRef: string | null;
}
interface Summary { campaignId: string; campaignRef: string; name: string; interventionCode: string; roundRef: string; status: string; coveragePercent: string | null }
interface Round { roundRef: string; campaigns: number; closed: number; allocated: number; delivered: number; unusedReturned: number; writtenOff: number; unaccounted: number; personsAggregate: number; personsIndividual: number; denominator: number | null; campaignsWithoutDenominator: number; coveragePercent: string | null; deliveryVariancePercent: string | null }
interface Exc { campaignId: string; campaignRef: string; allocationId: string | null; siteRef: string | null; lotRef: string | null; quantity: number; difference: number; code: string; reasonCode: string | null }
interface Exp { exportId: string; recipientRef: string; definitionVersion: string; contentHash: string; sourceWatermark: string | null; requestedBy: string; state: string; decidedBy: string | null; approvalRef: string | null }
interface Rep { definitionVersion: string; sourceWatermark: string | null; freshness: string; rounds: Round[]; exceptions: Exc[] }

const C = '/programmes/prevention-campaigns';
const AREA = 'programmesPreventionCampaigns' as const;
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' || s === 'CLOSED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info') as 'danger' | 'success' | 'info';
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pcs.${s}` as Key)} tone={tone(s)} />; }
/** A missing figure is shown as unavailable, never as zero. */
const pct = (v: string | null, na: string) => (v === null ? na : `${v} %`);
const REFRE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const OPAQUE = '[A-Za-z0-9_.:\\-]{1,255}';
/** A site is an activated facility of the registry, referenced as facility:<id>. */
const SITERE = 'facility:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const CODERE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';

function PlanForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const plan = useAction();
  const [f, setF] = useState({ campaignRef: '', name: '', interventionCode: '', roundRef: '', areaCode: '', ageBand: 'all', sex: 'all', populationYear: '', startsOn: '', endsOn: '' });
  const go = async () => {
    const campaignId = key.forContent(f);
    const v = await plan.run(() => api<Campaign>('POST', `${C}/campaigns`, { campaignId, ...f, populationYear: Number(f.populationYear) }));
    if (v) { key.done(); onDone(v.campaignId); }
  };
  const text = (k: keyof typeof f, label: Key, pattern?: string) => (
    <Field label={t(label)}>{(id) => <input id={id} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} required pattern={pattern} maxLength={200} />}</Field>);
  return (<>
    <Form busy={plan.busy} submitLabel={t('pcPlanDo')} onSubmit={go}>
      {text('campaignRef', 'pcRef', CODERE)}{text('name', 'pcName')}{text('interventionCode', 'pcIntervention', CODERE)}{text('roundRef', 'pcRound', CODERE)}
      {text('areaCode', 'pcArea', CODERE)}{text('ageBand', 'pcAgeBand')}
      <Field label={t('pcSex')}>{(id) => <select id={id} value={f.sex} onChange={(e) => setF({ ...f, sex: e.target.value })}><option value="all">{t('pcSexAll')}</option><option value="female">{t('pcSexFemale')}</option><option value="male">{t('pcSexMale')}</option></select>}</Field>
      <Field label={t('pcYear')}>{(id) => <input id={id} type="number" min={1900} max={2200} value={f.populationYear} onChange={(e) => setF({ ...f, populationYear: e.target.value })} required />}</Field>
      <Field label={t('pcStarts')}>{(id) => <input id={id} type="date" value={f.startsOn} onChange={(e) => setF({ ...f, startsOn: e.target.value })} required />}</Field>
      <Field label={t('pcEnds')}>{(id) => <input id={id} type="date" value={f.endsOn} onChange={(e) => setF({ ...f, endsOn: e.target.value })} required />}</Field>
    </Form>
    {plan.status}
  </>);
}

const sum = (rows: Round[], k: 'allocated' | 'delivered' | 'unusedReturned' | 'unaccounted') => rows.reduce((a, r) => a + r[k], 0);
const pctBar = (name: string, v: string | null, na: string, lang: string): Bar => ({ name, value: v === null ? null : Number(v), word: na, text: v === null ? undefined : `${Number(v).toLocaleString(loc(lang))} %` });
/** An intervention code in sentence form: "BED_NET" reads "Bed net". */
const codeText = (c: string) => (/^[A-Z][A-Z0-9_]+$/.test(c) ? c[0] + c.slice(1).toLowerCase().replaceAll('_', ' ') : c);
const PC_NEXT: Record<string, Key> = { PLANNED: 'pgx.pcDecide', APPROVED: 'pgx.pcRun', CLOSED: 'pgx.campDone', REJECTED: 'pgx.nothing' };
/** The next allowed step of one campaign, from what is recorded on it. */
const nextStep = (v: Campaign): Key => (v.status !== 'APPROVED' ? PC_NEXT[v.status] ?? 'pgx.nothing' : (v.allocations ?? []).length === 0 ? 'pgx.pcAllocate' : (v.deliveries ?? []).length === 0 ? 'pgx.pcDeliver' : (v.allocations ?? []).some((a) => !a.reconciled) ? 'pgx.pcReconcile' : 'pgx.campClose');

export function PreventionWorkspace() {
  const { t, lang, can } = useSession();
  const report = useAreaReport<Rep>(AREA);
  const nav = useNavigate();
  const [status, setStatus] = useState('');
  const list = usePagedList<Summary>(`${C}/campaigns${status ? `?status=${encodeURIComponent(status)}` : ''}`);
  return (
    <Page areaKey={AREA} kind="workspace" title={t(`nav.${AREA}`)} description={t(`desc.${AREA}`)}>
      <AreaStrip areaKey={AREA} />
      {report && (report.rounds ?? []).length > 0 && <div className="pg-cols">
        <Section title={t('pgx.covRound')}><Bars label={t('pgx.covRound')} max={100} bars={report.rounds.slice(0, 8).map((o) => pctBar(o.roundRef, o.coveragePercent, t('pcNotAvailable'), lang))} /></Section>
        <Section title={t('pgx.goods')}><Bars label={t('pgx.goods')} bars={[{ name: t('pgx.handedOut'), value: sum(report.rounds, 'allocated') }, { name: t('pcDelivered'), value: sum(report.rounds, 'delivered') }, { name: t('pcUnused'), value: sum(report.rounds, 'unusedReturned') }, { name: t('pcUnaccounted'), value: sum(report.rounds, 'unaccounted'), act: true }]} /></Section>
      </div>}
      <Section title={t('pcList')}>
        <div className="pg-reason"><Field label={t('pcStatus')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">{t('pcAll')}</option>{['PLANNED', 'APPROVED', 'REJECTED', 'CLOSED'].map((s) => <option key={s} value={s}>{t(`pcs.${s}` as Key)}</option>)}</select>}</Field></div>
        <WorkList list={list} caption={t('pcList')} filtered={!!status} emptyTitle={t('pcNone')} emptyText={t('pgx.campNoneSay')} head={[t('pcName'), t('pcRound'), t('pcIntervention'), t('pcCoverage'), t('pcStatus'), t('pgx.next'), t('actions')]}
          row={(x) => [<Two key="n" main={<strong>{x.name}</strong>} sub={x.campaignRef} />, x.roundRef, codeText(x.interventionCode), pct(x.coveragePercent, t('pcNotAvailable')), <State key="s" s={x.status} />, t(PC_NEXT[x.status] ?? 'pgx.nothing'),
            <Link key={x.campaignId} className="btn small" to={paths.record(AREA, x.campaignId)}>{t('openRecord')}</Link>]} />
        <p className="muted pg-note">{t('pcNote')}</p>
      </Section>
      {can('programmes.prevention-campaigns.plan') && <Entry title={t('pcPlanTitle')}><PlanForm onDone={(id) => nav(paths.record(AREA, id))} /></Entry>}
    </Page>
  );
}

export function PreventionRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay(), place = usePlaces();
  const cid = encodeURIComponent(id ?? '');
  const camp = useLoad(() => api<Campaign>('GET', `${C}/campaigns/${cid}`), [id]);
  const step = useAction();
  const keys = { alloc: useRequestKey(), deliver: useRequestKey() };
  const [cur, setCur] = useState<Campaign | null>(null);
  const [approval, setApproval] = useState('');
  const [al, setAl] = useState({ siteRef: '', lotRef: '', supervisor: '', quantity: '' });
  const [dv, setDv] = useState({ allocationId: '', deliveryRef: '', evidenceKind: 'AGGREGATE', cohortRef: '', personsReached: '1', quantity: '1', day: '' });
  const [unused, setUnused] = useState<Record<string, string>>({});
  const [reason, setReason] = useState('');
  const [review, setReview] = useState('');
  const [voidReason, setVoidReason] = useState<Record<string, string>>({});
  const v = cur ?? camp.data;
  const send = async (path: string, body?: unknown, after?: () => void) => { const r = await step.run(() => api<Campaign>('POST', `${C}/campaigns/${cid}/${path}`, body ?? {})); if (r) { setCur(r); after?.(); } };
  const live = v && v.status !== 'CLOSED';
  const na = t('pcNotAvailable');
  const ind = dv.evidenceKind === 'INDIVIDUAL';
  return (
    <Page areaKey={AREA} kind="record" title={t('recordTitle', { area: t(`nav.${AREA}`) })} recordLabel={v ? `${v.campaignRef} ${v.name}` : undefined}>
      <Async load={camp}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.campaignRef} · ${v.name}`}>
          <Facts items={[[t('pcStatus'), <State key="s" s={v.status} />], [t('pcIntervention'), codeText(v.interventionCode)], [t('pcRound'), v.roundRef], [t('pgx.period'), `${day(v.startsOn)} – ${day(v.endsOn)}`],
            [t('pcCohort'), `${v.areaCode} · ${v.ageBand === 'all' ? t('pgx.allAges') : v.ageBand} · ${t(v.sex === 'female' ? 'pcSexFemale' : v.sex === 'male' ? 'pcSexMale' : 'pgx.bothSexes')} · ${v.populationYear}`],
            [t('pcDenominator'), v.denominator === null ? na : v.denominator.toLocaleString(loc(lang))], [t('pcReachedAggregate'), v.personsAggregate.toLocaleString(loc(lang))], [t('pcReachedIndividual'), v.personsIndividual.toLocaleString(loc(lang))], [t('pcCoverage'), pct(v.coveragePercent, na)],
            [t('pcPlanner'), <Person key="p">{v.plannedBy}</Person>], [t('pcApprovedBy'), <Person key="a">{v.approvedBy}</Person>], !!v.reviewRef && [t('pcReviewIs'), <Clip key="r">{v.reviewRef}</Clip>]]} />
          <NextStep>{t(nextStep(v))}</NextStep>
          {v.denominator === null && <p className="muted pg-note">{t('pcNoDenominator')}</p>}
          {v.reachExceedsDenominator && <Notice kind="info" role="note">{t('pcReachExceeds')}</Notice>}
          {v.status === 'PLANNED' && can('programmes.prevention-campaigns.approve') && (<div className="pg-first">
            <div className="pg-reason"><Field label={t('pcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field></div>
            <div className="row-actions">
              <button className="btn small" disabled={!approval || step.busy} onClick={() => send('decision', { decision: 'APPROVE', approvalRef: approval })}>{t('pcApprove')}</button>
              <button className="btn small" disabled={!approval || step.busy} onClick={() => send('decision', { decision: 'REJECT', approvalRef: approval })}>{t('pcReject')}</button>
            </div>
          </div>)}
          {step.status}
        </Section>
        {live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.allocate') && <Entry title={t('pgx.pcAllocateTitle')} open={nextStep(v) === 'pgx.pcAllocate'}>
            <Form busy={step.busy} submitLabel={t('pcAllocate')} onSubmit={() => send('allocations', { allocationId: keys.alloc.forContent(al), ...al, quantity: Number(al.quantity) }, () => { keys.alloc.done(); setAl({ siteRef: '', lotRef: '', supervisor: '', quantity: '' }); })}>
              <Field label={t('pcSite')}>{(fid) => <input id={fid} value={al.siteRef} onChange={(e) => setAl({ ...al, siteRef: e.target.value })} required pattern={SITERE} placeholder="facility:…" aria-describedby="pc-site-hint" />}</Field>
              <p id="pc-site-hint" className="muted">{t('pcSiteHint')}</p>
              <Field label={t('pcLot')}>{(fid) => <input id={fid} value={al.lotRef} onChange={(e) => setAl({ ...al, lotRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('pcSupervisor')}>{(fid) => <input id={fid} value={al.supervisor} onChange={(e) => setAl({ ...al, supervisor: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('pcQuantity')}>{(fid) => <input id={fid} type="number" min={1} value={al.quantity} onChange={(e) => setAl({ ...al, quantity: e.target.value })} required />}</Field>
            </Form>
        </Entry>}
        {live && can('programmes.prevention-campaigns.deliver') && (v.allocations ?? []).length > 0 && <Entry title={t('pcRecord')} open={nextStep(v) === 'pgx.pcDeliver'}>
            <Form busy={step.busy} submitLabel={t('pcRecord')} onSubmit={() => send('deliveries', { deliveryId: keys.deliver.forContent(dv), allocationId: dv.allocationId, deliveryRef: dv.deliveryRef, evidenceKind: dv.evidenceKind, cohortRef: ind ? dv.cohortRef : null, personsReached: ind ? 1 : Number(dv.personsReached), quantity: Number(dv.quantity), day: dv.day }, () => { keys.deliver.done(); setDv({ ...dv, deliveryRef: '', cohortRef: '', personsReached: '1', quantity: '1' }); })}>
              <Field label={t('pcSite')}>{(fid) => <select id={fid} value={dv.allocationId} onChange={(e) => setDv({ ...dv, allocationId: e.target.value })} required><option value="">—</option>{(v.allocations ?? []).map((a) => <option key={a.allocationId} value={a.allocationId}>{`${placeText(a.siteRef, t('pgx.facility'))} / ${a.lotRef}`}</option>)}</select>}</Field>
              <Field label={t('pcKind')}>{(fid) => <select id={fid} value={dv.evidenceKind} onChange={(e) => setDv({ ...dv, evidenceKind: e.target.value })}><option value="AGGREGATE">{t('pcs.AGGREGATE')}</option><option value="INDIVIDUAL">{t('pcs.INDIVIDUAL')}</option></select>}</Field>
              <Field label={t('pcDeliveryRef')}>{(fid) => <input id={fid} value={dv.deliveryRef} onChange={(e) => setDv({ ...dv, deliveryRef: e.target.value })} required pattern={REFRE} />}</Field>
              {ind ? <Field label={t('pcCohortRef')}>{(fid) => <input id={fid} value={dv.cohortRef} onChange={(e) => setDv({ ...dv, cohortRef: e.target.value })} required pattern={OPAQUE} />}</Field>
                : <Field label={t('pcPersons')}>{(fid) => <input id={fid} type="number" min={1} value={dv.personsReached} onChange={(e) => setDv({ ...dv, personsReached: e.target.value })} required />}</Field>}
              <Field label={t('pcQuantity')}>{(fid) => <input id={fid} type="number" min={1} value={dv.quantity} onChange={(e) => setDv({ ...dv, quantity: e.target.value })} required />}</Field>
              <Field label={t('pcDay')}>{(fid) => <input id={fid} type="date" value={dv.day} onChange={(e) => setDv({ ...dv, day: e.target.value })} required />}</Field>
            </Form>
        </Entry>}
        {live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.close') && <Entry title={t('pcClose')} open={nextStep(v) === 'pgx.campClose'}>
            <Field label={t('pcReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern={REFRE} />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('pcCloseDo')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
        </Entry>}
        <Section title={t('pcAllocations')}>
          {(v.allocations ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('pcAllocations')} head={[t('pcSite'), t('pcLot'), t('pcSupervisor'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('actions')]}
              rows={(v.allocations ?? []).map((a) => [place(a.siteRef), a.lotRef, <Person key="p">{a.supervisor}</Person>, String(a.quantity), String(a.delivered), String(a.unusedReturned), String(a.writtenOff), String(a.unaccounted),
                a.reconciled ? <StatusBadge key="r" text={t('pcReconciled')} tone="success" /> : live && can('programmes.prevention-campaigns.reconcile') ? (
                  <span key="b" className="row-actions">
                    <input aria-label={`${t('pcUnused')} ${a.siteRef}`} type="number" min={0} value={unused[a.allocationId] ?? ''} onChange={(e) => setUnused({ ...unused, [a.allocationId]: e.target.value })} />
                    <button className="btn small" disabled={step.busy || unused[a.allocationId] === undefined || unused[a.allocationId] === ''} onClick={() => send('reconcile', { allocationId: a.allocationId, unusedReturned: Number(unused[a.allocationId]), reasonCode: reason || null })}>{t('pcReconcile')}</button>
                  </span>) : ''])} />)}
          {live && can('programmes.prevention-campaigns.reconcile') && (v.allocations ?? []).some((a) => !a.reconciled) && <div className="pg-reason"><Field label={t('pcWriteOffReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODERE} />}</Field></div>}
        </Section>
        <Section title={t('pcDeliveries')}>
          {(v.deliveries ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('pcDeliveries')} head={[t('pcDay'), t('pcSite'), t('pcKind'), t('pcDeliveryRef'), t('pcCohortRef'), t('pcPersons'), t('pcQuantity'), t('pcStatus')]}
              rows={[...(v.deliveries ?? [])].sort((x, y) => y.day.localeCompare(x.day)).map((d) => {
                const reconciled = (v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.reconciled ?? false;
                const status = d.voided ? <StatusBadge key="v" text={`${t('pcVoided')}: ${d.voidReason ?? ''}`} tone="danger" />
                  : live && !reconciled && can('programmes.prevention-campaigns.void') ? (
                    <span key="a" className="row-actions">
                      <input aria-label={`${t('pcVoidReason')} ${d.deliveryRef}`} value={voidReason[d.deliveryId] ?? ''} onChange={(e) => setVoidReason({ ...voidReason, [d.deliveryId]: e.target.value })} pattern={CODERE} />
                      <ConfirmButton className="btn small" label={t('pcVoid')} disabled={step.busy || !voidReason[d.deliveryId]} onConfirm={() => send('voids', { deliveryId: d.deliveryId, reasonCode: voidReason[d.deliveryId] })} />
                    </span>) : <StatusBadge key="k" text={t('pcCounted')} tone="success" />;
                return [day(d.day), place((v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.siteRef), t(`pcs.${d.evidenceKind}` as Key), <Clip key="r">{d.deliveryRef}</Clip>, <Clip key="c">{d.cohortRef}</Clip>, String(d.personsReached), String(d.quantity), status];
              })} />)}
          <p className="muted pg-note">{t('pcDeliveryNote')}</p>
        </Section>
      </>)}
    </Page>
  );
}

function Exports() {
  const { t, can } = useSession();
  const canRequest = can('programmes.prevention-campaigns.export.request'), canDecide = can('programmes.prevention-campaigns.export.decide');
  const list = usePagedList<Exp>(canRequest ? `${C}/exports` : null);
  const step = useAction();
  const key = useRequestKey();
  const [recipient, setRecipient] = useState('');
  const [approval, setApproval] = useState('');
  const rows = list.data ?? [];
  const reload = async () => { list.reload(); };
  const download = async (e: Exp) => {
    const text = await step.run(() => apiText(`${C}/exports/${encodeURIComponent(e.exportId)}/download`));
    if (text === undefined || text === null) return;
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = `prevention-coverage-${e.exportId}.csv`; a.click(); URL.revokeObjectURL(url);
  };
  if (!canRequest) return null;
  return (<>
    <Section title={t('pcExports')}>
      {canDecide && rows.some((e) => e.state === 'REQUESTED') && <div className="pg-reason"><Field label={t('pcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field></div>}
      {step.status}
      {list.error && <div role="alert" className="notice error">{list.error} <button className="btn small" onClick={list.reload}>{t('retry')}</button></div>}
      {list.loading && <p className="muted" role="status">{t('loading')}</p>}
      {!list.error && !list.loading && rows.length === 0 ? <p className="muted">{t('none')}</p> : rows.length === 0 ? null : (
        <Table paged caption={t('pcExports')} head={[t('pcRecipient'), t('pcStatus'), t('pcRequestedBy'), t('pcApprovedBy'), t('pcHash'), t('actions')]}
          rows={rows.map((e) => [refText(e.recipientRef), <State key="s" s={e.state} />, <Person key="q">{e.requestedBy}</Person>, <Person key="w">{e.decidedBy}</Person>, <span key="h" title={e.contentHash}>{e.contentHash.slice(0, 12)}</span>,
            e.state === 'APPROVED' ? <button key="d" className="btn small" disabled={step.busy} onClick={() => download(e)}>{t('pcDownload')}</button>
              : e.state === 'REQUESTED' && canDecide ? (
                <span key="x" className="row-actions">
                  <button className="btn small" disabled={!approval || step.busy} onClick={async () => { if (await step.run(() => api<Exp>('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'APPROVE', approvalRef: approval }))) await reload(); }}>{t('pcApprove')}</button>
                  <button className="btn small" disabled={!approval || step.busy} onClick={async () => { if (await step.run(() => api<Exp>('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'REJECT', approvalRef: approval }))) await reload(); }}>{t('pcReject')}</button>
                </span>) : ''])} />)}
      <Pager list={list} count={rows.length} />
      <p className="muted pg-note">{t('pcExportNote')}</p>
    </Section>
    <Entry title={t('pcExportRequest')}>
      <Form busy={step.busy} submitLabel={t('pcExportRequest')} onSubmit={async () => { const r = await step.run(() => api<Exp>('POST', `${C}/exports`, { exportId: key.forContent({ recipient }), recipientRef: recipient })); if (r) { key.done(); setRecipient(''); await reload(); } }}>
        <Field label={t('pcRecipient')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} required pattern={REFRE} />}</Field>
      </Form>
    </Entry>
  </>);
}

export function PreventionReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  const place = usePlaces();
  const na = t('pcNotAvailable');
  return (
    <Page areaKey={AREA} kind="reports" title={t('reportsTitle', { area: t(`nav.${AREA}`) })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('pcByRound')}>
          {(x.rounds ?? []).length === 0 ? <p className="muted">{t('pcNone')}</p> : (<>
            <div className="pg-report-chart"><Bars label={t('pgx.covRound')} max={100} bars={x.rounds.map((o) => pctBar(o.roundRef, o.coveragePercent, na, lang))} /></div>
            <Table caption={t('pcByRound')} head={[t('pcRound'), t('pcCampaigns'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('pcReachedAggregate'), t('pcReachedIndividual'), t('pcDenominator'), t('pcCoverage'), t('pcVariance')]}
              rows={(x.rounds ?? []).map((o) => [o.roundRef, `${o.closed} / ${o.campaigns}`, String(o.allocated), String(o.delivered), String(o.unusedReturned), String(o.writtenOff), String(o.unaccounted), String(o.personsAggregate), String(o.personsIndividual),
                o.denominator === null ? na : String(o.denominator), pct(o.coveragePercent, na), pct(o.deliveryVariancePercent, na)])} /></>)}
          <Facts items={[[t('pcDefinition'), x.definitionVersion], [t('pcFreshness'), t(`pcs.${x.freshness}` as Key)], [t('pcWatermark'), x.sourceWatermark ? when(x.sourceWatermark, lang) : na]]} />
          <p className="muted pg-note">{t('pcCoverageNote')}</p>
        </Section>
        <Section title={t('pcExceptions')}>
          {(x.exceptions ?? []).length === 0 ? <p className="muted">{t('pcNoExceptions')}</p> : (
            <Table caption={t('pcExceptions')} head={[t('pcRef'), t('pcSite'), t('pcLot'), t('pcQuantity'), t('pcDifference'), t('what'), t('pcReason')]}
              rows={(x.exceptions ?? []).map((e) => [e.campaignRef, place(e.siteRef), e.lotRef ?? '—', String(e.quantity), String(e.difference), reasonText(e.code, lang), e.reasonCode ?? '—'])} />)}
        </Section>
        <Exports />
      </>)}</Async>
    </Page>
  );
}
