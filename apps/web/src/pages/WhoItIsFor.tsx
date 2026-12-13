import { useMemo, useState, type ComponentType } from 'react';
import { Link } from 'react-router-dom';
import { Activity, ArrowRight, Eye, FlaskConical, Hospital, KeyRound, Landmark, Lock, Map as MapIcon, Network, Package, ScrollText, Scale, Search, ServerCog, ShieldCheck, Siren, Smartphone, Stethoscope, UserCheck, ChartColumn, X } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { SIGN_IN_PATH } from '../routes';
import { AUDIENCE_GROUP_IDS, AUDIENCE_ROLES, audienceRoleCount, type AudienceGroupId } from '../audience';
import { audienceText, type AudienceKey } from '../audienceText';
import { label, ROLE_LABELS } from '../labels';
import './audience.css';
import { PageHero } from '../components/PageHero';
import { PathogenField } from '../components/BioArt';

const ART_AUDIENCE = <PathogenField />;

type IconType = ComponentType<{ size?: number; strokeWidth?: number; 'aria-hidden'?: boolean; focusable?: boolean }>;
const ICONS: Record<AudienceGroupId, IconType> = {
  national: Landmark, districts: MapIcon, facilities: Hospital, clinical: Stethoscope, response: Siren, community: Smartphone, labs: FlaskConical,
  supplies: Package, civil: ScrollText, analytics: ChartColumn, registry: Network, governance: Scale, operations: ServerCog,
};
const SAFE_ICONS: IconType[] = [Lock, UserCheck, KeyRound, Activity, ScrollText, Eye];

/** Lower case without accents, so "sage-femme" and "Sage-Femme" and "sage femme" all match. */
const fold = (s: string): string => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[-_]/g, ' ');

export function WhoItIsFor() {
  const { lang } = useSession();
  const a = (k: AudienceKey, v?: Record<string, string | number>) => audienceText(lang, k, v);
  usePublicTitle(a('aud.title'));
  const [query, setQuery] = useState('');
  const groupText = (id: AudienceGroupId) => ({ name: a(`aud.g.${id}.name` as AudienceKey), does: a(`aud.g.${id}.does` as AudienceKey) });

  const shown = useMemo(() => {
    const q = fold(query.trim());
    return AUDIENCE_GROUP_IDS.map((id) => {
      const roles = AUDIENCE_ROLES[id].map((r) => ({ key: r, name: label(ROLE_LABELS, r, lang) }));
      if (!q) return { id, roles };
      const t = { name: a(`aud.g.${id}.name` as AudienceKey), does: a(`aud.g.${id}.does` as AudienceKey) };
      const groupHit = fold(`${t.name} ${t.does}`).includes(q);
      const roleHits = roles.filter((r) => fold(r.name).includes(q));
      if (groupHit) return { id, roles };
      return roleHits.length ? { id, roles: roleHits } : null;
    }).filter((g): g is { id: AudienceGroupId; roles: { key: string; name: string }[] } => g !== null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, lang]);

  return (
    <PublicShell>
      <PageHero id="aud-title" title={a('aud.title')} lead={a('aud.lead')} art={ART_AUDIENCE}>
        <p className="aud-counts"><Network size={16} aria-hidden="true" focusable="false" /> {a('aud.counts', { groups: AUDIENCE_GROUP_IDS.length, roles: audienceRoleCount() })}</p>
      </PageHero>

      <section className="band band-alt aud-tools" aria-label={a('aud.filterLabel')}>
        <div className="aud-search">
          <label htmlFor="aud-q">{a('aud.filterLabel')}</label>
          <div className="aud-search-row">
            <Search size={20} aria-hidden="true" focusable="false" className="aud-search-icon" />
            <input id="aud-q" type="search" value={query} onChange={(e) => setQuery(e.target.value)} autoComplete="off" spellCheck={false} aria-describedby="aud-q-hint" />
            {query && <button type="button" className="btn icon" onClick={() => setQuery('')}><X size={20} aria-hidden="true" focusable="false" /><span className="sr-only">{a('aud.clear')}</span></button>}
          </div>
          <small id="aud-q-hint" className="muted">{a('aud.filterHint')}</small>
          <p className="aud-status" role="status" aria-live="polite">{a('aud.shown', { n: shown.length, total: AUDIENCE_GROUP_IDS.length })}</p>
        </div>

        {shown.length > 0 && (
          <nav className="aud-jump" aria-label={a('aud.jump')}>
            <h2>{a('aud.jump')}</h2>
            <ul>{shown.map(({ id }) => <li key={id}><a href={`#aud-${id}`}>{groupText(id).name}</a></li>)}</ul>
          </nav>
        )}
      </section>

      <section className="band aud-groups">
        {shown.length === 0 ? (
          <div className="card aud-empty"><p>{a('aud.empty')}</p><button type="button" className="btn" onClick={() => setQuery('')}>{a('aud.clear')}</button></div>
        ) : (
          <ul className="aud-list">
            {shown.map(({ id, roles }) => {
              const Icon = ICONS[id];
              const t = groupText(id);
              return (
                <li key={id} id={`aud-${id}`} className="card aud-card">
                  <div className="aud-card-head">
                    <span className="feature-icon"><Icon size={24} strokeWidth={1.75} aria-hidden={true} focusable={false} /></span>
                    <h3>{t.name}</h3>
                  </div>
                  <p>{t.does}</p>
                  <p className="aud-sees"><Eye size={16} aria-hidden="true" focusable="false" /> <span><strong>{a('aud.seesTitle')}.</strong> {a('aud.sees')}</span></p>
                  <h4 className="aud-roles-title">{a('aud.rolesTitle')} <span className="muted">({roles.length === 1 ? a('aud.rolesCountOne') : a('aud.rolesCount', { n: roles.length })})</span></h4>
                  <ul className="aud-chips">{roles.map((r) => <li key={r.key} className="aud-chip">{r.name}</li>)}</ul>
                </li>
              );
            })}
          </ul>
        )}
        <p className="muted aud-note"><ShieldCheck size={16} aria-hidden="true" focusable="false" /> {a('aud.systemsNote')}</p>
      </section>

      <section className="band band-alt" aria-labelledby="aud-safe">
        <h2 id="aud-safe">{a('aud.safeTitle')}</h2>
        <ul className="trust-list">
          {([1, 2, 3, 4, 5, 6] as const).map((n, i) => { const I = SAFE_ICONS[i]; return <li key={n}><I size={24} strokeWidth={1.75} aria-hidden={true} focusable={false} /><span>{a(`aud.safe${n}` as AudienceKey)}</span></li>; })}
        </ul>
      </section>

      <section className="band cta-band" aria-labelledby="aud-access">
        <div className="cta-card">
          <div><h2 id="aud-access">{a('aud.accessTitle')}</h2><p>{a('aud.accessBody')}</p></div>
          <Link className="btn hero-primary" to={SIGN_IN_PATH}>{a('aud.signIn')} <ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
