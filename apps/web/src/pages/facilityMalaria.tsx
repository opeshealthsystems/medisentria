import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, FilterBar, Form, Notice, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import type { Key, Lang } from '../i18n';
import { paths } from '../routes';
import { useSession } from '../session';
import { isOwnRequest } from './myApprovals';

interface Figure { indicator: string; value: number | null; status: string }
interface Report { reportId: string; facilityCode: string; periodType: string; period: string; from: string; to: string; version: number; latest: boolean; state: string; reason: string | null; figures: Figure[]; exact: boolean; smallCountThreshold: number;
  newestRecordAt: string | null; note: string | null; preparedBy: string; preparedAt: string; reviewedBy: string | null; reviewedAt: string | null }
interface Options { periodType: string; everyFacility: boolean; facilities: string[]; indicators: string[]; standardList: boolean; known: string[]; notCollected: string[] }
interface IndicatorList { listId: string; indicators: string[]; basisRef: string; state: string; inForce: boolean; proposedBy: string; proposedAt: string }

const F = '/programmes/malaria-facility-reports', N = 'programmes.malaria-facility-reports';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const day = (iso: string, lang: Lang) => new Date(`${iso}T00:00:00Z`).toLocaleDateString(lang, { timeZone: 'UTC', day: 'numeric', month: 'long', year: 'numeric' });
const name = (indicator: string) => `malx.${indicator}` as Key;
function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`fmrs.${s}` as Key)} tone={s === 'PREPARED' ? 'info' : s === 'RETURNED' ? 'warning' : toneOf(s)} />; }

