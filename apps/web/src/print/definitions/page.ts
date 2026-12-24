import { p } from '../words';
import { PEOPLE, type Definition, type Entry } from '../catalogue';
import { kit } from './kit';
import type { Block, Cell, Tone } from '../model';

const text = (e: Element | null | undefined): string => {
  if (!e) return ''; const copy = e.cloneNode(true) as Element;
  copy.querySelectorAll('button, input, select, textarea, svg, .sr-only, [aria-hidden=true]').forEach((x) => x.remove());
  return (copy.textContent ?? '').replace(/\s+/g, ' ').trim();
};
const TONES: [string, Tone][] = [['danger', 'critical'], ['warning', 'waiting'], ['success', 'good'], ['info', 'info']];
const toneOf = (e: Element | null): Tone => { const c = e?.className ?? ''; return TONES.find(([k]) => new RegExp(`(^|[\\s-])${k}(\\s|$)`).test(String(c)))?.[1] ?? 'plain'; };
const cellOf = (e: Element): Cell => { const s = text(e), badge = e.querySelector('.badge, .mc-pill'), t = toneOf(badge); return badge && t !== 'plain' && s ? { text: s, tone: t } : s; };
const seen = (e: Element) => !e.closest('[hidden], details:not([open]), .prn, form, .sr-only');

/** Reads the tables, facts and figures that are on the page now, in their order. It can hold nothing that the person does not already see. */
export function readPage(root: ParentNode, lang: string): Block[] {
  const blocks: Block[] = [];
  const title = (e: Element) => { const box = e.closest('section, .card, .mc-card'), h = box?.querySelector('h2, h3'); return text(h) || box?.getAttribute('aria-label') || ''; };
  root.querySelectorAll('table, dl, .dash-headline, .mw-kpis').forEach((e) => {
    if (!seen(e)) return;
    if (e.tagName === 'TABLE') {
      const heads = [...e.querySelectorAll('thead th')], rows = [...e.querySelectorAll('tbody tr')].map((r) => [...r.children]);
      // A column of buttons is for the screen: nothing to press on paper.
      const keep = heads.map((_, i) => i).filter((i) => rows.length === 0 || rows.some((r) => r[i] && text(r[i]) !== '') );
      const act = new Set([p('en', 'action').toLowerCase() + 's', 'actions', 'action']);
      const cols = keep.filter((i) => !act.has(text(heads[i]).toLowerCase())); if (!cols.length || !rows.length) return;
      const more = !!e.closest('section, .card, .mc-card')?.querySelector('.pager button, [data-more]');
      blocks.push({ type: 'table', title: text(e.querySelector('caption')) || (e.querySelector('caption')?.textContent ?? '').trim() || title(e) || undefined, more, columns: cols.map((i) => ({ label: text(heads[i]), align: heads[i].classList.contains('num') ? 'right' : 'left' })), rows: rows.slice(0, 500).map((r) => cols.map((i) => (r[i] ? cellOf(r[i]) : ''))), ...(rows.length > 500 ? { total: more ? null : rows.length, more: true } : {}) });
    } else if (e.tagName === 'DL') {
      const items: [string, Cell][] = []; e.querySelectorAll('dt').forEach((dt) => { const dd = dt.nextElementSibling; if (dd?.tagName === 'DD') items.push([text(dt), cellOf(dd)]); });
      if (items.length) blocks.push({ type: 'facts', title: title(e) || undefined, items });
    } else {
      const items: [string, Cell][] = [...e.querySelectorAll('.kpi, .kpi-card, .mw-kpi, li')].filter((x, _, all) => !all.some((y) => y !== x && x.contains(y))).map((x): [string, Cell] => { const l = text(x.querySelector('.kpi-label, .mw-kpi-label, dt, .label')), v = text(x.querySelector('.kpi-value, .mw-kpi-value, dd, .value, strong')), t = toneOf(x.querySelector('[class*=danger],[class*=warning],[class*=success]') ?? x); return [l || text(x).replace(v, '').trim(), v ? (t === 'plain' ? v : { text: v, tone: t }) : text(x)]; }).filter(([a]) => a);
      if (items.length) blocks.push({ type: 'facts', title: (e.getAttribute('aria-label') ?? title(e)) || undefined, items });
    }
  });
  // Two tables with one name would be one section in the preview: number them.
  const count = new Map<string, number>();
  for (const b of blocks) if ('title' in b && b.title) { const n = (count.get(b.title) ?? 0) + 1; count.set(b.title, n); if (n > 1) b.title = `${b.title} (${n})`; }
  void lang; return blocks;
}

export const pageOf = (entry: Entry): Definition => ({
  kind: entry.kind, capability: entry.capability,
  build: async (c) => {
    const k = kit(c), main = document.querySelector('main') ?? document.body, h1 = text(main.querySelector('h1')), blocks = readPage(main, c.lang), personal = (PEOPLE.has(c.areaKey) && c.pageKind !== 'reports') || /\blink:/.test(JSON.stringify(blocks)); // a reference that leads to a person makes any page confidential
    return k.doc({
      kind: entry.kind, capability: entry.capability, personal, noData: true, title: h1 || k.t(`nav.${c.areaKey}`), subtitle: k.s('As shown on the platform when this document was prepared', 'Tel qu’affiché sur la plateforme au moment de l’établissement du document'),
      blocks: blocks.length ? blocks : [{ type: 'text', text: k.s('There is no table or figure on this page yet.', 'Il n’y a pas encore de tableau ni de chiffre sur cette page.') }],
    });
  },
});
