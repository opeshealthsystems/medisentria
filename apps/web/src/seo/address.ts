// Addresses of the public website in two languages: English at /about, French at /fr/about. Only the website that presents the
// platform has them. An installation and the demonstration keep one address and the language each person chose.
import type { Lang } from '../i18n';
import { SITE_URL } from './site';

export const FRENCH_BASE = '/fr';

/**
 * Whether the French addresses are offered. Off until the app opens them (main.tsx, session.tsx and the language switch): announcing
 * pages that the app would show in English is worse than not having them.
 */
let french = true;
export const frenchAddresses = (): boolean => french;
export const setFrenchAddresses = (on: boolean): void => { french = on; };

/** The path of a page in a language. The French home page is /fr, without a slash at the end like every other address. */
export const localPath = (path: string, lang: Lang): string => (lang === 'fr' && french ? FRENCH_BASE + (path === '/' ? '' : path) : path);
export const pageUrl = (path: string, lang: Lang = 'en'): string => SITE_URL + localPath(path, lang);

/** The language an address of the website stands for. Whole segment only: /france is not French. */
export const addressLang = (pathname: string): Lang => (pathname === FRENCH_BASE || pathname.startsWith(`${FRENCH_BASE}/`) ? 'fr' : 'en');

/** The same page in the other language: takes the address as the browser shows it. */
export function switchedPath(pathname: string, lang: Lang): string {
  const page = addressLang(pathname) === 'fr' ? pathname.slice(FRENCH_BASE.length) || '/' : pathname;
  return lang === 'fr' ? FRENCH_BASE + (page === '/' ? '' : page) : page;
}
