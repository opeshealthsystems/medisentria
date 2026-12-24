import { useId, useMemo, useState } from 'react';
import { Search, X } from 'lucide-react';
import { PublicShell, usePublicTitle, usePub } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { Icon } from '../components/icons';
import { monitorText, type MonitorKey } from '../monitorText';
import { SignInLink } from '../components/SignInLink';
import { FaqSection, NumberedSteps, useBi } from '../components/PublicSections';
import { DISEASE_GROUPS, DISEASES_TEXT as D, OUTBREAK_STEPS } from '../content/diseases';
import { AREAS, GROUP_ORDER, type AreaDef, type GroupKey } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import './monitor.css';

/** Groups that are not "things we monitor" on this page (the personal home and account area). */
const SKIPPED: readonly GroupKey[] = ['overview'];
const fold = (s: string): string => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');

export function WhatWeMonitor() {
  const { t, lang } = useSession();
  const p = usePub();
  const x = useBi();
  const m = (key: MonitorKey, vars?: Record<string, string | number>) => monitorText(lang, key, vars);
  usePublicTitle(m('mon.title'));
  const [query, setQuery] = useState('');
  const filterId = useId();
  const hintId = useId();

  // Data-driven: every enabled area, grouped in the platform's own order, named and described by the shared dictionary.
  const listed = useMemo(() => AREAS.filter((a) => !SKIPPED.includes(a.group) && a.key !== 'account'), []);
  const nameOf = (a: AreaDef) => t(`nav.${a.key}` as Key);
  const descOf = (a: AreaDef) => t(`desc.${a.key}` as Key);
  const needle = fold(query.trim());
  const visible = needle ? listed.filter((a) => fold(`${nameOf(a)} ${descOf(a)}`).includes(needle)) : listed;
  const groups = GROUP_ORDER.filter((g) => !SKIPPED.includes(g)).map((g) => ({ group: g, items: visible.filter((a) => a.group === g) })).filter((g) => g.items.length > 0);
  const groupTotal = new Set(listed.map((a) => a.group)).size;

  return (
    <PublicShell>
      <PageHero id="mon-title" title={m('mon.title')} lead={m('mon.intro')} art={<RingLines />} caption={m('mon.figCaption')}>
        <dl className="mon-stats">
          <div><dt>{m('mon.statAreas')}</dt><dd className="p-num">{listed.length}</dd></div>
          <div><dt>{m('mon.statGroups')}</dt><dd className="p-num">{groupTotal}</dd></div>
        </dl>
      </PageHero>

      <section className="p-surface-paper p-section" id="diseases" aria-labelledby="mon-diseases">
        <div className="p-container">
          <div className="mk-head"><h2 id="mon-diseases" className="p-h2">{x(D.title)}</h2><p className="p-lead">{x(D.lead)}</p></div>
          <ul className="mk-diseases">
            {DISEASE_GROUPS.map((g) => (
              <li key={g.id}>
                <h3 className="p-h3">{x(g.name)}</h3><p className="p-small p-muted">{x(g.note)}</p>
                <ul className="mk-list">{g.items.map((i) => <li key={i.en}>{x(i)}</li>)}</ul>
              </li>
            ))}
          </ul>
          <p className="mk-notice mk-gap">{x(D.demo)}</p>
        </div>
      </section>

      <section className="p-surface-bone p-section" id="outbreaks" aria-labelledby="mon-outbreaks">
        <div className="p-container">
          <div className="mk-head"><h2 id="mon-outbreaks" className="p-h2">{x(D.outTitle)}</h2><p className="p-lead">{x(D.outLead)}</p></div>
          <NumberedSteps items={OUTBREAK_STEPS} />
        </div>
      </section>

      <div className="p-container mon-layout">
        <aside className="mon-side">
          <div className="mon-filter" role="search" aria-label={m('mon.filterLabel')}>
            <label htmlFor={filterId} className="mon-label">{m('mon.filterLabel')}</label>
            <span className="mon-box">
              <Search size={18} strokeWidth={1.75} aria-hidden="true" focusable="false" />
              <input id={filterId} type="search" value={query} onChange={(e) => setQuery(e.target.value)} aria-describedby={hintId} autoComplete="off" spellCheck={false} />
              {query && <button type="button" className="mon-clear" onClick={() => setQuery('')} aria-label={m('mon.filterClear')}><X size={18} strokeWidth={1.75} aria-hidden="true" focusable="false" /></button>}
            </span>
            <small id={hintId} className="p-muted p-small">{m('mon.filterHint')}</small>
            <p className="p-small p-muted mon-count" role="status" aria-live="polite">{m('mon.results', { shown: visible.length, total: listed.length })}</p>
          </div>
          {groups.length > 0 && (
            <nav className="mon-index" aria-label={m('mon.jumpTo')}>
              <p className="p-kicker">{m('mon.indexNote')}</p>
              <ul>
                {groups.map(({ group, items }) => (
                  <li key={group}><a href={`#mon-${group}`}><span>{t(`group.${group}` as Key)}</span><span className="p-num mon-n">{items.length}</span></a></li>
                ))}
              </ul>
            </nav>
          )}
        </aside>

        <div className="mon-main">
          {groups.length === 0 ? (
            <p className="mon-empty" role="note">{m('mon.empty')}</p>
          ) : groups.map(({ group, items }) => (
            <section key={group} id={`mon-${group}`} className="mon-group" aria-labelledby={`mon-h-${group}`}>
              <header>
                <h2 id={`mon-h-${group}`} className="p-h2">{t(`group.${group}` as Key)}</h2>
                <p className="p-muted mon-blurb">{m(`mon.g.${group}` as MonitorKey)}</p>
              </header>
              <ul className="mon-list">
                {items.map((a) => (
                  <li key={a.key} className="mon-item">
                    <span className="mon-icon"><Icon name={a.icon} size={20} /></span>
                    <div><h3 className="mon-name">{nameOf(a)}</h3><p className="p-muted p-small mon-desc">{descOf(a)}</p></div>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      </div>

      <section className="p-surface-bone" aria-labelledby="mon-note">
        <div className="p-section p-container mon-notes">
          <h2 id="mon-note" className="p-h2">{m('mon.noteTitle')}</h2>
          <ul className="mon-note-list">{(['mon.note1', 'mon.note2', 'mon.note3'] as const).map((k) => <li key={k}>{m(k)}</li>)}</ul>
        </div>
      </section>

      <FaqSection path="/what-we-monitor" />

      <section className="p-surface-ink" aria-labelledby="mon-cta">
        <div className="p-section p-container mon-cta">
          <div><h2 id="mon-cta" className="p-h2">{m('mon.ctaTitle')}</h2><p className="p-muted mon-cta-body">{m('mon.ctaBody')}</p></div>
          <SignInLink className="p-btn p-btn--primary p-on-ink" arrow>{p('pub.signIn')}</SignInLink>
        </div>
      </section>
    </PublicShell>
  );
}
