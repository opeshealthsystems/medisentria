// The body of 404.html. Build-time only. It is a finished page that needs no script: both languages are shown one after the other.
import type { ReactElement } from 'react';
import { Logo } from '../components/Seal';
import { pubText } from '../publicText';
import { localPath } from './address';
import { INDEXED } from './routes';
import { PUBLISHER } from './site';

const LANGS = ['en', 'fr'] as const;

export function NotFoundPage(): ReactElement {
  return (
    <div className="public">
      <header className="public-header" data-tone="light">
        <div className="p-container public-header__bar"><a className="public-header__brand" href="/"><Logo variant="light" tagline={pubText('en', 'pub.tagline')} /></a></div>
      </header>
      <main id="main" className="public-main">
        <div className="p-section p-container p-stack-6">
          <p className="p-kicker">404</p>
          {LANGS.map((lang) => (
            <section key={lang} lang={lang} style={{ display: 'grid', gap: '1rem', justifyItems: 'start', marginBlockEnd: '1.5rem' }}>
              {lang === 'en' ? <h1 className="p-h2">{pubText(lang, 'pub.nfTitle')}</h1> : <h2 className="p-h2">{pubText(lang, 'pub.nfTitle')}</h2>}
              <p className="p-lead p-muted">{pubText(lang, 'pub.nfBody')}</p>
              <p><a className={`p-btn ${lang === 'en' ? 'p-btn--primary' : 'p-btn--ghost'}`} href={localPath('/', lang)}>{pubText(lang, 'pub.nfHome')}</a></p>
            </section>
          ))}
        </div>
      </main>
      <footer className="public-footer p-surface-ink">
        <div className="p-container public-footer__inner">
          <nav className="public-footer__nav" aria-label={pubText('en', 'pub.footerNav')}>{INDEXED.map((r) => <a key={r.path} href={r.path}>{r.name.en}</a>)}</nav>
          <div className="public-footer__notice p-small"><p>{pubText('en', 'pub.footerPilot')}</p><p className="powered-by">Powered by <a href={PUBLISHER.url}>{PUBLISHER.name}</a></p></div>
        </div>
      </footer>
    </div>
  );
}
