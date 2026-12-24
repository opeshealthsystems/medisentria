import { useThreshold } from '../components/useThreshold';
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
import { AreaStrip, BarList, Charts, Entry, Facts, MoreRows, useAreaReport } from '../components/AreaBoard';
import { useAreaNames } from '../components/useAreaNames';
import { loc } from '../format';

interface Line { areaCode: string; ageBand: string; sex: string; population: number | null; ciLower: number | null; ciUpper: number | null; suppressed: boolean; areaName?: string | null }
interface Ver { versionId: string; referenceYear: number; kind: string; projection: boolean; source: string; method: string; projectionMethod: string | null; confidenceLevel: number; supersedesVersionId: string | null; supersessionReason: string | null;
  state: string; superseded: boolean; contentHash: string; lineCount: number; proposedBy: string; proposedAt: string; decidedBy: string | null; lines: Line[]; geographyVersionId: string | null }
interface Lookup { available: boolean; versionId: string | null; referenceYear: number | null; kind: string | null; source: string | null; method: string | null; projectionMethod: string | null; confidenceLevel: number | null; line: Line | null }
interface Rep { totalAreas: number; coveredAreas: number; coveragePercent: number | null; uncoveredAreas: string[]; coveredAreasByYear: Record<string, number>; pendingVersions: number; pendingVersionIds: string[]; approvedVersions: number;
  supersededVersions: number; rejectedVersions: number; staleYears: number; staleVersions: { versionId: string; referenceYear: number; ageYears: number }[]; smallCountThreshold: number }

const P = '/analytics/population';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'neutral') as 'success' | 'danger' | 'neutral';
function State({ x }: { x: Ver }) {
  const { t } = useSession();
  return <span><StatusBadge text={t(`popstate.${x.state}` as Key)} tone={tone(x.state)} /> {x.superseded && <StatusBadge text={t('popReplaced')} tone="warning" />}</span>;
}
function Kind({ k }: { k: string }) { const { t } = useSession(); return <StatusBadge text={t(`popkind.${k}` as Key)} tone={k === 'PROJECTION' ? 'info' : 'neutral'} />; }
const sexText = (t: ReturnType<typeof useSession>['t'], s: string) => t(`popsex.${s}` as Key);
const bandText = (t: ReturnType<typeof useSession>['t'], b: string) => (b === 'all' ? t('popsex.all') : b);

