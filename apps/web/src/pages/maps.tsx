import './pageWidgets.css';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { AreaStrip, Entry, Facts, MoreRows } from '../components/AreaBoard';
import type { Lang } from '../i18n';
import { conditionText, dayRange, dayText, loc, refText } from '../format';
import { today as localToday } from '../format';

interface Cell { areaCode: string; areaName: string; numerator: number | null; denominator: number | null; denominatorRef: string | null; ratePer100k: number | null; reportingFacilities: number; status: string }
interface Snap { snapshotId: string; geographyVersionId: string; geographyAuthorityRef: string; geographyEffectiveFrom: string; level: string; indicatorRef: string; conditionCode: string | null; periodStart: string; periodEnd: string;
  populationYear: number; smallCountThreshold: number; definitionHash: string; contentHash: string; unmappedSignals: number; sourceWatermark: string | null; freshness: string; state: string; createdBy: string; decidedBy: string | null; cells: Cell[] }
interface Geo { versionId: string; authorityRef: string; effectiveFrom: string }
interface Rep { geographies: Geo[]; snapshotsByState: Record<string, number>; cellsByStatus: Record<string, number>; snapshotsWithUnmappedSignals: number; smallCountThreshold: number }

const P = '/analytics/maps';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' || s === 'EXPORTED' ? 'success' : s === 'REJECTED' ? 'danger' : 'neutral') as 'success' | 'danger' | 'neutral';
const num = (n: number | null, lang: string) => (n === null ? '—' : n.toLocaleString(loc(lang)));
const cellTone = (s: string) => (s === 'OK' ? 'success' : s === 'SUPPRESSED' ? 'warning' : 'neutral') as 'success' | 'warning' | 'neutral';

/** Colour bands are relative to the highest shown rate in this snapshot; the tile always states its value in words. */
function band(c: Cell, max: number): string {
  if (c.status !== 'OK' || c.ratePer100k === null) return 'band-none';
  const r = max === 0 ? 0 : c.ratePer100k / max;
  return r > 2 / 3 ? 'band-high' : r > 1 / 3 ? 'band-mid' : 'band-low';
}

function CellText({ c }: { c: Cell }) {
  const { t, lang } = useSession();
  if (c.status === 'OK') return <>{t('mapRateValue', { n: num(c.ratePer100k, lang) })}</>;
  return <>{t(`mapcell.${c.status}` as Key)}</>;
}

/** An area tile map: administrative areas only, no boundaries drawn and no points. Every tile is also a row of the table below it. */
function AreaTiles({ cells }: { cells: Cell[] }) {
  const { t } = useSession();
  const max = Math.max(0, ...cells.map((c) => (c.status === 'OK' && c.ratePer100k !== null ? c.ratePer100k : 0)));
  return (
    <>
      <ul className="map-legend" aria-hidden="true">
        <li><i className="band-low" />{t('mapLegendLow')}</li>
        <li><i className="band-high" />{t('mapLegendHigh')}</li>
        <li><i className="band-none" />{t('mapLegendNone')}</li>
      </ul>
      <ul className="map-tiles" aria-label={t('mapTiles')}>
        {cells.map((c) => (
          <li key={c.areaCode} className={`map-tile ${band(c, max)}`}><strong>{c.areaName}</strong><CellText c={c} /></li>
        ))}
      </ul>
      <p className="muted">{t('mapTilesHelp')}</p>
    </>
  );
}
/** Which disease, by what areas and for what days. */
const title = (x: Snap, t: ReturnType<typeof useSession>['t'], lang: Lang) => [x.conditionCode && conditionText(x.conditionCode, lang), t(`maplevel.${x.level}` as Key), dayRange(x.periodStart, x.periodEnd, lang)].filter(Boolean).join(' · ');

function State({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`mapstate.${s}` as Key)} tone={tone(s)} />; }

