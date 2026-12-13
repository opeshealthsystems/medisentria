import { CheckCircle2, Globe, Hospital, Map as MapIcon, TriangleAlert, Users, type LucideIcon } from 'lucide-react';
import type { CSSProperties } from 'react';
import { usePub } from './PublicShell';
import type { PubKey } from '../publicText';

// Flat illustration: a signal climbs from facility to nation, then a response is coordinated. Illustrative only; no data.
// Layout is plain HTML with inline token-based styles (vertical, mobile-first). Optional hooks for CSS: .hv, .hv-step, .hv-node, .hv-link, .hv-tag.
const row: CSSProperties = { display: 'flex', alignItems: 'center', flexWrap: 'wrap', gap: 'var(--space-2) var(--space-3)', minWidth: 0 };
const node = (active: boolean): CSSProperties => ({
  width: 44, height: 44, flexShrink: 0, borderRadius: '50%', display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
  background: active ? 'var(--color-primary)' : 'var(--color-selected-bg)', color: active ? 'var(--color-on-primary)' : 'var(--color-primary)',
  border: '2px solid var(--color-primary)',
});
const link: CSSProperties = { width: 2, height: 20, marginLeft: 21, background: 'var(--color-primary)' };
const tag = (tone: 'warning' | 'success'): CSSProperties => ({
  display: 'inline-flex', alignItems: 'center', gap: 'var(--space-1)', fontSize: 'var(--font-size-sm)', fontWeight: 600, lineHeight: 1.3,
  padding: 'var(--space-0-5) var(--space-2)', borderRadius: 999, border: '1px solid currentColor',
  color: `var(--color-${tone}-text)`, background: `var(--color-${tone}-bg)`,
});

const STEPS: { icon: LucideIcon; label: PubKey; tag?: { text: PubKey; tone: 'warning' | 'success'; icon: LucideIcon } }[] = [
  { icon: Hospital, label: 'pub.lvlFacility', tag: { text: 'pub.visualSignal', tone: 'warning', icon: TriangleAlert } },
  { icon: Users, label: 'pub.lvlDistrict' },
  { icon: MapIcon, label: 'pub.lvlRegion' },
  { icon: Globe, label: 'pub.lvlNational', tag: { text: 'pub.visualResponse', tone: 'success', icon: CheckCircle2 } },
];

export function HeroVisual() {
  const p = usePub();
  return (
    <figure className="hv" aria-label={p('pub.visualLabel')} style={{ margin: 0, background: 'var(--color-surface)', color: 'var(--color-text)', border: '1px solid var(--color-border)', borderRadius: 'var(--radius-card)', padding: 'var(--space-6)' }}>
      <ol style={{ listStyle: 'none', margin: 0, padding: 0 }}>
        {STEPS.map((s, i) => {
          const Icon = s.icon;
          return (
            <li key={s.label} className="hv-step">
              {i > 0 && <div className="hv-link" aria-hidden="true" style={link} />}
              <div style={row}>
                <span className="hv-node" aria-hidden="true" style={node(i === 0 || i === STEPS.length - 1)}><Icon size={22} strokeWidth={1.75} focusable="false" /></span>
                <span style={{ fontWeight: 600, fontSize: 'var(--font-size-md)' }}>{p(s.label)}</span>
                {s.tag && <span className="hv-tag" style={tag(s.tag.tone)}><s.tag.icon size={16} strokeWidth={2} aria-hidden="true" focusable="false" />{p(s.tag.text)}</span>}
              </div>
            </li>
          );
        })}
      </ol>
      <figcaption style={{ marginTop: 'var(--space-4)', fontSize: 'var(--font-size-sm)', color: 'var(--color-muted)' }}>{p('pub.visualCaption')}</figcaption>
    </figure>
  );
}