export function PopulationWorkspace() {
  const threshold = useThreshold();
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const list = usePagedList<Ver>(P, 25);
  const report = useAreaReport<Rep>('analyticsPopulation');
  // The newest approved version in use, by place: the totals of all ages and both sexes, largest first.
  const newest = (list.data ?? []).filter((x) => x.state === 'APPROVED' && !x.superseded).sort((a, b) => b.referenceYear - a.referenceYear)[0]?.versionId;
  const current = useLoad(() => (newest ? api<Ver>('GET', `${P}/${newest}`) : Promise.resolve(null)), [newest]).data;
  const lines = (current?.lines ?? []).filter((l) => l.ageBand === 'all' && l.sex === 'all').sort((a, b) => (b.population ?? 0) - (a.population ?? 0));
  const create = useAction();
  const look = useAction();
  const [found, setFound] = useState<Lookup | null>(null);
  const year = new Date().getFullYear();
  const [q, setQ] = useState({ areaCode: '', ageBand: 'all', sex: 'all', year: String(year) });
  const [f, setF] = useState({ referenceYear: String(year - 1), kind: 'ESTIMATE', source: '', method: '', projectionMethod: '', confidenceLevel: '95', supersedesVersionId: '', supersessionReason: '', lines: '' });
  const lookup = async () => {
    setFound(null);
    const r = await look.run(() => api<Lookup>('GET', `${P}/denominator?areaCode=${encodeURIComponent(q.areaCode)}&ageBand=${encodeURIComponent(q.ageBand)}&sex=${q.sex}&year=${encodeURIComponent(q.year)}`));
    setFound(r ?? null);
  };
  const submit = async () => {
    const lines = parseLines(f.lines).map(([areaCode, ageBand, sex, population, ciLower, ciUpper]) => ({ areaCode, ageBand, sex, population: Number(population), ciLower: Number(ciLower), ciUpper: Number(ciUpper) }));
    const body = { ...f, referenceYear: Number(f.referenceYear), confidenceLevel: Number(f.confidenceLevel), projectionMethod: f.kind === 'PROJECTION' ? f.projectionMethod : null,
      supersedesVersionId: f.supersedesVersionId.trim() || null, supersessionReason: f.supersedesVersionId.trim() ? f.supersessionReason : null, lines };
    const versionId = key.forContent(body);
    const v = await create.run(() => api<Ver>('POST', P, { versionId, ...body }));
    if (v) { key.done(); nav(paths.record('analyticsPopulation', v.versionId)); }
  };
  return (
    <Page areaKey="analyticsPopulation" kind="workspace" title={t('nav.analyticsPopulation')} description={t('desc.analyticsPopulation')}>
      <AreaStrip areaKey="analyticsPopulation" report={report} />
      <Charts>
        {current && lines.length > 0 && <BarList title={t('vizPopulationIn', { year: String(current.referenceYear) })} bars={lines.slice(0, 12).map((l) => ({ key: l.areaCode, label: l.areaName ?? l.areaCode, value: l.suppressed ? null : l.population, word: t('popWithheldShort') }))} />}
        {report.data && !report.error && <BarList title={t('vizCoveredByYear')} max={report.data.totalAreas} bars={Object.entries(report.data.coveredAreasByYear ?? {}).map(([y, n]) => ({ key: y, label: y, value: n, text: `${n} / ${report.data!.totalAreas}` }))} />}
      </Charts>
      <Section title={t('popList')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('popNone')}</p> : (
          <Table paged caption={t('popList')} head={[t('popYear'), t('popKind'), t('popSource'), t('popLines'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="y">{x.referenceYear}</strong>, <Kind key="k" k={x.kind} />, x.source, String(x.lineCount), <State key="s" x={x} />, <Link key={x.versionId} className="btn small" to={paths.record('analyticsPopulation', x.versionId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      <Section title={t('popLookup')}>
        <p className="muted">{t('popLookupHelp')}</p>
        <Form busy={look.busy} submitLabel={t('popLookupDo')} onSubmit={lookup}>
          <Field label={t('popArea')}>{(id) => <input id={id} value={q.areaCode} maxLength={60} onChange={(e) => setQ({ ...q, areaCode: e.target.value })} required />}</Field>
          <Field label={t('popBand')} hint={t('popBandHint')}>{(id) => <input id={id} value={q.ageBand} maxLength={10} onChange={(e) => setQ({ ...q, ageBand: e.target.value })} required />}</Field>
          <Field label={t('popSex')}>{(id) => <select id={id} value={q.sex} onChange={(e) => setQ({ ...q, sex: e.target.value })}>{['female', 'male', 'all'].map((s) => <option key={s} value={s}>{sexText(t, s)}</option>)}</select>}</Field>
          <Field label={t('popYear')}>{(id) => <input id={id} type="number" min={1950} max={2100} value={q.year} onChange={(e) => setQ({ ...q, year: e.target.value })} required />}</Field>
        </Form>{look.status}
        {found && (found.available && found.line ? (
          <div role="status">
            <dl className="facts">
              <dt>{t('popPopulation')}</dt><dd>{found.line.suppressed ? t('popWithheld', { n: threshold ?? '…' }) : <strong>{found.line.population}</strong>}</dd>
              {!found.line.suppressed && <><dt>{t('popInterval')}</dt><dd>{found.line.ciLower} – {found.line.ciUpper} ({found.confidenceLevel}%)</dd></>}
              <dt>{t('popKind')}</dt><dd><Kind k={found.kind ?? 'ESTIMATE'} /></dd>
              <dt>{t('popSource')}</dt><dd>{found.source}</dd>
              <dt>{t('popMethod')}</dt><dd>{found.method}</dd>
              {found.projectionMethod && <><dt>{t('popProjMethod')}</dt><dd>{found.projectionMethod}</dd></>}
            </dl>
            {found.versionId && <Link className="btn small" to={paths.record('analyticsPopulation', found.versionId)}>{t('openRecord')}</Link>}
          </div>) : <Notice kind="info" role="note">{t('popNotAvailable')}</Notice>)}
      </Section>
      {can('analytics.population.propose') && (
        <Entry title={t('popCreate')}>
          <p className="muted">{t('popCreateHelp')}</p>
          <Form busy={create.busy} submitLabel={t('popCreateDo')} onSubmit={submit}>
            <Field label={t('popKind')}>{(id) => <select id={id} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value })}>{['ESTIMATE', 'PROJECTION'].map((k) => <option key={k} value={k}>{t(`popkind.${k}` as Key)}</option>)}</select>}</Field>
            <Field label={t('popYear')}>{(id) => <input id={id} type="number" min={1950} max={2100} value={f.referenceYear} onChange={(e) => setF({ ...f, referenceYear: e.target.value })} required />}</Field>
            <Field label={t('popSource')}>{(id) => <input id={id} value={f.source} maxLength={200} onChange={(e) => setF({ ...f, source: e.target.value })} required />}</Field>
            <Field label={t('popMethod')}>{(id) => <textarea id={id} value={f.method} maxLength={500} onChange={(e) => setF({ ...f, method: e.target.value })} required />}</Field>
            {f.kind === 'PROJECTION' && <Field label={t('popProjMethod')}>{(id) => <textarea id={id} value={f.projectionMethod} maxLength={500} onChange={(e) => setF({ ...f, projectionMethod: e.target.value })} required />}</Field>}
            <Field label={t('popConfidence')}>{(id) => <input id={id} type="number" min={50} max={99.9} step="0.1" value={f.confidenceLevel} onChange={(e) => setF({ ...f, confidenceLevel: e.target.value })} required />}</Field>
            <Field label={t('popSupersedes')} hint={t('popSupersedesHint')}>{(id) => <input id={id} value={f.supersedesVersionId} pattern="[0-9a-fA-F-]{36}" onChange={(e) => setF({ ...f, supersedesVersionId: e.target.value })} />}</Field>
            {f.supersedesVersionId.trim() !== '' && <Field label={t('popSupersedesReason')}>{(id) => <input id={id} value={f.supersessionReason} maxLength={300} onChange={(e) => setF({ ...f, supersessionReason: e.target.value })} required />}</Field>}
            <Field label={t('popLinesLabel')} hint={t('popLinesHint')}>{(id) => <textarea id={id} rows={6} value={f.lines} onChange={(e) => setF({ ...f, lines: e.target.value })} required />}</Field>
          </Form>{create.status}
        </Entry>)}
    </Page>
  );
}

export function PopulationRecordPage({ id }: { id?: string }) {
  const threshold = useThreshold();
  const { t, lang, can } = useSession();
  const base = `${P}/${encodeURIComponent(id ?? '')}`;
  const ver = useLoad(() => api<Ver>('GET', base), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Ver | null>(null);
  const [ref, setRef] = useState('');
  const num = (n: number | null) => (n === null ? '—' : n.toLocaleString(loc(lang)));
  const v = cur ?? ver.data;
  const run = async (decision: string) => { const r = await step.run(() => api<Ver>('POST', `${base}/decision`, { decision, approvalRef: ref })); if (r) setCur(r); };
  return (
    <Page areaKey="analyticsPopulation" kind="record" title={t('recordTitle', { area: t('nav.analyticsPopulation') })} recordLabel={v ? `${t(`popkind.${v.kind}` as Key)} ${v.referenceYear}` : undefined}>
      <Async load={ver}>{() => null}</Async>
      {v && (<>
        <Section title={`${t(`popkind.${v.kind}` as Key)} · ${v.referenceYear}`}>
          {v.projection && <Notice kind="warning" role="note">{t('popProjectionNote', { method: v.projectionMethod ?? '' })}</Notice>}
          <Facts items={[{ label: t('status'), value: <State x={v} /> }, { label: t('popSource'), value: v.source }, { label: t('popConfidence'), value: `${v.confidenceLevel} %` }, { label: t('popProposedBy'), value: `${v.proposedBy} · ${when(v.proposedAt, lang)}` }, v.decidedBy && { label: t('popDecidedBy'), value: v.decidedBy },
            v.supersedesVersionId && { label: t('popCorrects'), value: <><Link to={paths.record('analyticsPopulation', v.supersedesVersionId)}>{t('openRecord')}</Link> · {v.supersessionReason}</> },
            { label: t('popMethod'), value: v.method, wide: true }, v.projectionMethod && { label: t('popProjMethod'), value: v.projectionMethod, wide: true }]} />
          {v.state === 'PROPOSED' && can('analytics.population.decide') && (<div className="next-step">
            <Field label={t('popReference')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <div className="row-actions" aria-live="polite">
              <button className="btn small" disabled={!ref || step.busy} onClick={() => run('APPROVE')}>{t('popApprove')}</button>
              <button className="btn small" disabled={!ref || step.busy} onClick={() => run('REJECT')}>{t('reject')}</button>
            </div></div>)}
          {step.status}
          <p className="muted">{t('popVersionNote')}</p>
          <details><summary>{t('vizTechnical')}</summary><p>{t('popHash')}: <code>{v.contentHash}</code></p><p>{t('popGeoVersion')}: <code>{v.geographyVersionId ?? '—'}</code></p></details>
        </Section>
        <Section title={t('popLines')}>
          {(v.lines ?? []).some((l) => l.suppressed) && <Notice kind="info" role="note">{t('popThresholdNote', { n: threshold ?? '…' })}</Notice>}
          <MoreRows rows={v.lines ?? []}>{(shown) => <Table paged numeric={[3, 4, 5]} caption={t('popLines')} head={[t('popArea'), t('popBand'), t('popSex'), t('popPopulation'), t('popLower'), t('popUpper')]}
            rows={shown.map((l) => [l.areaName ?? l.areaCode, bandText(t, l.ageBand), sexText(t, l.sex), l.suppressed ? t('popWithheldShort') : num(l.population), l.suppressed ? '—' : num(l.ciLower), l.suppressed ? '—' : num(l.ciUpper)])} />}</MoreRows>
        </Section>
      </>)}
    </Page>
  );
}

export function PopulationReports() {
  const { t } = useSession();
  const name = useAreaNames();
  const [years, setYears] = useState('5');
  const r = useLoad(() => api<Rep>('GET', `${P}/report?staleYears=${encodeURIComponent(years)}`), [years]);
  return (
    <Page areaKey="analyticsPopulation" kind="reports" title={t('reportsTitle', { area: t('nav.analyticsPopulation') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('popSummary')}>
          <Table caption={t('popSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('popCoverage'), x.totalAreas === 0 ? t('popNoGeography') : `${x.coveredAreas} / ${x.totalAreas} (${x.coveragePercent}%)`],
            [t('popPending'), String(x.pendingVersions)], [t('popApprovedCurrent'), String(x.approvedVersions)], [t('popReplacedCount'), String(x.supersededVersions)], [t('popRejectedCount'), String(x.rejectedVersions)]]} />
          <p className="muted">{t('popThresholdNote', { n: x.smallCountThreshold })}</p>
        </Section>
        <Section title={t('popUncovered')}>
          {(x.uncoveredAreas ?? []).length === 0 ? <p className="muted">{t('popNoneListed')}</p> : <p>{(x.uncoveredAreas ?? []).slice(0, 60).map(name).join(', ')}{(x.uncoveredAreas ?? []).length > 60 ? ` … (${x.uncoveredAreas.length})` : ''}</p>}
        </Section>
        <Section title={t('popStale')}>
          <Field label={t('popStaleYears')}>{(id) => <input id={id} type="number" min={1} max={50} value={years} onChange={(e) => setYears(e.target.value)} />}</Field>
          {(x.staleVersions ?? []).length === 0 ? <p className="muted">{t('popNoneListed')}</p> : (
            <Table caption={t('popStale')} head={[t('popYear'), t('popAge'), t('actions')]}
              rows={(x.staleVersions ?? []).map((s) => [String(s.referenceYear), String(s.ageYears), <Link key={s.versionId} className="btn small" to={paths.record('analyticsPopulation', s.versionId)}>{t('openRecord')}</Link>])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${P}/report/export?staleYears=${encodeURIComponent(years)}`} filename="population-report.csv" />}
    </Page>
  );
}
