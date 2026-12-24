import type { Lang } from '../i18n';
import { seoRoute } from './routes';
import { frenchAddresses, pageUrl } from './address';
import { SHARE_IMAGE, SITE_NAME } from './site';
import { structuredData } from './structuredData';

export interface HeadTag { tag: 'meta' | 'link' | 'script'; attrs: Record<string, string>; text?: string }

/** Every tag this module owns in <head>: these are replaced as one set. */
export const OWNED = 'meta[name="description"],meta[name="robots"],meta[property^="og:"],meta[name^="twitter:"],link[rel="canonical"],link[rel="alternate"][hreflang],script[type="application/ld+json"]';

const IMAGE_ALT: Record<Lang, string> = {
  en: 'MEDISENTRIA: one national picture of health threats',
  fr: 'MEDISENTRIA : une vue nationale des menaces sanitaires',
};

const LOCALE: Record<Lang, string> = { en: 'en_GB', fr: 'fr_FR' };

/** The same page in each language, English for everyone else. None while both languages share one address: hreflang needs one for each. */
export const alternates = (path: string): { hreflang: string; href: string }[] => (frenchAddresses()
  ? [{ hreflang: 'en', href: pageUrl(path, 'en') }, { hreflang: 'fr', href: pageUrl(path, 'fr') }, { hreflang: 'x-default', href: pageUrl(path, 'en') }]
  : []);

/** Title and tags for a page of the public website. A page outside the table, or marked index: false, gets noindex and nothing that promotes it. */
export function headFor(pathname: string, lang: Lang): { title: string | null; tags: HeadTag[] } {
  const route = seoRoute(pathname);
  if (!route?.index) return { title: route?.title[lang] ?? null, tags: [{ tag: 'meta', attrs: { name: 'robots', content: 'noindex' } }] };
  const title = route.title[lang], description = route.description[lang], url = pageUrl(route.path, lang);
  const named = (name: string, content: string): HeadTag => ({ tag: 'meta', attrs: { name, content } });
  const og = (property: string, content: string): HeadTag => ({ tag: 'meta', attrs: { property: `og:${property}`, content } });
  return {
    title,
    tags: [
      named('description', description),
      named('robots', 'index, follow, max-image-preview:large, max-snippet:-1'),
      { tag: 'link', attrs: { rel: 'canonical', href: url } },
      ...alternates(route.path).map(({ hreflang, href }): HeadTag => ({ tag: 'link', attrs: { rel: 'alternate', hreflang, href } })),
      og('type', 'website'), og('site_name', SITE_NAME), og('locale', LOCALE[lang]), ...(frenchAddresses() ? [og('locale:alternate', LOCALE[lang === 'fr' ? 'en' : 'fr'])] : []),
      og('title', title), og('description', description), og('url', url),
      og('image', SHARE_IMAGE.url), og('image:width', String(SHARE_IMAGE.width)), og('image:height', String(SHARE_IMAGE.height)), og('image:alt', IMAGE_ALT[lang]),
      named('twitter:card', 'summary_large_image'), named('twitter:title', title), named('twitter:description', description), named('twitter:image', SHARE_IMAGE.url), named('twitter:image:alt', IMAGE_ALT[lang]),
      // "<" is escaped so that no text can close the script element.
      { tag: 'script', attrs: { type: 'application/ld+json' }, text: JSON.stringify(structuredData(route, lang)).replace(/</g, '\\u003c') },
    ],
  };
}
