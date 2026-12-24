import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Search, X } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, HelixLines } from '../components/PageHero';
import { useSession } from '../session';
import { SignInLink } from '../components/SignInLink';
import { PUBLIC_PATHS } from '../routes';
import { AUDIENCE_GROUP_IDS, AUDIENCE_ROLES, audienceRoleCount, type AudienceGroupId } from '../audience';
import { audienceText, type AudienceKey } from '../audienceText';
import { label, ROLE_LABELS } from '../labels';
import './audience.css';

/** Lower case without accents, so "sage-femme" and "Sage-Femme" and "sage femme" all match. */
const fold = (s: string): string => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[-_]/g, ' ');
const pad = (n: number): string => String(n).padStart(2, '0');

export function WhoItIsFor() {
  const { lang } = useSession();
  const a = (k: AudienceKey, v?: Record<string, string | number>) => audienceText(lang, k, v);
  usePublicTitle(a('aud.title'));
  const [query, setQuery] = useState('');
  const text = (id: AudienceGroupId) => ({ name: a(`aud.g.${id}.name` as AudienceKey), does: a(`aud.g.${id}.does` as AudienceKey), sees: a(`aud.g.${id}.sees` as AudienceKey) });

  const shown = useMemo(() => {
    const q = fold(query.trim());
    return AUDIENCE_GROUP_IDS.map((id, index) => {
      const roles = AUDIENCE_ROLES[id].map((r) => ({ key: r, name: label(ROLE_LABELS, r, lang) }));
      if (!q) return { id, index, roles };
      const t = text(id);
      if (fold(`${t.name} ${t.does} ${t.sees}`).includes(q)) return { id, index, roles };
      const hits = roles.filter((r) => fold(r.name).includes(q));
      return hits.length ? { id, index, roles: hits } : null;
    }).filter((g): g is { id: AudienceGroupId; index: number; roles: { key: string; name: string }[] } => g !== null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, lang]);

  return (
    <PublicShell>
      <PageHero id="aud-title" title={a('aud.title')} lead={a('aud.lead')} art={<HelixLines />} caption={a('aud.figCaption')} />

      <section className="p-surface-bone p-section--tight wi-tools" aria-labelledby="wi-tools-title">
        <div className="p-container p-grid-12">
          <div className="p-col-5-lg wi-search">
            <h2 id="wi-tools-title" className="wi-label">{a('aud.filterLabel')}</h2>
            <div className="wi-search-row">
              <Search size={20} aria-hidden="true" focusable="false" className="wi-search-icon" />
              <input id="wi-q" type="search" value={query} onChange={(e) => setQuery(e.target.value)} autoComplete="off" spellCheck={false}
                aria-labelledby="wi-tools-title" aria-describedby="wi-q-hint wi-status" />
              {query && <button type="button" className="wi-clear" onClick={() => setQuery('')}><X size={20} aria-hidden="true" focusable="false" /><span className="sr-only">{a('aud.clear')}</span></button>}
            </div>
            <p id="wi-q-hint" className="p-small p-muted">{a('aud.filterHint')}</p>
            <p id="wi-status" className="p-small wi-status p-num" role="status" aria-live="polite">
              {query.trim() ? a('aud.shown', { n: shown.length, total: AUDIENCE_GROUP_IDS.length }) : a('aud.counts', { groups: AUDIENCE_GROUP_IDS.length, roles: audienceRoleCount() })}
            </p>
          </div>
          {shown.length > 0 && (
            <nav className="p-col-7-lg wi-jump" aria-labelledby="wi-jump-title">
              <h2 id="wi-jump-title" className="wi-label">{a('aud.jump')}</h2>
              <ol>{shown.map(({ id, index }) => <li key={id}><a href={`#aud-${id}`}><span className="wi-index p-num" aria-hidden="true">{pad(index + 1)}</span>{text(id).name}</a></li>)}</ol>
            </nav>
          )}
        </div>
      </section>

      <div className="p-surface-paper p-section">
        <div className="p-container">
          {shown.length === 0 ? (
            <div className="wi-empty"><p className="p-lead">{a('aud.empty')}</p><button type="button" className="p-btn p-btn--ghost" onClick={() => setQuery('')}>{a('aud.clear')}</button></div>
          ) : (
            <ol className="wi-list">
              {shown.map(({ id, index, roles }) => {
                const t = text(id);
                return (
                  <li key={id} id={`aud-${id}`} className="wi-group">
                    <div className="wi-head">
                      <span className="wi-index wi-index--big p-num" aria-hidden="true">{pad(index + 1)}</span>
                      <h3 className="p-h3">{t.name}</h3>
                    </div>
                    <div className="wi-body">
                      <p>{t.does}</p>
                      <p className="wi-sees"><span className="wi-label">{a('aud.seesTitle')}</span>{t.sees}</p>
                      <div>
                        <p className="wi-label">{a('aud.rolesTitle')} · {roles.length === 1 ? a('aud.rolesCountOne') : a('aud.rolesCount', { n: roles.length })}</p>
                        <ul className="wi-roles">{roles.map((r) => <li key={r.key}>{r.name}</li>)}</ul>
                      </div>
                    </div>
                  </li>
                );
              })}
            </ol>
          )}
          <p className="p-small p-muted wi-note">{a('aud.systemsNote')}</p>
        </div>
      </div>

      <section className="p-surface-bone p-section" aria-labelledby="wi-safe">
        <div className="p-container p-grid-12">
          <h2 id="wi-safe" className="p-h2 p-col-4-lg">{a('aud.safeTitle')}</h2>
          <ol className="wi-safe p-col-8-lg">
            {([1, 2, 3, 4] as const).map((n) => <li key={n}><span className="wi-num p-num" aria-hidden="true">{pad(n)}</span><p>{a(`aud.safe${n}` as AudienceKey)}</p></li>)}
          </ol>
        </div>
      </section>

      <section className="p-surface-ink p-section" aria-labelledby="wi-access">
        <div className="p-container wi-cta">
          <div className="wi-stack">
            <h2 id="wi-access" className="p-h2">{a('aud.accessTitle')}</h2>
            <p className="p-lead p-muted">{a('aud.accessBody')}</p>
          </div>
          <div className="wi-cta-actions">
            <Link className="p-btn p-btn--primary p-on-ink" to={PUBLIC_PATHS.access}>{a('aud.accessCta')} <ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
            <SignInLink className="p-btn p-btn--ghost p-on-ink">{a('aud.signIn')}</SignInLink>
          </div>
        </div>
      </section>
    </PublicShell>
  );
}
