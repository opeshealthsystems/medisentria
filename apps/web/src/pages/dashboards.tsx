import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Notice, Section, StatusBadge, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import type { AreaKey } from '../routes';
import type { Key } from '../i18n';
import { useSession } from '../session';
import { AreaTrends, Headline, NEEDS_ACTION, SOURCE_ICON, figureText, isNumber, type Feed, type Figure, type Level, type Row, type View } from './areaFigures';

const tone = (f: string) => (f === 'FRESH' ? 'success' : f === 'STALE' ? 'warning' : 'neutral') as 'success' | 'warning' | 'neutral';

function Fresh({ f }: { f: string }) {
  const { t } = useSession();
  return <StatusBadge text={t(`dashf.${f}` as Key)} tone={tone(f)} />;
}

function Value({ f }: { f: Figure }) {
  const { t, lang } = useSession();
  // A figure is a number only when it is OK. Missing, withheld and not-permitted are words, never a zero.
  if (isNumber(f)) return <dd><span className={`dash-num${NEEDS_ACTION.has(f.key) && f.value > 0 ? ' act' : ''}`}>{figureText(f, lang)}</span></dd>;
  return <dd className="dash-missing">{t(`areas.${f.status}` as Key)}</dd>;
}

/** A facility, a district, or the whole area across the full width: one panel per source, each with its own freshness. */
function Card({ row, whole, folded }: { row: Row; whole?: string; folded?: boolean }) {
  const { t } = useSession();
  const sources = [...new Set(row.figures.map((f) => f.source))];
  const where = [row.district, row.region].filter((x) => x && x !== row.name).join(' · ');
  const heading = whole ?? row.name ?? t('areaUnassigned');
  const panels = (
    <div className="dash-panels">
      {sources.map((s) => {
        const figs = row.figures.filter((f) => f.source === s);
        const denied = figs.every((f) => f.status === 'NOT_PERMITTED');
        const Ic = SOURCE_ICON[s];
        return (
          <section key={s} className="dash-source" aria-label={t(`areasrc.${s}` as Key)}>
            <h4 className="dash-source-head">{Ic && <span className="dash-source-icon"><Ic size={20} aria-hidden="true" focusable="false" /></span>}<span>{t(`areasrc.${s}` as Key)}</span></h4>
            {denied ? <p className="dash-denied">{t('areaNoSource')}</p> : (<>
              <dl className="dash-figs">{figs.map((f) => (<div key={f.key} className="dash-pair"><dt>{t(`areafig.${f.key}` as Key)}</dt><Value f={f} /></div>))}</dl>
              <p className="dash-fresh"><Fresh f={figs[0].freshness} /></p>
            </>)}
          </section>
        );
      })}
    </div>
  );
  return (
    <article className={`dash-card${whole ? ' total' : ''}`} aria-label={heading}>
      <header className="dash-card-head">
        <h3>{heading}</h3>
        {where && !whole && <p className="muted dash-where">{where}</p>}
        {whole && <p className="muted dash-where">{t('areaFacilityCount', { n: String(row.facilities) })}</p>}
      </header>
      {folded ? <details className="dash-more"><summary>{t('dashAllFigures')}</summary>{panels}</details> : panels}
    </article>
  );
}

const COMPARED = ['NOTIFICATIONS_OVERDUE', 'REPORTS_OVERDUE', 'STOCKOUTS', 'COLD_EXCURSIONS_OPEN', 'QUALITY_ISSUES_OPEN', 'IMM_FIRST_DOSE_COVERAGE'];

/** The places side by side. The bar compares places inside one column only; the number is always written. */
function Compare({ rows, level }: { rows: Row[]; level: Level }) {
  const { t, lang } = useSession();
  const keys = COMPARED.filter((k) => rows.some((r) => isNumber(r.figures.find((f) => f.key === k))));
  if (rows.length < 2 || keys.length === 0) return null;
  const top = new Map(keys.map((k) => [k, Math.max(...rows.map((r) => r.figures.find((f) => f.key === k)?.value ?? 0))]));
  return (
    <div className="dash-compare" tabIndex={0} role="region" aria-label={t('dashCompare')}>
      <table>
        <thead><tr><th scope="col">{t(level === 'REGION' ? 'dashx.place' : 'dashPlace')}</th>{keys.map((k) => <th key={k} scope="col">{t(`areafig.${k}` as Key)}</th>)}</tr></thead>
        <tbody>{rows.map((r) => (
          <tr key={r.facilityRef ?? r.code ?? 'none'}><th scope="row">{r.name ?? t('areaUnassigned')}</th>
            {keys.map((k) => {
              const f = r.figures.find((x) => x.key === k);
              const max = top.get(k) ?? 0;
              return <td key={k}>{isNumber(f) ? <span className="dash-bar"><span className="dash-bar-n">{figureText(f, lang)}</span><span className="dash-bar-t" aria-hidden="true"><i className={NEEDS_ACTION.has(k) ? 'act' : undefined} style={{ width: `${max > 0 ? (100 * f.value) / max : 0}%` }} /></span></span>
                : <span className="muted dash-word">{f ? t(`areas.${f.status}` as Key) : '—'}</span>}</td>;
            })}</tr>
        ))}</tbody>
      </table>
    </div>
  );
}

