import { createHash } from 'node:crypto';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { CITIZEN_PATH, PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { addressLang, frenchAddresses, localPath, setFrenchAddresses, switchedPath } from './address';
import { llmsTxt, robotsTxt, sitemapXml } from './files';
import { headFor } from './head';
import { mainText } from './htmlText';
import { publicFiles, startScriptHash } from './prerenderEntry';
import { INDEXED, SEO_ROUTES, seoRoute } from './routes';
import { SITE_URL } from './site';
import { faqFor, structuredData } from './structuredData';

const LANGS = ['en', 'fr'] as const;
const web = join(import.meta.dirname, '../..');
const template = readFileSync(join(web, 'index.html'), 'utf8');
const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d+/;
const CLAIMS = /\b(certified|approved by (?:the )?(?:WHO|World|[Gg]overnment|[Mm]inistry)|endorsed|trusted by|production[- ]ready|fully compliant|WHO[- ]approved)\b/i;

// The first groups describe the website with one address for both languages; the last one turns the French addresses on.
setFrenchAddresses(false);

describe('metadata table', () => {
  it('covers every public path, and the pages for countries, licensing and features', () => {
    for (const p of ['/', ...Object.values(PUBLIC_PATHS), SIGN_IN_PATH, CITIZEN_PATH, '/for-countries', '/licensing', '/platform']) expect(seoRoute(p), p).toBeDefined();
  });
  it.each(LANGS)('has unique titles and descriptions of a sensible length (%s)', (lang) => {
    for (const field of ['title', 'description'] as const) {
      const all = SEO_ROUTES.map((r) => r[field][lang]);
      expect(new Set(all).size).toBe(all.length);
    }
    for (const r of SEO_ROUTES) {
      expect(r.title[lang].length, r.title[lang]).toBeGreaterThanOrEqual(20);
      expect(r.title[lang].length, r.title[lang]).toBeLessThanOrEqual(65);
      expect(r.description[lang].length, r.description[lang]).toBeGreaterThanOrEqual(70);
      expect(r.description[lang].length, r.description[lang]).toBeLessThanOrEqual(165);
    }
  });
  it('makes no approval claim and shows no internal code', () => {
    for (const text of [JSON.stringify(SEO_ROUTES), llmsTxt(), ...INDEXED.flatMap((r) => LANGS.map((l) => JSON.stringify(structuredData(r, l))))]) {
      expect(text).not.toMatch(CODE);
      expect(text).not.toMatch(CLAIMS);
    }
  });
});

describe('sitemap and robots', () => {
  it('lists exactly the indexed pages', () => {
    const listed = [...sitemapXml().matchAll(/<loc>([^<]+)<\/loc>/g)].map((m) => m[1]);
    expect(listed).toEqual(INDEXED.map((r) => SITE_URL + r.path));
    for (const r of SEO_ROUTES.filter((x) => !x.index)) expect(listed).not.toContain(SITE_URL + r.path);
  });
  it('keeps the demonstration entrance closed and names the sitemap', () => {
    expect(robotsTxt()).toMatch(/^Disallow: \/demo$/m);
    expect(robotsTxt()).toContain(`Sitemap: ${SITE_URL}/sitemap.xml`);
  });
});

describe('head tags', () => {
  it('gives noindex, and no canonical address, to working and unknown pages', () => {
    for (const p of [SIGN_IN_PATH, CITIZEN_PATH, PUBLIC_PATHS.verify, '/overview', '/no-such-page']) {
      expect(headFor(p, 'en').tags).toEqual([{ tag: 'meta', attrs: { name: 'robots', content: 'noindex' } }]);
    }
  });
  it('offers no hreflang while both languages share one address', () => {
    for (const r of INDEXED) expect(JSON.stringify(headFor(r.path, 'fr').tags)).not.toContain('hreflang');
  });
  it('names a share image that exists at the stated size', () => {
    const png = readFileSync(join(web, 'public/og-image.png'));
    expect([png.readUInt32BE(16), png.readUInt32BE(20)]).toEqual([1200, 630]);
  });
  it('an installation is not indexed: index.html itself says noindex', () => {
    expect(template).toContain('<meta name="robots" content="noindex" />');
    expect(existsSync(join(web, 'public/sitemap.xml'))).toBe(false);
  });
});

describe('prerendered public website', () => {
  const files = publicFiles(template);
  it.each(INDEXED.map((r) => r.path))('%s has its own head, one h1 and its questions in the raw HTML', (path) => {
    const html = files[path === '/' ? 'index.html' : `${path.slice(1)}/index.html`];
    expect(html.match(/<title>/g)).toHaveLength(1);
    expect(html).toContain(`<link rel="canonical" href="${SITE_URL}${path}">`);
    expect(html.match(/name="robots"/g)).toHaveLength(1);
    expect(html).not.toContain('noindex');
    expect(html.match(/<h1[\s>]/g)).toHaveLength(1);
    const data = JSON.parse(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/.exec(html)![1]) as { '@graph': { '@type': string }[] };
    const types = data['@graph'].map((n) => n['@type']);
    expect(types).toEqual(expect.arrayContaining(['Organization', 'WebSite', 'SoftwareApplication']));
    expect(types.includes('BreadcrumbList')).toBe(path !== '/');
    expect(types.includes('FAQPage')).toBe(faqFor(path).length > 0);
    expect(JSON.stringify(data)).not.toMatch(/"(aggregateRating|review|offers|price)"/);
    // Structured questions must be on the page itself, word for word.
    const visible = html.slice(html.indexOf('<main')).replace(/<[^>]+>/g, '').replace(/&#x27;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, '&');
    for (const f of faqFor(path)) { expect(visible).toContain(f.q.en); expect(visible).toContain(f.a.en); }
  });
  it('keeps every page light enough to load at once', () => {
    for (const [name, text] of Object.entries(files)) expect(text.length, name).toBeLessThan(400_000);
  });
  it('serves every other address from an unindexed copy of the app', () => {
    expect(files['app.html']).toContain('content="noindex"');
    expect(files['app.html']).toContain('<div id="root"></div>');
    expect(files['app.html']).not.toContain('canonical');
  });
  it('has a static 404 page in both languages that runs no script', () => {
    const html = files['404.html'];
    expect(html).toContain('content="noindex"');
    expect(html).not.toContain('<script');
    expect(html).toContain('This page does not exist');
    expect(html).toContain('lang="fr"');
    expect(html).toContain('href="/"');
    expect(html.match(/<h1[\s>]/g)).toHaveLength(1);
  });
  it('runs one inline script, and the published hash is the hash of it', () => {
    for (const [name, html] of Object.entries(files).filter(([n]) => n.endsWith('index.html'))) {
      const inline = [...html.matchAll(/<script(?![^>]*(?:\bsrc=|ld\+json))[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
      expect(inline, name).toHaveLength(1);
      expect(`sha256-${createHash('sha256').update(inline[0], 'utf8').digest('base64')}`).toBe(startScriptHash());
    }
  });
  it('uses addresses without a trailing slash', () => {
    for (const r of INDEXED) if (r.path !== '/') expect(r.path).not.toMatch(/\/$/);
  });
  it('describes the platform truthfully in llms-full.txt', () => {
    expect(files['llms-full.txt']).toMatch(/not yet approved for national release/);
    expect(files['llms-full.txt']).not.toMatch(CODE);
    expect(files['llms-full.txt']).not.toMatch(/<[a-z]/);
  });
});

describe('page text', () => {
  it('keeps headings, lists and paragraphs and drops hidden or interactive parts', () => {
    expect(mainText('<main><h1>A &amp; b</h1><p>One <em>two</em>.</p><ul><li>x</li><li><span aria-hidden="true">01</span>y</li></ul><nav><a>z</a></nav><p>End</p></main>'))
      .toBe('### A & b\n\nOne two.\n\n- x\n- y\n\nEnd');
  });
});

describe('French addresses', () => {
  it('reads and changes the language of an address, keeping the page', () => {
    expect(['/fr', '/fr/about', '/', '/about', '/france', '/from'].map(addressLang)).toEqual(['fr', 'fr', 'en', 'en', 'en', 'en']);
    expect([switchedPath('/', 'fr'), switchedPath('/about', 'fr'), switchedPath('/fr', 'en'), switchedPath('/fr/about', 'en'), switchedPath('/fr/about', 'fr')])
      .toEqual(['/fr', '/fr/about', '/', '/about', '/fr/about']);
  });

  describe('when offered', () => {
    const before = frenchAddresses();
    let files: Record<string, string> = {};
    beforeAll(() => { setFrenchAddresses(true); files = publicFiles(template); }, 60_000);
    afterAll(() => { setFrenchAddresses(before); });
    const fileOf = (path: string, lang: 'en' | 'fr') => files[`${localPath(path, lang).slice(1)}/index.html`.replace(/^\//, '')];

    it('gives each language its own page, canonical address and the same set of alternates', () => {
      for (const { path, title } of INDEXED) {
        const links = LANGS.map((lang) => {
          const html = fileOf(path, lang);
          expect(html, `${lang} ${path}`).toContain(`<html lang="${lang}"`);
          expect(html).toContain(`<link rel="canonical" href="${SITE_URL}${localPath(path, lang)}">`);
          expect(html).toContain(title[lang].replace(/&/g, '&amp;'));
          expect(html).not.toMatch(/<script>/);
          return [...html.matchAll(/<link rel="alternate" hreflang="([^"]+)" href="([^"]+)">/g)].map((m) => [m[1], m[2]]);
        });
        expect(links[0]).toEqual([['en', SITE_URL + path], ['fr', SITE_URL + localPath(path, 'fr')], ['x-default', SITE_URL + path]]);
        expect(links[1]).toEqual(links[0]);
        const visible = fileOf(path, 'fr').replace(/<[^>]+>/g, '').replace(/&#x27;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, '&');
        for (const f of faqFor(path)) expect(visible).toContain(f.a.fr);
      }
    });
    it('keeps the links of a French page in French', () => {
      const internal = INDEXED.flatMap(({ path }) => [...fileOf(path, 'fr').matchAll(/<a\b[^>]*\shref="(\/[^"]*)"[^>]*>/g)].filter((m) => !m[0].includes('hrefLang="en"') && !m[0].includes('hreflang="en"')).map((m) => m[1].split('#')[0])).filter((h) => !h.startsWith('/downloads/'));
      expect(internal.length).toBeGreaterThan(50);
      expect(internal.filter((h) => addressLang(h) !== 'fr')).toEqual([]);
    });
    it('lists both languages in the sitemap and llms.txt', () => {
      expect([...files['sitemap.xml'].matchAll(/<loc>/g)]).toHaveLength(INDEXED.length * 2);
      expect([...files['sitemap.xml'].matchAll(/hreflang="x-default"/g)]).toHaveLength(INDEXED.length * 2);
      for (const { path } of INDEXED) expect(files['llms.txt']).toContain(`${SITE_URL}${localPath(path, 'fr')})`);
    });
  });
});
