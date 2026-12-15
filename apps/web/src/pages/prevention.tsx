import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiText } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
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

export function PreventionWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const [status, setStatus] = useState('');
  const list = usePagedList<Summary>(`${C}/campaigns${status ? `?status=${encodeURIComponent(status)}` : ''}`);
  return (
    <Page areaKey={AREA} kind="workspace" title={t(`nav.${AREA}`)} description={t(`desc.${AREA}`)}>
      <Notice kind="info" role="note">{t('pcNote')}</Notice>
      {can('programmes.prevention-campaigns.plan') && <Section title={t('pcPlanTitle')}><PlanForm onDone={(id) => nav(paths.record(AREA, id))} /></Section>}
      <Section title={t('pcList')}>
        <Field label={t('pcStatus')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">{t('pcAll')}</option>{['PLANNED', 'APPROVED', 'REJECTED', 'CLOSED'].map((s) => <option key={s} value={s}>{t(`pcs.${s}` as Key)}</option>)}</select>}</Field>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('pcNone')}</p> : (
          <Table paged caption={t('pcList')} head={[t('pcRef'), t('pcName'), t('pcRound'), t('pcIntervention'), t('pcCoverage'), t('pcStatus'), t('actions')]}
            rows={rows.map((x) => [x.campaignRef, x.name, x.roundRef, x.interventionCode, pct(x.coveragePercent, t('pcNotAvailable')), <State key="s" s={x.status} />,
              <Link key={x.campaignId} className="btn small" to={paths.record(AREA, x.campaignId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function PreventionRecordPage({ id }: { id?: string }) {
  const { t, can } = useSession();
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
          <dl className="facts">
            <dt>{t('pcStatus')}</dt><dd><State s={v.status} /></dd><dt>{t('pcIntervention')}</dt><dd>{v.interventionCode}</dd><dt>{t('pcRound')}</dt><dd>{v.roundRef}</dd>
            <dt>{t('pcCohort')}</dt><dd>{`${v.areaCode} · ${v.ageBand} · ${v.sex} · ${v.populationYear}`}</dd><dt>{t('pcStarts')}</dt><dd>{v.startsOn}</dd><dt>{t('pcEnds')}</dt><dd>{v.endsOn}</dd>
            <dt>{t('pcPlanner')}</dt><dd>{v.plannedBy}</dd><dt>{t('pcApprovedBy')}</dt><dd>{v.approvedBy ?? '—'}</dd>
            <dt>{t('pcDenominator')}</dt><dd>{v.denominator === null ? na : String(v.denominator)}</dd>
            <dt>{t('pcReachedAggregate')}</dt><dd>{v.personsAggregate}</dd><dt>{t('pcReachedIndividual')}</dt><dd>{v.personsIndividual}</dd>
            <dt>{t('pcCoverage')}</dt><dd>{pct(v.coveragePercent, na)}</dd><dt>{t('pcReviewIs')}</dt><dd>{v.reviewRef ?? '—'}</dd>
          </dl>
          {v.denominator === null && <Notice kind="info" role="note">{t('pcNoDenominator')}</Notice>}
          {v.reachExceedsDenominator && <Notice kind="info" role="note">{t('pcReachExceeds')}</Notice>}
          {v.status === 'PLANNED' && can('programmes.prevention-campaigns.approve') && (<>
            <Field label={t('pcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field>
            <div className="row-actions">
              <button className="btn small" disabled={!approval || step.busy} onClick={() => send('decision', { decision: 'APPROVE', approvalRef: approval })}>{t('pcApprove')}</button>
              <button className="btn small" disabled={!approval || step.busy} onClick={() => send('decision', { decision: 'REJECT', approvalRef: approval })}>{t('pcReject')}</button>
            </div>
          </>)}
          {step.status}
        </Section>

        <Section title={t('pcAllocations')}>
          {(v.allocations ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('pcAllocations')} head={[t('pcSite'), t('pcLot'), t('pcSupervisor'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('actions')]}
              rows={(v.allocations ?? []).map((a) => [a.siteRef, a.lotRef, a.supervisor, String(a.quantity), String(a.delivered), String(a.unusedReturned), String(a.writtenOff), String(a.unaccounted),
                a.reconciled ? <StatusBadge key="r" text={t('pcReconciled')} tone="success" /> : live && can('programmes.prevention-campaigns.reconcile') ? (
                  <span key="b" className="row-actions">
                    <input aria-label={`${t('pcUnused')} ${a.siteRef}`} type="number" min={0} value={unused[a.allocationId] ?? ''} onChange={(e) => setUnused({ ...unused, [a.allocationId]: e.target.value })} />
                    <button className="btn small" disabled={step.busy || unused[a.allocationId] === undefined || unused[a.allocationId] === ''} onClick={() => send('reconcile', { allocationId: a.allocationId, unusedReturned: Number(unused[a.allocationId]), reasonCode: reason || null })}>{t('pcReconcile')}</button>
                  </span>) : ''])} />)}
          {live && can('programmes.prevention-campaigns.reconcile') && (v.allocations ?? []).some((a) => !a.reconciled) && <Field label={t('pcWriteOffReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODERE} />}</Field>}
          {live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.allocate') && (
            <Form busy={step.busy} submitLabel={t('pcAllocate')} onSubmit={() => send('allocations', { allocationId: keys.alloc.forContent(al), ...al, quantity: Number(al.quantity) }, () => { keys.alloc.done(); setAl({ siteRef: '', lotRef: '', supervisor: '', quantity: '' }); })}>
              <Field label={t('pcSite')}>{(fid) => <input id={fid} value={al.siteRef} onChange={(e) => setAl({ ...al, siteRef: e.target.value })} required pattern={SITERE} placeholder="facility:…" aria-describedby="pc-site-hint" />}</Field>
              <p id="pc-site-hint" className="muted">{t('pcSiteHint')}</p>
              <Field label={t('pcLot')}>{(fid) => <input id={fid} value={al.lotRef} onChange={(e) => setAl({ ...al, lotRef: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('pcSupervisor')}>{(fid) => <input id={fid} value={al.supervisor} onChange={(e) => setAl({ ...al, supervisor: e.target.value })} required pattern={OPAQUE} />}</Field>
              <Field label={t('pcQuantity')}>{(fid) => <input id={fid} type="number" min={1} value={al.quantity} onChange={(e) => setAl({ ...al, quantity: e.target.value })} required />}</Field>
            </Form>)}
        </Section>

        <Section title={t('pcDeliveries')}>
          <Notice kind="info" role="note">{t('pcDeliveryNote')}</Notice>
          {(v.deliveries ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('pcDeliveries')} head={[t('pcDay'), t('pcSite'), t('pcKind'), t('pcDeliveryRef'), t('pcCohortRef'), t('pcPersons'), t('pcQuantity'), t('pcStatus')]}
              rows={(v.deliveries ?? []).map((d) => {
                const reconciled = (v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.reconciled ?? false;
                const status = d.voided ? <StatusBadge key="v" text={`${t('pcVoided')}: ${d.voidReason ?? ''}`} tone="danger" />
                  : live && !reconciled && can('programmes.prevention-campaigns.void') ? (
                    <span key="a" className="row-actions">
                      <input aria-label={`${t('pcVoidReason')} ${d.deliveryRef}`} value={voidReason[d.deliveryId] ?? ''} onChange={(e) => setVoidReason({ ...voidReason, [d.deliveryId]: e.target.value })} pattern={CODERE} />
                      <ConfirmButton className="btn small" label={t('pcVoid')} disabled={step.busy || !voidReason[d.deliveryId]} onConfirm={() => send('voids', { deliveryId: d.deliveryId, reasonCode: voidReason[d.deliveryId] })} />
                    </span>) : <StatusBadge key="k" text={t('pcCounted')} tone="success" />;
                return [d.day, (v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.siteRef ?? '', t(`pcs.${d.evidenceKind}` as Key), d.deliveryRef, d.cohortRef ?? '—', String(d.personsReached), String(d.quantity), status];
              })} />)}
          {live && can('programmes.prevention-campaigns.deliver') && (v.allocations ?? []).length > 0 && (
            <Form busy={step.busy} submitLabel={t('pcRecord')} onSubmit={() => send('deliveries', { deliveryId: keys.deliver.forContent(dv), allocationId: dv.allocationId, deliveryRef: dv.deliveryRef, evidenceKind: dv.evidenceKind, cohortRef: ind ? dv.cohortRef : null, personsReached: ind ? 1 : Number(dv.personsReached), quantity: Number(dv.quantity), day: dv.day }, () => { keys.deliver.done(); setDv({ ...dv, deliveryRef: '', cohortRef: '', personsReached: '1', quantity: '1' }); })}>
              <Field label={t('pcSite')}>{(fid) => <select id={fid} value={dv.allocationId} onChange={(e) => setDv({ ...dv, allocationId: e.target.value })} required><option value="">—</option>{(v.allocations ?? []).map((a) => <option key={a.allocationId} value={a.allocationId}>{`${a.siteRef} / ${a.lotRef}`}</option>)}</select>}</Field>
              <Field label={t('pcKind')}>{(fid) => <select id={fid} value={dv.evidenceKind} onChange={(e) => setDv({ ...dv, evidenceKind: e.target.value })}><option value="AGGREGATE">{t('pcs.AGGREGATE')}</option><option value="INDIVIDUAL">{t('pcs.INDIVIDUAL')}</option></select>}</Field>
              <Field label={t('pcDeliveryRef')}>{(fid) => <input id={fid} value={dv.deliveryRef} onChange={(e) => setDv({ ...dv, deliveryRef: e.target.value })} required pattern={REFRE} />}</Field>
              {ind ? <Field label={t('pcCohortRef')}>{(fid) => <input id={fid} value={dv.cohortRef} onChange={(e) => setDv({ ...dv, cohortRef: e.target.value })} required pattern={OPAQUE} />}</Field>
                : <Field label={t('pcPersons')}>{(fid) => <input id={fid} type="number" min={1} value={dv.personsReached} onChange={(e) => setDv({ ...dv, personsReached: e.target.value })} required />}</Field>}
              <Field label={t('pcQuantity')}>{(fid) => <input id={fid} type="number" min={1} value={dv.quantity} onChange={(e) => setDv({ ...dv, quantity: e.target.value })} required />}</Field>
              <Field label={t('pcDay')}>{(fid) => <input id={fid} type="date" value={dv.day} onChange={(e) => setDv({ ...dv, day: e.target.value })} required />}</Field>
            </Form>)}
        </Section>

        {live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.close') && (
          <Section title={t('pcClose')}>
            <Field label={t('pcReviewRef')}>{(fid) => <input id={fid} value={review} onChange={(e) => setReview(e.target.value)} pattern={REFRE} />}</Field>
            <div className="row-actions"><ConfirmButton className="btn small" label={t('pcCloseDo')} disabled={!review || step.busy} onConfirm={() => send('close', { reviewRef: review })} /></div>
          </Section>)}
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
  return (
    <Section title={t('pcExports')}>
      <Notice kind="info" role="note">{t('pcExportNote')}</Notice>
      <Form busy={step.busy} submitLabel={t('pcExportRequest')} onSubmit={async () => { const r = await step.run(() => api<Exp>('POST', `${C}/exports`, { exportId: key.forContent({ recipient }), recipientRef: recipient })); if (r) { key.done(); setRecipient(''); await reload(); } }}>
        <Field label={t('pcRecipient')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} required pattern={REFRE} />}</Field>
      </Form>
      {canDecide && rows.some((e) => e.state === 'REQUESTED') && <Field label={t('pcApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field>}
      {step.status}
      {list.error && <div role="alert" className="notice error">{list.error} <button className="btn small" onClick={list.reload}>{t('retry')}</button></div>}
      {list.loading && <p className="muted" role="status">{t('loading')}</p>}
      {!list.error && !list.loading && rows.length === 0 ? <p className="muted">{t('none')}</p> : rows.length === 0 ? null : (
        <Table paged caption={t('pcExports')} head={[t('pcRecipient'), t('pcStatus'), t('pcRequestedBy'), t('pcApprovedBy'), t('pcHash'), t('actions')]}
          rows={rows.map((e) => [e.recipientRef, t(`pcs.${e.state}` as Key), e.requestedBy, e.decidedBy ?? '—', e.contentHash.slice(0, 12),
            e.state === 'APPROVED' ? <button key="d" className="btn small" disabled={step.busy} onClick={() => download(e)}>{t('pcDownload')}</button>
              : e.state === 'REQUESTED' && canDecide ? (
                <span key="x" className="row-actions">
                  <button className="btn small" disabled={!approval || step.busy} onClick={async () => { if (await step.run(() => api<Exp>('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'APPROVE', approvalRef: approval }))) await reload(); }}>{t('pcApprove')}</button>
                  <button className="btn small" disabled={!approval || step.busy} onClick={async () => { if (await step.run(() => api<Exp>('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'REJECT', approvalRef: approval }))) await reload(); }}>{t('pcReject')}</button>
                </span>) : ''])} />)}
      <Pager list={list} count={rows.length} />
    </Section>
  );
}

export function PreventionReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  const na = t('pcNotAvailable');
  return (
    <Page areaKey={AREA} kind="reports" title={t('reportsTitle', { area: t(`nav.${AREA}`) })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('pcByRound')}>
          <Notice kind="info" role="note">{t('pcCoverageNote')}</Notice>
          <dl className="facts"><dt>{t('pcDefinition')}</dt><dd>{x.definitionVersion}</dd><dt>{t('pcFreshness')}</dt><dd>{t(`pcs.${x.freshness}` as Key)}</dd><dt>{t('pcWatermark')}</dt><dd>{x.sourceWatermark ?? na}</dd></dl>
          {(x.rounds ?? []).length === 0 ? <p className="muted">{t('pcNone')}</p> : (
            <Table caption={t('pcByRound')} head={[t('pcRound'), t('pcCampaigns'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('pcReachedAggregate'), t('pcReachedIndividual'), t('pcDenominator'), t('pcCoverage'), t('pcVariance')]}
              rows={(x.rounds ?? []).map((o) => [o.roundRef, `${o.closed} / ${o.campaigns}`, String(o.allocated), String(o.delivered), String(o.unusedReturned), String(o.writtenOff), String(o.unaccounted), String(o.personsAggregate), String(o.personsIndividual),
                o.denominator === null ? na : String(o.denominator), pct(o.coveragePercent, na), pct(o.deliveryVariancePercent, na)])} />)}
        </Section>
        <Section title={t('pcExceptions')}>
          {(x.exceptions ?? []).length === 0 ? <p className="muted">{t('pcNoExceptions')}</p> : (
            <Table caption={t('pcExceptions')} head={[t('pcRef'), t('pcSite'), t('pcLot'), t('pcQuantity'), t('pcDifference'), t('what'), t('pcReason')]}
              rows={(x.exceptions ?? []).map((e) => [e.campaignRef, e.siteRef ?? '—', e.lotRef ?? '—', String(e.quantity), String(e.difference), reasonText(e.code, lang), e.reasonCode ?? '—'])} />)}
        </Section>
        <Exports />
      </>)}</Async>
    </Page>
  );
}
