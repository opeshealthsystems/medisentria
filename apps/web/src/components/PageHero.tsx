import { FlaskConical } from 'lucide-react';
import type { ReactNode } from 'react';
import { usePub } from './PublicShell';
import '../pages/pageHero.css';

/** Shared header for the public information pages: pilot label, the one h1, a lead paragraph, optional extra content and a decorative art slot. */
export function PageHero({ id, title, lead, art, children }: { id: string; title: string; lead: string; art?: ReactNode; children?: ReactNode }) {
  const p = usePub();
  return (
    <section className="page-hero" aria-labelledby={id}>
      <div className="page-hero-inner">
        <div className="page-hero-copy">
          <span className="pilot-badge"><FlaskConical size={16} aria-hidden="true" focusable="false" />{p('pub.pilotBadge')}</span>
          <h1 id={id}>{title}</h1>
          <p className="page-hero-lead">{lead}</p>
          {children}
        </div>
        {art && <div className="page-hero-art" aria-hidden="true">{art}</div>}
      </div>
    </section>
  );
}
