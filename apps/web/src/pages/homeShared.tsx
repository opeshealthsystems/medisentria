import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, CheckCircle2, RefreshCw } from 'lucide-react';
import { Banner, ErrorLine, NotAvailable, Skeleton, StatusPill, type Tone } from '../components/pattern/kit';
import { useSession } from '../session';
import './homes.css';
import { loc } from '../format';
import { About } from '../components/ui';

/** Building blocks shared by the Administrator and Auditor homes. Same frame and classes as My work (.mw-*). */
export interface LoadState { loading: boolean; error: string | null; reload: () => void }

/** A figure is a number only when the server returned one; anything else is the words "Not available", never 0. */
export const num = (v: unknown): number | undefined => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);

export function Figure({ value, state, unit }: { value: number | undefined; state: LoadState; unit?: string }) {
  const { t } = useSession();
  if (state.error) return <NotAvailable>{t('mwNA')}</NotAvailable>;
  if (state.loading) return <Skeleton w={64} h={32} />;
  if (value === undefined) return <NotAvailable>{t('mwNA')}</NotAvailable>;
  return <>{value}{unit ?? ''}</>;
}

export interface Kpi { key: string; icon: ReactNode; tone: Tone; label: string; value: ReactNode; to?: string }
export function KpiGrid({ kpis, label }: { kpis: Kpi[]; label: string }) {
  if (kpis.length === 0) return null;
  return (
    <section className="mw-gap" aria-label={label}>
      <ul className={`mw-kpis${kpis.length > 5 ? ' mw-kpis--tight' : ''}`}>{kpis.map((k) => {
        const body = (
          <>
            <span className={`mw-dot mw-dot--${k.tone}`} aria-hidden="true">{k.icon}</span>
            {k.to && <ArrowRight className="mw-kpi-go" size={16} aria-hidden="true" focusable="false" />}
            <span className="mw-kpi-body"><span className="mc-small mc-muted">{k.label}</span><span className="mw-num">{k.value}</span></span>
          </>
        );
        return <li key={k.key}>{k.to ? <Link className="mc-card mw-kpi mw-kpi--link" to={k.to}>{body}</Link> : <div className="mc-card mw-kpi">{body}</div>}</li>;
      })}</ul>
    </section>
  );
}

export interface Row { key: string; label: string; value: ReactNode }
export interface Section { chart?: ReactNode; key: string; title: string; show: boolean; state: LoadState; rows: Row[]; to?: string; toLabel: string; empty?: string }

export function SectionCard({ s }: { s: Section }) {
  const { t } = useSession();
  const id = `hm-${s.key}`;
  return (
    <section className="mc-card" aria-labelledby={id}>
      <div className="mc-card-head"><h2 id={id} className="mc-h2">{s.title}</h2>{s.to && <Link className="mc-btn" to={s.to}>{s.toLabel}</Link>}</div>
      {s.state.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={s.state.reload} />
        : s.state.loading ? <Skeleton h={80} />
        : s.rows.length === 0 ? <p className="mc-muted">{s.empty ?? t('hmEmpty')}</p>
        : <dl className="hm-rows">{s.rows.map((r) => <div key={r.key}><dt className="mc-small mc-muted">{r.label}</dt><dd>{r.value}</dd></div>)}</dl>}
      {!s.state.error && !s.state.loading && s.chart}
    </section>
  );
}

export interface Attention { key: string; tone: Tone; label: string; n: number; to?: string }
export function AttentionCard({ items, ready, error, partial, unknown, title, none }: { items: Attention[]; ready: boolean; error: boolean; partial: boolean; unknown?: boolean; title: string; none: string }) {
  const { t } = useSession();
  return (
    <section className="mc-card" aria-labelledby="hm-att-h">
      <div className="mc-card-head"><h2 id="hm-att-h" className="mc-h2">{title}</h2></div>
      {error ? <p><NotAvailable>{t('mwNA')}</NotAvailable></p> : !ready ? <Skeleton h={56} />
        : items.length === 0 && (partial || unknown) ? <p className="mc-muted">{t(partial ? 'hmAttPartial' : 'hmAttUnknown')}</p>
        : items.length === 0 ? <p className="mw-ok"><CheckCircle2 size={20} aria-hidden="true" focusable="false" />{none}</p> : (
          <ul className="mw-att">{items.map((a) => (
            <li key={a.key}><div><strong>{a.label}</strong><StatusPill tone={a.tone}>{a.n}</StatusPill></div>{a.to && <Link className="mc-btn" to={a.to}>{t('mwOpen')}</Link>}</li>
          ))}</ul>
        )}
      {!error && ready && (partial || unknown) && items.length > 0 && <p className="mc-small mc-muted">{t(partial ? 'hmAttPartial' : 'hmAttUnknown')}</p>}
    </section>
  );
}

/** Page frame: title, lead, refresh, partial-failure banner, the no-access state. */
export function HomeFrame({ title, lead, anyAllowed, partial, onRefresh, updated, children }: { title: string; lead: string; anyAllowed: boolean; partial: boolean; onRefresh: () => void; updated: Date | null; children: ReactNode }) {
  const { t, lang } = useSession();
  useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
  const [busy, setBusy] = useState(false);
  useEffect(() => { setBusy(false); }, [updated]);
  const time = updated ? updated.toLocaleTimeString(loc(lang), { hour: '2-digit', minute: '2-digit' }) : null;
  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{title}</h1><About text={lead} /></div>
        <div className="mw-tools">
          <span className="mc-small mc-muted" role="status">{busy ? t('mwRefreshing') : time ? t('mwUpdated', { time }) : ''}</span>
          <button type="button" className="mc-btn mw-icon-btn" aria-label={t('mwRefresh')} title={t('mwRefresh')} disabled={busy} onClick={() => { setBusy(true); onRefresh(); window.setTimeout(() => setBusy(false), 1500); }}><RefreshCw size={20} aria-hidden="true" focusable="false" /></button>
        </div>
      </header>
      {!anyAllowed ? <div className="mc-card"><p className="mc-muted">{t('mwForbidden')}</p></div> : (
        <>
          {partial && <Banner tone="warning">{t('mwPartial')}</Banner>}
          {children}
        </>
      )}
    </div>
  );
}
