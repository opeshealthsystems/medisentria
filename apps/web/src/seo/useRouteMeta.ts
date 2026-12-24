import { useEffect } from 'react';
import { useLocation } from 'react-router-dom';
import { getConfig } from '../runtimeConfig';
import { useSession } from '../session';
import { headFor, OWNED } from './head';

/**
 * Keeps the page's metadata right as a visitor moves between public pages or changes language. It acts only on the website that
 * presents the platform (demoUrl set). An installation keeps the noindex of index.html and its own page titles.
 */
export function useRouteMeta(): void {
  const { pathname } = useLocation();
  const { lang } = useSession();
  const website = getConfig().demoUrl !== '';
  useEffect(() => {
    if (!website) return;
    document.head.querySelectorAll(OWNED).forEach((e) => e.remove());
    for (const { tag, attrs, text } of headFor(pathname, lang).tags) {
      const e = document.createElement(tag);
      for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v);
      if (text) e.textContent = text;
      document.head.append(e);
    }
  }, [website, pathname, lang]);
  // On every render: the page's own title effect runs again whenever its translator changes, and this one has to come after it.
  useEffect(() => {
    const title = website ? headFor(pathname, lang).title : null;
    if (title && document.title !== title) document.title = title;
  });
}