export function MapsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Snap>(P, 25);
  // The newest map a second person approved, else the newest one; its areas come with the record itself.
  const pick = ((list.data ?? []).find((x) => x.state !== 'DRAFT' && x.state !== 'REJECTED') ?? list.data?.[0])?.snapshotId;
  const map = useLoad(() => (pick ? api<Snap>('GET', `${P}/${pick}`) : Promise.resolve(null)), [pick]).data;
  const rep = useLoad(() => (can('analytics.maps.report.read') || can('analytics.maps.create') ? api<Rep>('GET', `${P}/report`) : Promise.resolve(null)));
  const create = useAction();
  const today = localToday();
  const [f, setF] = useState({ geographyVersionId: '', level: 'DISTRICT', indicatorRef: 'CASE_SIGNALS_CLASSIFIED', conditionCode: '', periodStart: today.slice(0, 4) + '-01-01', periodEnd: today });
  const submit = async () => {
    const body = { geographyVersionId: f.geographyVersionId || null, level: f.level, indicatorRef: f.indicatorRef, conditionCode: f.conditionCode.trim() || null, periodStart: f.periodStart, periodEnd: f.periodEnd };
    const snapshotId = key.forContent(body);
    const s = await create.run(() => api<Snap>('POST', P, { snapshotId, ...body }));
    if (s) { key.done(); nav(paths.record('analyticsMaps', s.snapshotId)); }
  };
  return (
    <Page areaKey="analyticsMaps" kind="workspace" title={t('nav.analyticsMaps')} description={t('desc.analyticsMaps')}>
      <AreaStrip areaKey="analyticsMaps" report={rep} />
      {map && <Section title={`${t('vizNewestMap')}: ${title(map, t, lang)}`}><AreaTiles cells={map.cells ?? []} /><p className="row-actions"><Link className="btn small" to={paths.record('analyticsMaps', map.snapshotId)}>{t('openRecord')}</Link></p></Section>}
      <Section title={t('mapList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('mapNone')}</p> : (
          <Table paged caption={t('mapList')} head={[t('mwColCondition'), t('mapLevel'), t('mapPeriod'), t('mapGeographyUsed'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="c">{x.conditionCode ? conditionText(x.conditionCode, lang) : t('filterAll')}</strong>, t(`maplevel.${x.level}` as Key), dayRange(x.periodStart, x.periodEnd, lang), `${refText(x.geographyAuthorityRef)} · ${dayText(x.geographyEffectiveFrom, lang)}`, <State key="s" s={x.state} />,
              <Link key={x.snapshotId} className="btn small" to={paths.record('analyticsMaps', x.snapshotId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('analytics.maps.create') && (
        <Entry title={t('mapCreate')}>
          <p className="muted">{t('mapCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('mapCreateDo')} onSubmit={submit}>
            <Field label={t('mapGeography')} hint={t('mapGeographyHint')}>{(id) => (
              <select id={id} value={f.geographyVersionId} onChange={(e) => setF({ ...f, geographyVersionId: e.target.value })}>
                <option value="">{t('mapGeographyLatest')}</option>
                {(rep.data?.geographies ?? []).map((g) => <option key={g.versionId} value={g.versionId}>{`${refText(g.authorityRef)} · ${dayText(g.effectiveFrom, lang)}`}</option>)}
              </select>)}</Field>
            {(rep.loading || rep.error) && <Async load={rep}>{() => null}</Async>}
            <Field label={t('mapLevel')}>{(id) => <select id={id} value={f.level} onChange={(e) => setF({ ...f, level: e.target.value })}>{['REGION', 'DISTRICT', 'HEALTH_AREA'].map((l) => <option key={l} value={l}>{t(`maplevel.${l}` as Key)}</option>)}</select>}</Field>
            <Field label={t('mapIndicator')}>{(id) => <select id={id} value={f.indicatorRef} onChange={(e) => setF({ ...f, indicatorRef: e.target.value })}><option value="CASE_SIGNALS_CLASSIFIED">{t('mapind.CASE_SIGNALS_CLASSIFIED')}</option></select>}</Field>
            <Field label={t('mapCondition')} hint={t('mapConditionHint')}>{(id) => <input id={id} value={f.conditionCode} maxLength={80} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,79}" onChange={(e) => setF({ ...f, conditionCode: e.target.value })} />}</Field>
            <Field label={t('mapPeriodStart')}>{(id) => <input id={id} type="date" value={f.periodStart} onChange={(e) => setF({ ...f, periodStart: e.target.value })} required />}</Field>
            <Field label={t('mapPeriodEnd')}>{(id) => <input id={id} type="date" value={f.periodEnd} onChange={(e) => setF({ ...f, periodEnd: e.target.value })} required />}</Field>
          </Form>{create.status}
        </Entry>)}
    </Page>
  );
}

export function MapsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const base = `${P}/${encodeURIComponent(id ?? '')}`;
  const snap = useLoad(() => api<Snap>('GET', base), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Snap | null>(null);
  const [ref, setRef] = useState('');
  const [recipient, setRecipient] = useState('');
  const v = cur ?? snap.data;
  const decide = async (decision: string) => { const r = await step.run(() => api<Snap>('POST', `${base}/decision`, { decision, approvalRef: ref })); if (r) setCur(r); };
  const release = async () => { const r = await step.run(() => api<Snap>('POST', `${base}/export`, { recipientRef: recipient })); if (r) setCur(r); };
  return (
    <Page areaKey="analyticsMaps" kind="record" title={t('recordTitle', { area: t('nav.analyticsMaps') })} recordLabel={v ? `${t(`maplevel.${v.level}` as Key)} ${dayText(v.periodStart, lang)}` : undefined}>
      <Async load={snap}>{() => null}</Async>
      {v && (<>
        <Section title={title(v, t, lang)}>
          <Facts items={[{ label: t('status'), value: <State s={v.state} /> }, { label: t('mapIndicator'), value: t(`mapind.${v.indicatorRef}` as Key) }, { label: t('mapGeographyUsed'), value: `${refText(v.geographyAuthorityRef)} · ${dayText(v.geographyEffectiveFrom, lang)}` }, { label: t('mapPopulationYear'), value: v.populationYear },
            { label: t('mapFreshness'), value: `${t(`mapfresh.${v.freshness}` as Key)}${v.sourceWatermark ? ` · ${when(v.sourceWatermark, lang)}` : ''}` }, { label: t('mapUnmapped'), value: v.unmappedSignals }, { label: t('mapPreparedBy'), value: v.createdBy }, v.decidedBy && { label: t('mapDecidedBy'), value: v.decidedBy }]} />
          {v.state === 'DRAFT' && can('analytics.maps.decide') && (<div className="next-step">
            <Field label={t('mapReference')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions" aria-live="polite">
              <button className="btn small" disabled={!ref || step.busy} onClick={() => decide('APPROVE')}>{t('mapApprove')}</button>
              <button className="btn small" disabled={!ref || step.busy} onClick={() => decide('REJECT')}>{t('reject')}</button>
            </div></div>)}
          {v.state === 'APPROVED' && can('analytics.maps.export') && (<div className="next-step">
            <Field label={t('mapRecipient')} hint={t('mapRecipientHint')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions" aria-live="polite"><button className="btn small" disabled={!recipient || step.busy} onClick={release}>{t('mapRelease')}</button></div></div>)}
          {step.status}
        </Section>
        <Section title={t('mapTiles')}><AreaTiles cells={v.cells ?? []} /></Section>
        <Section title={t('mapRates')}>
          <MoreRows rows={v.cells ?? []}>{(shown) => <Table paged numeric={[1, 2, 3, 4]} caption={t('mapRates')} head={[t('mapArea'), t('mapCases'), t('mapPopulation'), t('mapRate'), t('mapFacilities'), t('status')]}
            rows={shown.map((c) => [<strong key="a">{c.areaName}</strong>, num(c.numerator, lang), num(c.denominator, lang), num(c.ratePer100k, lang), String(c.reportingFacilities),
              <StatusBadge key="b" text={t(`mapcell.${c.status}` as Key)} tone={cellTone(c.status)} />])} />}</MoreRows>
          <p className="muted">{t('mapThresholdNote', { n: v.smallCountThreshold })} {t('mapNoPins')}</p>
          <details><summary>{t('vizTechnical')}</summary><p>{t('mapHash')}: <code>{v.contentHash}</code></p><p>{t('mapGeographyUsed')}: <code>{v.geographyVersionId}</code></p></details>
        </Section>
      </>)}
    </Page>
  );
}

export function MapsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${P}/report`));
  return (
    <Page areaKey="analyticsMaps" kind="reports" title={t('reportsTitle', { area: t('nav.analyticsMaps') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('mapSummary')}>
          <Table caption={t('mapSummary')} head={[t('mapMeasure'), t('sumValue')]} numeric={[1]} rows={[
            ...Object.entries(x.snapshotsByState ?? {}).map(([k, n]) => [t(`mapstate.${k}` as Key), String(n)]),
            ...Object.entries(x.cellsByStatus ?? {}).map(([k, n]) => [t(`mapcell.${k}` as Key), String(n)]),
            [t('mapUnmappedSnapshots'), String(x.snapshotsWithUnmappedSignals)]]} />
          <p className="muted">{t('mapThresholdNote', { n: x.smallCountThreshold })}</p>
        </Section>
        <Section title={t('mapPublishedGeo')}>
          {(x.geographies ?? []).length === 0 ? <p className="muted">{t('mapNoGeography')}</p> : (
            <Table caption={t('mapPublishedGeo')} head={[t('mapGeographyUsed'), t('mapEffectiveFrom')]} rows={(x.geographies ?? []).map((g) => [g.authorityRef, g.effectiveFrom])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${P}/report/export`} filename="maps-report.csv" />}
    </Page>
  );
}