function Feeds({ feeds }: { feeds: Feed[] }) {
  const { t, lang } = useSession();
  return (
    <ul className="dash-feeds">
      {feeds.map((f) => (
        <li key={f.source}><strong>{t(`areasrc.${f.source}` as Key)}</strong>
          <span className="muted">{f.lastReceived ? `${t('areaLastData')}: ${when(f.lastReceived, lang)}` : t('dashNever')}</span><Fresh f={f.freshness} /></li>
      ))}
    </ul>
  );
}

function AreaDashboard({ areaKey, level, url }: { areaKey: AreaKey; level: Level; url: string }) {
  const { t, lang } = useSession();
  const [area, setArea] = useState<string>('');
  // Each answer is tagged with the area asked for: while another area loads, the picker stays and the old figures do not.
  const loaded = useLoad(() => api<View>('GET', area ? `${url}?area=${encodeURIComponent(area)}` : url).then((view) => ({ pick: area, view })), [area], { keepPrevious: true });
  const last = loaded.data?.view;
  const switching = !!loaded.data && loaded.data.pick !== area;
  const d = { data: switching ? null : last, error: loaded.error, loading: loaded.loading || (switching && !loaded.error), reload: loaded.reload };
  return (
    <Page areaKey={areaKey} kind="workspace" title={t(`nav.${areaKey}` as Key)} description={t(`desc.${areaKey}` as Key)}>
      <div className="dash-top">
        {level !== 'FACILITY' && (last?.areas ?? []).length > 1 && (
          <div className="dash-picker"><Field label={t('areaPick')}>{(id) => (
            <select id={id} value={area || (last!.areaCode ?? '')} onChange={(e) => setArea(e.target.value)}>{last!.areas.map((a) => <option key={a.code} value={a.code}>{a.name}</option>)}</select>)}</Field></div>
        )}
        {d.data && <ul className="dash-meta muted">
          <li>{t('dashAsOf', { when: when(d.data.generatedAt, lang) })}</li>
          {level !== 'FACILITY' && <li>{t('areaFacilityCount', { n: String(d.data.facilityCount) })}</li>}
        </ul>}
      </div>
      <Async load={d}>{(v) => { const rows = v.rows ?? []; return (<>
        {(v.feeds ?? []).some((f) => f.freshness !== 'FRESH') && <div className="dash-note"><Notice kind="warning" role="status">{t('areaStale')}</Notice></div>}
        {/* A headline is an aggregate. The area views send one; a facility view has none, so it is shown only when the person holds exactly one facility, where that facility is the whole picture. */}
        {(v.total ?? (level === 'FACILITY' && rows.length === 1 ? rows[0] : null)) && <Headline row={(v.total ?? rows[0])!} />}
        <Section title={t('dashx.trends')}><AreaTrends level={level} area={v.areaCode} /></Section>
        {rows.length > 1 && <Section title={t('dashCompare')}><Compare rows={rows} level={level} /></Section>}
        {v.total && <Section title={t(`areaWhole.${level}` as Key)}><Card row={v.total} whole={v.total.name ?? t(`areaWhole.${level}` as Key)} /></Section>}
        <Section title={t(`areaBreakdown.${level}` as Key)}>
          {rows.length === 0 ? <p className="muted">{t('areaNoRows')}</p> : <div className="dash-list">{rows.map((r) => <Card key={r.facilityRef ?? r.code ?? 'none'} row={r} folded={rows.length > 4} />)}</div>}
          {v.rowsCapped && <p className="muted" role="note">{t('areaCapped')}</p>}
        </Section>
        <Section title={t('dashFeeds')}>
          <Feeds feeds={v.feeds ?? []} />
          <div className="dash-note"><Notice kind="info" role="note">{level === 'FACILITY' ? t('areaNoteFacility') : t('areaNoteArea', { n: String(v.smallCellThreshold) })}</Notice></div>
          {v.tracerVaccine && <p className="muted dash-tracer" role="note">{t('areaTracer', { vaccine: v.tracerVaccine, year: String(v.coverageYear ?? new Date(v.generatedAt).getUTCFullYear()) })}</p>}
        </Section>
      </>); }}</Async>
    </Page>
  );
}

export function DashboardFacilityWorkspace() { return <AreaDashboard areaKey="dashboardFacility" level="FACILITY" url="/dashboard/facility" />; }
export function DashboardDistrictWorkspace() { return <AreaDashboard areaKey="dashboardDistrict" level="DISTRICT" url="/dashboard/district" />; }
export function DashboardRegionWorkspace() { return <AreaDashboard areaKey="dashboardRegion" level="REGION" url="/dashboard/region" />; }