export function FacilityMalariaWorkspace() {
  const { t, can } = useSession();
  const options = useLoad(() => api<Options>('GET', `${F}/options`));
  const [typed, setTyped] = useState('');
  const [facility, setFacility] = useState('');
  const reports = usePagedList<Report>(`${F}${facility ? `?facilityCode=${encodeURIComponent(facility)}` : ''}`);
  return (
    <Page areaKey="programmesMalariaFacility" kind="workspace" title={t('nav.programmesMalariaFacility')} description={t('desc.programmesMalariaFacility')}>
      {can(`${N}.prepare`) && <Section title={t('fmrPrepare')}><Async load={options}>{(o) => <Prepare o={o} />}</Async></Section>}
      <Section title={t('fmrList')}>
        {options.data?.everyFacility && (
          <FilterBar onSubmit={(e) => { e.preventDefault(); setFacility(typed.trim()); }}>
            <Field label={t('fmrFilter')}>{(id) => <input id={id} value={typed} onChange={(e) => setTyped(e.target.value)} pattern={REF} />}</Field>
            <div className="row-actions"><button type="submit" className="btn">{t('fmrShow')}</button></div>
          </FilterBar>)}
        <Async load={reports}>{(rows) => rows.length === 0 ? <p className="muted">{t('fmrNone')}</p> : (
          <Table paged caption={t('fmrList')} head={[t('fmrFacility'), t('fmrPeriod'), t('grVersionN'), t('status'), t('actions')]}
            rows={rows.map((r) => [r.facilityCode, r.period, String(r.version), <State key="s" s={r.state} />, <Link key="o" className="btn small" to={paths.record('programmesMalariaFacility', r.reportId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={reports} count={reports.data?.length ?? 0} />
      </Section>
      <Async load={options}>{(o) => <Lists o={o} reload={options.reload} />}</Async>
    </Page>
  );
}

function Prepare({ o }: { o: Options }) {
  const { t } = useSession();
  const nav = useNavigate();
  const act = useAction();
  const key = useRequestKey();
  const own = o.facilities ?? [];
  const [f, setF] = useState({ facilityCode: own.length === 1 ? own[0] : '', period: '', note: '' });
  const week = o.periodType === 'WEEK';
  const submit = async () => {
    const body = { facilityCode: f.facilityCode.trim(), period: f.period, note: f.note.trim() || null };
    const v = await act.run(() => api<Report>('POST', F, { reportId: key.forContent(body), ...body }));
    if (v) { key.done(); nav(paths.record('programmesMalariaFacility', v.reportId)); }
  };
  return (<>
    <p className="muted">{t('fmrPrepareHelp')}</p>
    <Form busy={act.busy} submitLabel={t('fmrPrepareDo')} onSubmit={submit}>
      <Field label={t('fmrFacility')}>{(id) => o.everyFacility ? <input id={id} value={f.facilityCode} onChange={(e) => setF({ ...f, facilityCode: e.target.value })} required pattern={REF} />
        : <select id={id} value={f.facilityCode} onChange={(e) => setF({ ...f, facilityCode: e.target.value })} required><option value="">—</option>{own.map((c) => <option key={c} value={c}>{c}</option>)}</select>}</Field>
      <Field label={t(week ? 'fmrWeek' : 'fmrMonth')} hint={t(week ? 'fmrWeekHint' : 'fmrMonthHint')}>{(id) => <input id={id} type={week ? 'week' : 'month'} value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required pattern={week ? '[0-9]{4}-W[0-9]{2}' : '[0-9]{4}-[0-9]{2}'} placeholder={week ? '2026-W05' : '2026-01'} />}</Field>
      <Field label={t('fmrNote')} hint={t('fmrNoteHint')}>{(id) => <textarea id={id} rows={2} maxLength={500} value={f.note} onChange={(e) => setF({ ...f, note: e.target.value })} />}</Field>
    </Form>
    {act.status}
  </>);
}

/** The figures a report shows, in order: proposed by one person, approved by another. */
function Lists({ o, reload }: { o: Options; reload: () => void }) {
  const { t, can, subject } = useSession();
  const lists = usePagedList<IndicatorList>(`${F}/indicator-lists`);
  const act = useAction();
  const key = useRequestKey();
  const [order, setOrder] = useState<string[]>(o.indicators ?? []);
  const [basisRef, setBasis] = useState('');
  const [approval, setApproval] = useState('');
  const known = o.known ?? [];
  const text = (i: string) => `${t(name(i))}${(o.notCollected ?? []).includes(i) ? ` (${t('dashs.NOT_COLLECTED')})` : ''}`;
  const toggle = (i: string) => setOrder(order.includes(i) ? order.filter((x) => x !== i) : [...order, i]);
  const move = (at: number, by: number) => { const n = [...order]; [n[at], n[at + by]] = [n[at + by], n[at]]; setOrder(n); };
  const propose = async () => {
    const body = { indicators: order, basisRef: basisRef.trim() };
    if (await act.run(() => api<IndicatorList>('POST', `${F}/indicator-lists`, { listId: key.forContent(body), ...body }))) { key.done(); lists.reload(); }
  };
  const decide = async (id: string, decision: string) => { if (await act.run(() => api<IndicatorList>('POST', `${F}/indicator-lists/${id}/decision`, { decision, approvalRef: approval.trim() }))) { lists.reload(); reload(); } };
  const review = can(`${N}.indicators.decide`);
  return (
    <Section title={t('fmrFigures')}>
      <p className="muted">{t(o.standardList ? 'fmrStandard' : 'fmrApprovedList')}</p>
      <ol>{(o.indicators ?? []).map((i) => <li key={i}>{text(i)}</li>)}</ol>
      {can(`${N}.indicators.propose`) && (
        <details><summary>{t('fmrPropose')}</summary>
          <Form busy={act.busy} submitLabel={t('fmrProposeDo')} onSubmit={propose}>
            <fieldset style={{ gridColumn: '1 / -1' }}><legend>{t('fmrChoose')}</legend>
              {[...order, ...known.filter((k) => !order.includes(k))].map((i) => { const at = order.indexOf(i); return (
                <div key={i} className="checkbox-row"><label><input type="checkbox" checked={at >= 0} onChange={() => toggle(i)} /> {at >= 0 ? `${at + 1}. ` : ''}{text(i)}</label>
                  {at >= 0 && <span className="row-actions" style={{ flexWrap: 'nowrap' }}><button type="button" className="btn small" disabled={at === 0} aria-label={t('fmrUp', { name: t(name(i)) })} onClick={() => move(at, -1)}>↑</button>
                    <button type="button" className="btn small" disabled={at === order.length - 1} aria-label={t('fmrDown', { name: t(name(i)) })} onClick={() => move(at, 1)}>↓</button></span>}</div>); })}
            </fieldset>
            <Field label={t('fmrBasis')}>{(id) => <input id={id} value={basisRef} onChange={(e) => setBasis(e.target.value)} required pattern={REF} />}</Field>
          </Form>
        </details>)}
      {review && (lists.data ?? []).some((l) => l.state === 'PROPOSED') && <Field label={t('grOuApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      {act.status}
      <Async load={lists}>{(rows) => rows.length === 0 ? <p className="muted">{t('fmrNoLists')}</p> : (
        <Table paged caption={t('fmrLists')} head={[t('fmrFigures'), t('fmrBasis'), t('status'), t('actions')]} rows={rows.map((l) => [l.indicators.map((i) => t(name(i))).join('; '), l.basisRef, l.inForce ? <StatusBadge key="s" text={t('grOuInForce')} tone="success" /> : <State key="s" s={l.state} />,
          l.state === 'PROPOSED' && review && !isOwnRequest(l.proposedBy, subject) ? <span key="a" className="row-actions"><button type="button" className="btn small" disabled={!approval.trim() || act.busy} onClick={() => decide(l.listId, 'APPROVE')}>{t('approve')}</button>
            <button type="button" className="btn small" disabled={!approval.trim() || act.busy} onClick={() => decide(l.listId, 'REJECT')}>{t('reject')}</button></span> : ''])} />)}</Async>
      <Pager list={lists} count={lists.data?.length ?? 0} />
    </Section>
  );
}

export function FacilityMalariaRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const base = `${F}/${encodeURIComponent(id ?? '')}`;
  const load = useLoad(() => api<Report>('GET', base), [id]);
  const act = useAction();
  const [current, setCurrent] = useState<Report | null>(null);
  const [reason, setReason] = useState('');
  const v = current?.reportId === id ? current : load.data;
  const decide = async (decision: string) => { const r = await act.run(() => api<Report>('POST', `${base}/decision`, { decision, reason: decision === 'RETURN' ? reason.trim() : null })); if (r) setCurrent(r); };
  return (
    <Page areaKey="programmesMalariaFacility" kind="record" title={t('recordTitle', { area: t('nav.programmesMalariaFacility') })} recordLabel={v ? `${v.facilityCode} ${v.period}` : undefined}>
      <Async load={load}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.facilityCode} · ${v.period}`}>
          {v.state !== 'APPROVED' && <Notice kind="warning" role="note">{t('fmrNotReviewed')}</Notice>}
          {!v.latest && <Notice kind="warning" role="note">{t('fmrReplaced')}</Notice>}
          <dl className="facts">
            <dt>{t('status')}</dt><dd><State s={v.state} /></dd>
            <dt>{t('fmrPeriod')}</dt><dd>{t('fmrFromTo', { from: day(v.from, lang), to: day(v.to, lang) })}</dd>
            <dt>{t('grVersionN')}</dt><dd>{v.version}</dd>
            <dt>{t('fmrNewest')}</dt><dd>{v.newestRecordAt ? when(v.newestRecordAt, lang) : t('dashs.NO_DATA')}</dd>
            <dt>{t('fmrPreparedBy')}</dt><dd>{v.preparedBy}, {when(v.preparedAt, lang)}</dd>
            {v.reviewedBy && v.reviewedAt && <><dt>{t('fmrReviewedBy')}</dt><dd>{v.reviewedBy}, {when(v.reviewedAt, lang)}</dd></>}
            {v.reason && <><dt>{t('fmrReason')}</dt><dd>{v.reason}</dd></>}
            {v.note && <><dt>{t('fmrNote')}</dt><dd>{v.note}</dd></>}
          </dl>
          <Notice kind="info" role="note">{v.exact ? t('fmrExact') : t('fmrRounded', { n: String(v.smallCountThreshold) })}</Notice>
          <Table caption={t('fmrFigures')} head={[t('fmrFigure'), t('sumCount')]} numeric={[1]} rows={v.figures.map((f) => [t(name(f.indicator)), f.value === null ? <span key="n" className="muted">{t(`dashs.${f.status}` as Key)}</span> : f.value.toLocaleString(lang)])} />
          <p className="muted">{t('fmrRules')}</p>
          {v.state === 'APPROVED' && <div className="row-actions"><button type="button" className="btn small" onClick={() => window.print()}>{t('fmrPrint')}</button></div>}
        </Section>
        {v.state === 'PREPARED' && can(`${N}.review`) && (
          <Section title={t('fmrReview')}>
            {isOwnRequest(v.preparedBy, subject) ? <p className="muted">{t('fmrOwn')}</p> : (<>
              <Field label={t('fmrReasonReturn')}>{(fid) => <textarea id={fid} rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />}</Field>
              <div className="row-actions"><button type="button" className="btn small primary" disabled={act.busy} onClick={() => decide('APPROVE')}>{t('fmrApprove')}</button>
                <button type="button" className="btn small" disabled={act.busy || !reason.trim()} onClick={() => decide('RETURN')}>{t('fmrReturn')}</button></div></>)}
          </Section>)}
        {act.status}
        {v.state === 'APPROVED' && <div className="no-print"><Section title={t('fmrExport')}><ReportExport path={`${base}/export`} filename="facility-malaria-report.csv" /></Section></div>}
      </>)}
    </Page>
  );
}
