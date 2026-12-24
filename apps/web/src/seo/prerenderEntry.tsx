// Build-time only (scripts/prerender.mjs): never imported by the application. Renders a public page to HTML with the same components
// the browser runs, so what a crawler reads is what a visitor sees.
import { createHash } from 'node:crypto';
import { renderToStaticMarkup, renderToString } from 'react-dom/server';
import { StaticRouter } from 'react-router-dom';
import { App } from '../App';
import { initRuntimeConfig, CONFIG_GLOBAL } from '../runtimeConfig';
import { SessionProvider } from '../session';
import type { Lang } from '../i18n';
import { frenchAddresses, FRENCH_BASE, localPath } from './address';
import { LANGS, llmsFullTxt, llmsTxt, robotsTxt, sitemapXml } from './files';
import { headFor, type HeadTag } from './head';
import { mainText } from './htmlText';
import { NotFoundPage } from './NotFoundPage';
import { INDEXED } from './routes';
import { DEMO_ENTRY, SITE_URL } from './site';

/** The few browser objects the pages read while rendering: empty storage and the public address. */
function browserStandIns(path: string, lang: Lang): void {
  const empty = { getItem: (k: string) => (k === 'medisentria.lang' ? lang : null), setItem: () => undefined, removeItem: () => undefined };
  const { host, origin } = new URL(SITE_URL);
  for (const [k, value] of Object.entries({ localStorage: empty, sessionStorage: empty, window: { location: { host, origin, pathname: path, search: '', hash: '' } } })) {
    Object.defineProperty(globalThis, k, { value, configurable: true, writable: true });
  }
}

export function renderPage(path: string, lang: Lang = 'en'): string {
  const address = localPath(path, lang);
  browserStandIns(address, lang);
  initRuntimeConfig({ [CONFIG_GLOBAL]: { demoUrl: DEMO_ENTRY } }, {});
  return renderToString(<StaticRouter location={address} basename={address === path ? undefined : FRENCH_BASE}><SessionProvider><App /></SessionProvider></StaticRouter>);
}

const LARGE_DRAWING = 10_000;
/**
 * The certificate art is drawn point by point and would make one page almost 10 MB. In the prerendered copy a large drawing keeps its
 * element, size and label but not its lines; the app draws it a moment later. No page text is touched.
 */
function lightDrawings(html: string): string {
  let out = '', from = 0, start = 0, inside = 0, depth = 0;
  for (const m of html.matchAll(/<svg\b[^>]*>|<\/svg>/g)) {
    if (m[0] !== '</svg>') { if (depth++ === 0) { start = m.index; inside = m.index + m[0].length; } continue; }
    if (--depth === 0 && m.index - start > LARGE_DRAWING) { out += html.slice(from, inside); from = m.index; }
  }
  return out + html.slice(from);
}

const escape = (s: string): string => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const tagHtml = ({ tag, attrs, text }: HeadTag): string => `<${tag}${Object.entries(attrs).map(([k, v]) => ` ${k}="${escape(v)}"`).join('')}>${tag === 'script' ? `${text ?? ''}</script>` : ''}`;

/** The built index.html without the tags this module owns. */
const bare = (template: string): string => template
  .replace(/\s*<!-- An installation[\s\S]*?-->/, '')
  .replace(/\s*<title>[\s\S]*?<\/title>/, '')
  .replace(/\s*<meta (?:name="(?:description|robots|twitter:[^"]*)"|property="og:[^"]*")[^>]*>/g, '');

// The app draws over the prerendered copy when it starts. The entrance animations would then hide text that is already on screen,
// and someone who chose French would first see English: the first is switched off, the second kept invisible until the app is ready.
const START_SCRIPT = `document.documentElement.dataset.prerendered=function(){try{return localStorage.getItem('medisentria.lang')==='fr'?'fr':'en'}catch(e){return'en'}}()`;
/** The same without a language check. */
const STILL = '<style>html[data-prerendered] :is(.p-rise,.hm-copy>*,.hm-plates){animation:none}</style>';
const START = `<style>html[data-prerendered] :is(.p-rise,.hm-copy>*,.hm-plates){animation:none}html[data-prerendered=fr] [data-prerender-copy]{visibility:hidden}</style><script>${START_SCRIPT}</script>`;

/** What the Content-Security-Policy of the public website must allow in script-src: the only inline script it runs. */
export const startScriptHash = (): string => `sha256-${createHash('sha256').update(START_SCRIPT, 'utf8').digest('base64')}`;

function page(template: string, path: string, body: string, lang: Lang = 'en'): string {
  const { title, tags } = headFor(path, lang);
  const head = `<title>${escape(title ?? 'MEDISENTRIA')}</title>\n    ${tags.map(tagHtml).join('\n    ')}`;
  // With an address for each language nobody sees the wrong one first, so the page can say all this without a script.
  const start = frenchAddresses() ? STILL : START;
  const html = bare(template).replace('<html lang="en">', `<html lang="${lang}"${body && frenchAddresses() ? ` data-prerendered="${lang}"` : ''}>`).replace(/(<meta name="viewport"[^>]*>)/, (m) => `${m}\n    ${head}${body ? `\n    ${start}` : ''}`);
  if (!body) return html;
  if (!html.includes('<div id="root"></div>')) throw new Error('index.html has no empty root element');
  return html.replace('<div id="root"></div>', () => `<div id="root"><div data-prerender-copy style="display:contents">${body}</div></div>`);
}

/** The page for an address that does not exist. It carries no script, so it can never lead to sign-in or the demonstration. */
const notFound = (template: string): string => page(template, '/404.html', '')
  .replace(/<title>[\s\S]*?<\/title>/, '<title>Page not found · Page introuvable | MEDISENTRIA</title>')
  .replace(/\s*<!--[\s\S]*?-->/g, '')
  .replace(/\s*<script\b[\s\S]*?<\/script>/g, '')
  .replace('<div id="root"></div>', () => renderToStaticMarkup(<NotFoundPage />));

/** Every file to write, by its path under the web root. */
export function publicFiles(template: string): Record<string, string> {
  const files: Record<string, string> = {};
  const english = new Map<string, string>();
  for (const { path } of INDEXED) for (const lang of LANGS()) {
    const body = lightDrawings(renderPage(path, lang)), address = localPath(path, lang);
    if ((body.match(/<h1[\s>]/g) ?? []).length !== 1) throw new Error(`${address} did not render as a page with one h1; is its route in App.tsx?`);
    if (lang === 'en') english.set(path, body);
    files[address === '/' ? 'index.html' : `${address.slice(1)}/index.html`] = page(template, path, body, lang);
  }
  // Everything else (sign-in, working pages, unknown addresses): the plain app, never indexed.
  files['app.html'] = page(template, '/app.html', '');
  files['404.html'] = notFound(template);
  files['robots.txt'] = robotsTxt();
  files['sitemap.xml'] = sitemapXml();
  files['llms.txt'] = llmsTxt();
  files['llms-full.txt'] = llmsFullTxt((path) => mainText(english.get(path) ?? ''));
  files['config.js'] = `// Settings of the public website. PUBLIC: never put a secret here.\nwindow.${CONFIG_GLOBAL} = { oidcIssuer: "", oidcClientId: "", apiBase: "", demoUrl: ${JSON.stringify(DEMO_ENTRY)} };\n`;
  // The app asks its server for the country profile at start. There is no server here: an empty answer makes it use its defaults, where a
  // missing file would be reported as an error on every page.
  files['api/v1/public/profile'] = '{}\n';
  return files;
}
