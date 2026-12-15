import { useState } from 'react';
import { api } from '../api';
import { Async, Field, Notice, Section, StatusBadge, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import type { AreaKey } from '../routes';
import { useSession } from '../session';
import './dashboards.css';

interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
interface Row { code: string | null; name: string | null; level: string; facilityRef: string | null; district: string | null; region: string | null; facilities: number; figures: Figure[] }
interface Feed { source: string; lastReceived: string | null; freshness: string }
interface View { level: 'FACILITY' | 'DISTRICT' | 'REGION'; areaCode: string | null; areaName: string | null; areas: { code: string; name: string }[]; rows: Row[]; total: Row | null; feeds: Feed[]; smallCellThreshold: number; rowsCapped: boolean; facilityCount: number; generatedAt: string; tracerVaccine: string | null; coverageYear: number | null }

type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
/** Percentages arrive as tenths of a percent. */
const PERCENT = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
const tone = (f: string) => (f === 'FRESH' ? 'success' : f === 'STALE' ? 'warning' : 'neutral') as 'success' | 'warning' | 'neutral';

function Fresh({ f }: { f: string }) {
  const { t } = useSession();
  return <StatusBadge text={t(`dashf.${f}` as Key)} tone={tone(f)} />;
}

function Value({ f }: { f: Figure }) {
  const { t, lang } = useSession();
  // A figure is a number only when it is OK. Missing, withheld and not-permitted are words, never a zero.
  if (f.status === 'OK' && f.value !== null) {
    const shown = PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(lang);
    return <dd><span className="dash-num">{shown}</span></dd>;
  }
  return <dd className="dash-missing">{t(`areas.${f.status}` as Key)}</dd>;
}

/** One card: a facility, a district, or the whole area. Figures are grouped by their source, each group with its own freshness. */
function Card({ row, whole }: { row: Row; whole?: string }) {
  const { t } = useSession();
  const sources = [...new Set(row.figures.map((f) => f.source))];
  const where = [row.district, row.region].filter(Boolean).join(' · ');
  const heading = whole ?? row.name ?? t('areaUnassigned');
  return (
    <article className={`dash-card${whole ? ' total' : ''}`} aria-label={heading}>
      <h3>{heading}</h3>
      {where && !whole && <p className="muted dash-where">{where}</p>}
      {whole && row.name && <p className="muted dash-where">{row.name} · {t('areaFacilityCount', { n: String(row.facilities) })}</p>}
      {sources.map((s) => {
        const figs = row.figures.filter((f) => f.source === s);
        const denied = figs.every((f) => f.status === 'NOT_PERMITTED');
        return (
          <section key={s} className="dash-source" aria-label={t(`areasrc.${s}` as Key)}>
            <h4 className="dash-source-head"><span>{t(`areasrc.${s}` as Key)}</span>{!denied && <Fresh f={figs[0].freshness} />}</h4>
            {denied ? <p className="dash-denied">{t('areaNoSource')}</p> : (
              <dl className="dash-figs">{figs.map((f) => (<div key={f.key} className="dash-pair"><dt>{t(`areafig.${f.key}` as Key)}</dt><Value f={f} /></div>))}</dl>
            )}
          </section>
        );
      })}
    </article>
  );
}

function Feeds({ feeds }: { feeds: Feed[] }) {
  const { t, lang } = useSession();
  return (
    <ul className="dash-feeds">
      {feeds.map((f) => (
        <li key={f.source}><span>{t(`areasrc.${f.source}` as Key)}</span>
          <span className="muted">{f.lastReceived ? `${t('areaLastData')}: ${when(f.lastReceived, lang)}` : t('dashNever')}</span><Fresh f={f.freshness} /></li>
      ))}
    </ul>
  );
}

function AreaDashboard({ areaKey, level, url }: { areaKey: AreaKey; level: View['level']; url: string }) {
  const { t, lang } = useSession();
  const [area, setArea] = useState<string>('');
  const d = useLoad(() => api<View>('GET', area ? `${url}?area=${encodeURIComponent(area)}` : url), [area]);
  return (
    <Page areaKey={areaKey} kind="workspace" title={t(`nav.${areaKey}` as Key)} description={t(`desc.${areaKey}` as Key)}>
      <Async load={d}>{(v) => (<>
        <div className="dash-note"><Notice kind="info" role="note">{level === 'FACILITY' ? t('areaNoteFacility') : t('areaNoteArea', { n: String(v.smallCellThreshold) })}</Notice></div>
        {(v.feeds ?? []).some((f) => f.freshness !== 'FRESH') && <div className="dash-note"><Notice kind="warning" role="status">{t('areaStale')}</Notice></div>}
        {level !== 'FACILITY' && (v.areas ?? []).length > 1 && (
          <div className="dash-picker"><Field label={t('areaPick')}>{(id) => (
            <select id={id} value={v.areaCode ?? ''} onChange={(e) => setArea(e.target.value)}>{v.areas.map((a) => <option key={a.code} value={a.code}>{a.name}</option>)}</select>)}</Field></div>
        )}
        <ul className="dash-meta muted">
          <li>{t('dashAsOf', { when: when(v.generatedAt, lang) })}</li>
          {level !== 'FACILITY' && <li>{t('areaFacilityCount', { n: String(v.facilityCount) })}</li>}
        </ul>
        {v.tracerVaccine && <p className="muted dash-tracer" role="note">{t('areaTracer', { vaccine: v.tracerVaccine, year: String(v.coverageYear ?? new Date(v.generatedAt).getUTCFullYear()) })}</p>}
        {v.total && <Section title={t(`areaWhole.${level}` as Key)}><div className="dash-grid"><Card row={v.total} whole={v.total.name ?? t(`areaWhole.${level}` as Key)} /></div></Section>}
        <Section title={t(`areaBreakdown.${level}` as Key)}>
          {(v.rows ?? []).length === 0 ? <p className="muted">{t('areaNoRows')}</p> : <div className="dash-grid">{v.rows.map((r) => <Card key={r.facilityRef ?? r.code ?? 'none'} row={r} />)}</div>}
          {v.rowsCapped && <p className="muted" role="note">{t('areaCapped')}</p>}
        </Section>
        <Section title={t('dashFeeds')}><Feeds feeds={v.feeds ?? []} /></Section>
      </>)}</Async>
    </Page>
  );
}

export function DashboardFacilityWorkspace() { return <AreaDashboard areaKey="dashboardFacility" level="FACILITY" url="/dashboard/facility" />; }
export function DashboardDistrictWorkspace() { return <AreaDashboard areaKey="dashboardDistrict" level="DISTRICT" url="/dashboard/district" />; }
export function DashboardRegionWorkspace() { return <AreaDashboard areaKey="dashboardRegion" level="REGION" url="/dashboard/region" />; }
