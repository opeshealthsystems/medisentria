import { useEffect, useRef, useState } from 'react';
import { Activity, AlertOctagon, BellRing, ClipboardCheck, IdCard, Package, ScrollText, Send, Syringe, Thermometer, type LucideIcon } from 'lucide-react';
import { api } from '../api';
import { KpiCard, Notice } from '../components/ui';
import { Trend, type TrendPoint } from '../components/Trend';
import { useLoad } from '../components/useLoad';
import { loc } from '../format';
import type { Key } from '../i18n';
import { useSession } from '../session';
import './dashboards.css';

export interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
export interface Row { code: string | null; name: string | null; level: string; facilityRef: string | null; district: string | null; region: string | null; facilities: number; figures: Figure[] }
export interface Feed { source: string; lastReceived: string | null; freshness: string }
export type Level = 'FACILITY' | 'DISTRICT' | 'REGION';
export interface View { level: Level; areaCode: string | null; areaName: string | null; areas: { code: string; name: string }[]; rows: Row[]; total: Row | null; feeds: Feed[]; smallCellThreshold: number; rowsCapped: boolean; facilityCount: number; generatedAt: string; tracerVaccine: string | null; coverageYear: number | null }
export interface Measure { key: string; source: string; freshness: string; trend: TrendPoint[] }

export const SOURCE_ICON: Record<string, LucideIcon> = { SURVEILLANCE: Activity, REPORTING: Send, STOCK: Package, QUALITY: ClipboardCheck, COLD_CHAIN: Thermometer, MORTALITY: ScrollText, CIVIL: IdCard, IMMUNISATION: Syringe };
/** Percentages arrive as tenths of a percent. */
const PERCENT = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
/** Figures where anything above zero needs somebody to act. */
export const NEEDS_ACTION = new Set(['NOTIFICATIONS_OVERDUE', 'REPORTS_OVERDUE', 'STOCKOUTS', 'COLD_EXCURSIONS_OPEN', 'CIVIL_NOTICES_REJECTED']);
export const isNumber = (f: Figure | undefined): f is Figure & { value: number } => !!f && f.status === 'OK' && f.value !== null;
export const figureText = (f: Figure & { value: number }, lang: string): string =>
  PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(loc(lang), { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(loc(lang));

const HEADLINE: { key: string; icon: LucideIcon }[] = [
  { key: 'NOTIFICATIONS_OVERDUE', icon: BellRing }, { key: 'REPORTS_OVERDUE', icon: AlertOctagon }, { key: 'STOCKOUTS', icon: Package }, { key: 'COLD_EXCURSIONS_OPEN', icon: Thermometer },
  { key: 'SIGNALS_AWAITING', icon: Activity }, { key: 'QUALITY_ISSUES_OPEN', icon: ClipboardCheck }, { key: 'IMM_FIRST_DOSE_COVERAGE', icon: Syringe }, { key: 'IMM_DROPOUT', icon: Syringe },
];

/** The figures that matter first, from the whole area (or the one facility). Numbers only when OK; anything else is a word, never a zero. Sources the person may not read are left out. */
export function Headline({ row }: { row: Row }) {
  const { t, lang } = useSession();
  const items = HEADLINE.map((h) => ({ h, f: row.figures.find((x) => x.key === h.key) })).filter((x): x is { h: (typeof HEADLINE)[number]; f: Figure } => !!x.f && x.f.status !== 'NOT_PERMITTED')
    .sort((a, b) => Number(isNumber(b.f)) - Number(isNumber(a.f))); // what can be read comes before what is withheld or missing
  if (items.length === 0) return null;
  return (
    <ul className="dash-headline" aria-label={t('dashHeadline')}>
      {items.map(({ h, f }) => {
        const ok = isNumber(f);
        const tone = !ok ? 'neutral' : NEEDS_ACTION.has(f.key) ? (f.value > 0 ? 'danger' : 'success') : f.key === 'SIGNALS_AWAITING' || f.key === 'QUALITY_ISSUES_OPEN' ? (f.value > 0 ? 'warning' : 'success') : 'info';
        const Ic = h.icon;
        return <li key={f.key}><KpiCard label={t(`areafig.${f.key}` as Key)} value={ok ? figureText(f, lang) : ''} tone={tone} unavailable={ok ? undefined : t(`areas.${f.status}` as Key)} icon={<Ic size={20} aria-hidden="true" focusable="false" />} /></li>;
      })}
    </ul>
  );
}

/** One small chart per measure. Charts without a single month of figures are not drawn. */
export function TrendGrid({ measures, limit }: { measures: Measure[]; limit?: number }) {
  const { t } = useSession();
  const shown = measures.filter((m) => (m.trend ?? []).some((p) => p.status === 'OK' && (p.value ?? 0) > 0)).slice(0, limit);
  if (shown.length === 0) return <p className="muted">{t('dashNoTrend')}</p>;
  return <div className="trend-grid">{shown.map((m) => <Trend key={m.key} trend={m.trend} name={t((m.key === 'IMMUNISATION_ACTIVE_DOSES' ? 'dashx.IMMUNISATION_ACTIVE_DOSES' : `gri.${m.key}`) as Key)} />)}</div>;
}

/** Twelve months for a facility person, a district or a region. */
export function AreaTrends({ level, area, limit }: { level: Level; area: string | null; limit?: number }) {
  const { t } = useSession();
  const load = useLoad(() => api<{ measures?: Measure[] }>('GET', `/dashboard/trends?level=${level}${area ? `&area=${encodeURIComponent(area)}` : ''}`), [level, area]);
  if (load.error) return <Notice kind="info">{load.error}</Notice>;
  if (!load.data) return <p className="muted" role="status">{t('loading')}</p>;
  return <TrendGrid measures={Array.isArray(load.data.measures) ? load.data.measures : []} limit={limit} />;
}

/** True once the element has come close to the visible part of the page, so a long page does not ask for everything at once. */
export function useSeen<T extends Element>(): [React.RefObject<T | null>, boolean] {
  const ref = useRef<T | null>(null);
  const [seen, setSeen] = useState(false);
  useEffect(() => {
    const el = ref.current;
    if (!el || seen) return;
    if (typeof IntersectionObserver === 'undefined') { setSeen(true); return; }
    const o = new IntersectionObserver((es) => { if (es.some((e) => e.isIntersecting)) setSeen(true); }, { rootMargin: '300px' });
    o.observe(el);
    return () => o.disconnect();
  }, [seen]);
  return [ref, seen];
}
