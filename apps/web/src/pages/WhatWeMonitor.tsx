import { useId, useMemo, useState, type ComponentType } from 'react';
import { Link } from 'react-router-dom';
import { Activity, ArrowRight, Info, LogIn, Network, Package, Scale, Search, Server, Settings, ChartLine, FileText, HandHeart, HeartPulse, Siren, X } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { Icon } from '../components/icons';
import { monitorText, type MonitorKey } from '../monitorText';
import { AREAS, GROUP_ORDER, SIGN_IN_PATH, type AreaDef, type GroupKey } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import './monitor.css';
import { PageHero } from '../components/PageHero';
import { MonitorRings } from '../components/BioArt';

const ART_MONITOR = <MonitorRings size="100%" />;

type IconType = ComponentType<{ size?: number; strokeWidth?: number; 'aria-hidden'?: boolean | 'true'; focusable?: boolean | 'false' }>;
/** Groups that are not "things we monitor" on this page (the personal home and account area). */
const SKIPPED: readonly GroupKey[] = ['overview'];
const GROUP_ICON: Record<GroupKey, IconType> = {
  overview: Activity, surveillance: Activity, programmes: HeartPulse, reports: FileText, analytics: ChartLine, community: HandHeart,
  logistics: Package, emergencies: Siren, governance: Scale, integrations: Network, administration: Settings, operations: Server,
};

const fold = (s: string): string => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');

export function WhatWeMonitor() {
  const { t, lang } = useSession();
  const m = (key: MonitorKey, vars?: Record<string, string | number>) => monitorText(lang, key, vars);
  usePublicTitle(m('mon.title'));
  const [query, setQuery] = useState('');
  const filterId = useId();
  const hintId = useId();

  const listed = useMemo(() => AREAS.filter((a) => !SKIPPED.includes(a.group) && a.key !== 'account'), []);
  const nameOf = (a: AreaDef) => t(`nav.${a.key}` as Key);
  const descOf = (a: AreaDef) => t(`desc.${a.key}` as Key);

  const needle = fold(query.trim());
  const visible = needle ? listed.filter((a) => fold(`${nameOf(a)} ${descOf(a)}`).includes(needle)) : listed;
  const groups = GROUP_ORDER.filter((g) => !SKIPPED.includes(g)).map((g) => ({ group: g, items: visible.filter((a) => a.group === g) })).filter((g) => g.items.length > 0);
  const allGroups = new Set(listed.map((a) => a.group)).size;

  return (
    <PublicShell>
      <PageHero id="mon-title" title={m('mon.title')} lead={m('mon.intro')} art={ART_MONITOR}>
        <p className="mon-summary"><Activity size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" /> <strong>{m('mon.summary', { areas: listed.length, groups: allGroups })}</strong></p>
      </PageHero>

      <section className="band band-alt mon-tools">
        <div className="mon-filter">
          <label htmlFor={filterId}>{m('mon.filterLabel')}</label>
          <div className="mon-filter-row">
            <span className="mon-filter-box">
              <Search size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" />
              <input id={filterId} type="search" value={query} onChange={(e) => setQuery(e.target.value)} aria-describedby={hintId} autoComplete="off" spellCheck={false} />
            </span>
            {query && <button type="button" className="btn" onClick={() => setQuery('')}><X size={16} strokeWidth={1.75} aria-hidden="true" focusable="false" /> {m('mon.filterClear')}</button>}
          </div>
          <small id={hintId} className="muted">{m('mon.filterHint')}</small>
          <p className="mon-count muted" role="status" aria-live="polite">{m('mon.results', { shown: visible.length, total: listed.length })}</p>
        </div>
        {groups.length > 0 && (
          <nav className="mon-jump" aria-label={m('mon.jumpTo')}>
            <h2>{m('mon.jumpTo')}</h2>
            <ul className="chips">
              {groups.map(({ group }) => {
                const I = GROUP_ICON[group];
                return <li key={group}><a className="chip" href={`#mon-${group}`}><I size={16} strokeWidth={1.75} aria-hidden="true" focusable="false" /> {t(`group.${group}` as Key)}</a></li>;
              })}
            </ul>
          </nav>
        )}
      </section>

      {groups.length === 0 ? (
        <section className="band"><p className="notice info" role="note"><Info size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" /> <span>{m('mon.empty')}</span></p></section>
      ) : groups.map(({ group, items }) => {
        const G = GROUP_ICON[group];
        return (
          <section key={group} id={`mon-${group}`} className="band mon-group" aria-labelledby={`mon-h-${group}`}>
            <header className="mon-group-head">
              <span className="icon-tile"><G size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span>
              <div>
                <h2 id={`mon-h-${group}`}>{t(`group.${group}` as Key)}</h2>
                <p className="muted">{m(`mon.g.${group}` as MonitorKey)}</p>
              </div>
            </header>
            <ul className="feature-grid mon-grid">
              {items.map((a) => (
                <li key={a.key} className="card feature">
                  <div className="mon-card-head"><span className="icon-tile"><Icon name={a.icon} size={24} /></span><h3>{nameOf(a)}</h3></div>
                  <p className="muted">{descOf(a)}</p>
                </li>
              ))}
            </ul>
          </section>
        );
      })}

      <section className="band band-alt" aria-labelledby="mon-note">
        <h2 id="mon-note">{m('mon.noteTitle')}</h2>
        <ul className="trust-list">
          {(['mon.note1', 'mon.note2', 'mon.note3'] as const).map((k) => <li key={k}><span className="icon-tile"><Info size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span><span>{m(k)}</span></li>)}
        </ul>
      </section>

      <section className="band cta-band" aria-labelledby="mon-cta">
        <div className="cta-card">
          <div><h2 id="mon-cta">{m('mon.ctaTitle')}</h2><p>{m('mon.ctaBody')}</p></div>
          <Link className="btn hero-primary" to={SIGN_IN_PATH}><LogIn size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" /> {m('mon.ctaButton')} <ArrowRight size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
