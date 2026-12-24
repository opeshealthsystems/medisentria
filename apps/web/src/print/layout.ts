import qrcode from 'qrcode-generator';
import { MARK_HEX, SEAL_BOTTOM, SEAL_CENTREHEX, SEAL_DIAMONDS, SEAL_DNAA, SEAL_DNAB, SEAL_PEAK, SEAL_PULSE, SEAL_RINGHEX, SEAL_RUNGS, SEAL_TICKMAJOR, SEAL_TICKMINOR, SEAL_TOP, SEAL_R } from '../components/sealGeometry';
import { loc } from '../format';
import { clean, textWidth, type Face, type Fonts } from './font';
import { LOGO_WORD } from './logo';
import { isNum, type Block, type Cell, type Column, type Doc, type FigureItem, type Num, type Paper, type Point, type Tone } from './model';
import { circlePath } from './path';
import { p } from './words';

/** Everything on a page is one of these, in points from the top left corner. The screen, the paper and the PDF only draw them. */
export type Op =
  | { k: 't'; x: number; y: number; s: string; z: number; f: Face; c: string; rot?: number }
  | { k: 'r'; x: number; y: number; w: number; h: number; c?: string; sc?: string; sw?: number; dash?: number }
  | { k: 'l'; x1: number; y1: number; x2: number; y2: number; c: string; sw: number }
  | { k: 'p'; d: string; x: number; y: number; z: number; c?: string; sc?: string; sw?: number; /** Square modules: no smoothing. */ crisp?: boolean }
  | { k: 'seal'; x: number; y: number; size: number; ink: 'official' | 'faint' };
export interface Sheet { w: number; h: number; back: Op[]; ops: Op[] }

const INK = '#172B4D', HEAD = '#073656', MUTED = '#526174', LINE = '#CBD2D5', HAIR = '#D9E0E7', BAR = '#14667F';
export const TONE: Record<Tone, { c: string; bg: string; edge: string }> = {
  critical: { c: '#B42318', bg: '#FDECEC', edge: '#C47B7B' }, waiting: { c: '#854D0E', bg: '#FFF4D6', edge: '#B28A48' }, good: { c: '#166534', bg: '#E8F5EC', edge: '#72A483' },
  info: { c: '#174EA6', bg: '#EAF2FF', edge: '#759BC6' }, plain: { c: INK, bg: '#FFFFFF', edge: LINE },
};
const M = 42, FOOT = 50, RUN = 62;

/** The official seal from its own geometry; faint: one very pale ink, for the watermark. */
export function sealParts(ink: 'official' | 'faint'): { d: string; c?: string; sc?: string; sw?: number }[] {
  const o = ink === 'official', bg = o ? '#08202B' : '', pale = '#EDF1F4', fg = o ? '#EFE9DC' : pale, dim = o ? '#8FA0A6' : pale, acc = o ? '#F0A640' : pale, r = SEAL_R;
  const ring = (at: number, sw: number, sc = fg) => ({ d: circlePath(300, 300, at), sc, sw });
  const all = [
    ...(o ? [{ d: circlePath(300, 300, r.disc), c: bg }] : []), ring(r.rim1, 3), ring(r.rim2, 1), { d: SEAL_TICKMINOR, sc: fg, sw: 1.2 }, { d: SEAL_TICKMAJOR, sc: fg, sw: 2.4 }, { d: SEAL_TOP, c: fg }, { d: SEAL_BOTTOM, c: fg },
    { d: SEAL_DIAMONDS, c: acc }, ring(r.ringA, 1.5), { d: SEAL_RUNGS, sc: dim, sw: 0.9 }, { d: SEAL_DNAB, sc: dim, sw: 1.6 }, { d: SEAL_DNAA, sc: fg, sw: 1.6 }, ring(r.ringB, 1.2), ring(r.field1, 0.8, dim),
    { d: SEAL_RINGHEX, sc: fg, sw: 1.6 }, { d: SEAL_CENTREHEX, c: acc }, { d: SEAL_PULSE, sc: o ? bg : '#FFFFFF', sw: 11 }, { d: SEAL_PULSE, sc: fg, sw: 5 }, { d: circlePath(SEAL_PEAK[0], SEAL_PEAK[1], 6), c: acc, sc: o ? bg : '#FFFFFF', sw: 2.5 },
  ];
  return all;
}

const number = (n: number, lang: string) => n.toLocaleString(loc(lang), { maximumFractionDigits: 1 });
/** A figure in words when there is no number. */
export function numText(v: Num, lang: string): string {
  return v.n === null ? p(lang, v.gap === 'WITHHELD' ? 'withheld' : 'missing') : `${number(v.n, lang)}${v.unit ? (v.unit === '%' && lang !== 'fr' ? '%' : `\u00a0${v.unit}`) : ''}`;
}
export const cellText = (c: Cell, lang: string): string => (typeof c === 'string' ? c : isNum(c) ? numText(c, lang) : c.text);
const cellTone = (c: Cell): Tone => (typeof c === 'string' ? 'plain' : c.tone ?? 'plain');
export const rowsShown = (shown: number, total: number | null | undefined, more: boolean | undefined, lang: string): string | null =>
  total != null && total > shown ? p(lang, 'firstOf', { n: number(shown, lang), total: number(total, lang) }) : more ? p(lang, 'firstMore', { n: number(shown, lang) }) : null;

/** Lays a document out on pages. Same input, same pages: no clock, no screen size, nothing measured in the browser. */
export function layout(doc: Doc, paper: Paper, fonts: Fonts): Sheet[] {
  const lang = doc.lang, W = paper.landscape ? 841.89 : 595.28, H = paper.landscape ? 595.28 : 841.89, L = M, R = W - M, T = R - L, END = H - FOOT;
  const w = (k: Parameters<typeof p>[1], v?: Record<string, string>) => p(lang, k, v);
  const fix = (s: string, f: Face = 'r') => clean(s, fonts[f]);
  const width = (s: string, z: number, f: Face = 'r') => textWidth(s, z, fonts[f]);
  const sheets: Sheet[] = [];
  let ops: Op[] = [], y = 0;

  const text = (s: string, x: number, at: number, z: number, o: { f?: Face; c?: string; align?: 'left' | 'right' | 'center'; rot?: number } = {}) => {
    const f = o.f ?? 'r', t = fix(s, f); if (!t) return;
    const off = o.align === 'right' ? width(t, z, f) : o.align === 'center' ? width(t, z, f) / 2 : 0;
    ops.push({ k: 't', x: x - off, y: at, s: t, z, f, c: o.c ?? INK, ...(o.rot ? { rot: o.rot } : {}) });
  };
  const line = (x1: number, y1: number, x2: number, y2: number, c = HAIR, sw = 0.6) => ops.push({ k: 'l', x1, y1, x2, y2, c, sw });
  const rect = (x: number, yy: number, ww: number, h: number, c?: string, sc?: string, sw = 0.6, dash?: number) => ops.push({ k: 'r', x, y: yy, w: ww, h, ...(c ? { c } : {}), ...(sc ? { sc, sw } : {}), ...(dash ? { dash } : {}) });

  /** Lines no wider than max. A word that does not fit alone is broken, after a sign when there is one: nothing is ever cut off. */
  const wrap = (raw: string, max: number, z: number, f: Face = 'r'): string[] => {
    const out: string[] = [];
    for (const para of raw.split('\n')) {
      let cur = '';
      for (const word0 of fix(para, f).split(' ')) {
        let word = word0;
        if (cur && width(`${cur} ${word}`, z, f) <= max) { cur += ` ${word}`; continue; }
        if (cur) { out.push(cur); cur = ''; }
        while (width(word, z, f) > max && word.length > 1) {
          let n = 1; while (n < word.length && width(word.slice(0, n + 1), z, f) <= max) n++;
          const sign = Math.max(...[':', '-', '_', '/', '.', ','].map((s) => word.slice(0, n).lastIndexOf(s))) + 1;
          if (sign > n / 2) n = sign;
          out.push(word.slice(0, n)); word = word.slice(n);
        }
        cur = word;
      }
      out.push(cur);
    }
    return out;
  };
  /** The shape that goes with a colour: diamond, triangle, disc, ring. */
  const sign = (tone: Tone, x: number, base: number, z: number) => {
    const c = TONE[tone].c, m = base - z * 0.36, r = z * 0.36;
    if (tone === 'critical') ops.push({ k: 'p', d: `M0 -1.15L1.15 0L0 1.15L-1.15 0Z`, x: x + r, y: m, z: r, c });
    else if (tone === 'waiting') ops.push({ k: 'p', d: 'M0 -1L1.1 0.95L-1.1 0.95Z', x: x + r, y: m, z: r, c });
    else if (tone === 'good') ops.push({ k: 'p', d: circlePath(0, 0, 0.95), x: x + r, y: m, z: r, c });
    else if (tone === 'info') ops.push({ k: 'p', d: circlePath(0, 0, 0.8), x: x + r, y: m, z: r, sc: c, sw: 0.4 });
  };

  // ------------------------------------------------------------- pages
  const seal = Math.min(330, H - 200);
  const newPage = () => {
    ops = [];
    const back: Op[] = [{ k: 'seal', x: W / 2 - seal / 2, y: H / 2 - seal / 2 + 14, size: seal, ink: 'faint' }];
    const word = [paper.demonstration && w('demonstration'), doc.classification === 'CONFIDENTIAL' && w('confidential'), paper.copy && w('copy')].filter(Boolean).join(' · ');
    if (word) {
      const angle = Math.atan2(H * 0.62, W * 0.8), room = Math.hypot(H * 0.62, W * 0.8), s = fix(word, 'b'), z = Math.min(64, room / (width(s, 1, 'b') || 1)), len = width(s, z, 'b');
      back.push({ k: 't', x: W / 2 - Math.cos(angle) * len / 2 + Math.sin(angle) * z * 0.35, y: H / 2 + 14 + Math.sin(angle) * len / 2 + Math.cos(angle) * z * 0.35, s, z, f: 'b', c: '#E9EEF1', rot: -angle * 180 / Math.PI });
    }
    sheets.push({ w: W, h: H, back, ops });
    if (sheets.length > 1) {
      logo(L, 24, 15);
      const right = paper.registration?.number ?? (doc.form ? '' : w('noNumber')), room = T - 110 - width(fix(right), 8) - 16;
      text(wrap(doc.title + (doc.place ? ` · ${doc.place}` : ''), room, 8)[0], L + 104, 34.5, 8, { c: MUTED });
      text(right, R, 34.5, 8, { align: 'right', c: MUTED });
      line(L, 45, R, 45, HEAD, 0.8); y = RUN;
    }
  };
  const logo = (x: number, yy: number, h: number) => {
    const z = h / 160;
    ops.push({ k: 'p', d: circlePath(80, 80, 80), x, y: yy, z, c: '#08202B' }, { k: 'p', d: circlePath(32, 32, 28), x, y: yy, z: z * 2.5, sc: '#EFE9DC', sw: 1.6 }, { k: 'p', d: MARK_HEX, x, y: yy, z: z * 2.5, sc: '#F0A640', sw: 2.2 },
      { k: 'p', d: 'M10 32L23 32L28 15L35 45L39 32L54 32', x, y: yy, z: z * 2.5, sc: '#EFE9DC', sw: 3.2 }, { k: 'p', d: LOGO_WORD, x, y: yy, z, c: '#08202B' });
  };
  const need = (h: number) => { if (y + h > END) newPage(); };
  /** A title with enough of what follows, so it never stands alone at the foot of a page. */
  const heading = (title: string | undefined, follow: number) => {
    if (!title) { need(Math.min(follow, END - RUN)); return; }
    const rows = wrap(title, T, 12.5, 'b');
    need(Math.min(rows.length * 16 + 14 + follow, END - RUN));
    y += 6; for (const r of rows) { y += 12; text(r, L, y, 12.5, { f: 'b', c: HEAD }); y += 4; } y += 4;
  };
  const note = (s: string | undefined | null, tone: Tone = 'plain') => { if (!s) return; for (const r of wrap(s, T, 8)) { need(12); y += 9; text(r, L, y, 8, { c: tone === 'plain' ? MUTED : TONE[tone].c }); y += 2; } y += 2; };

  // ------------------------------------------------------------- first page
  newPage(); y = 30;
  {
    const h = paper.letterhead, country = lang === 'fr' ? h.countryFr : h.countryEn;
    logo(L, y, 30);
    ops.push({ k: 'seal', x: R - 66, y: y - 4, size: 66, ink: 'official' });
    let at = y + 46;
    const names = [h.authority, h.organisation].filter((s, i, a) => s && a.indexOf(s) === i);
    text(country, L, at, 10, { f: 'b', c: HEAD }); at += 12.5;
    for (const s of names) for (const r of wrap(s, T - 90, 9)) { text(r, L, at, 9); at += 11.5; }
    if (h.contact) for (const r of wrap(h.contact, T - 90, 8)) { text(r, L, at, 8, { c: MUTED }); at += 10.5; }
    y = Math.max(at - 2, y + 70); line(L, y, R, y, HEAD, 1.4); y += 14;
    // title, with the code to check the document beside it
    const Q = doc.form ? 0 : 82, room = T - (Q ? Q + 20 : 0), top = y;
    y += 6; for (const r of wrap(doc.title, room, 21, 's')) { y += 17; text(r, L, y, 21, { f: 's', c: HEAD }); y += 7; }
    if (doc.subtitle) for (const r of wrap(doc.subtitle, room, 10.5)) { y += 10; text(r, L, y, 10.5, { c: MUTED }); y += 4; }
    y += 6;
    const facts: [string, string][] = doc.form ? [] : [
      [w('period'), doc.period?.label ?? ''], [w('place'), doc.place ?? ''], [w('preparedBy'), doc.preparedBy], [w('preparedAt'), when(doc.preparedAt, lang)],
      [w('source'), doc.sources.map((s) => `${s.name}${s.at ? ` (${w('newest')} ${when(s.at, lang)}${s.stale ? `, ${w('late')}` : ''})` : s.at === null ? ` (${w('neverReceived')})` : ''}`).join('; ')],
    ].filter((f): f is [string, string] => !!f[1]);
    const label = Math.max(0, ...facts.map((f) => width(fix(f[0]), 8.5))) + 12;
    for (const [k, v] of facts) { const rows = wrap(v, room - label, 8.5); rows.forEach((r, i) => { y += 9; if (!i) text(k, L, y, 8.5, { c: MUTED }); text(r, L + label, y, 8.5); y += 3; }); }
    if (Q) {
      const x = R - Q, reg = paper.registration;
      if (reg) { ops.push(...qr(`${paper.verifyUrl}#n=${reg.number}`, x, top, Q)); let b = top + Q + 9; text(reg.number, x + Q / 2, b, 8.5, { f: 'b', align: 'center' }); b += 10.5; text(w('check'), x + Q / 2, b, 7.5, { align: 'center', c: MUTED }); b += 10; text(reg.checkCode, x + Q / 2, b, 8.5, { f: 'b', align: 'center' }); y = Math.max(y, b + 4); }
      else { rect(x, top, Q, Q, undefined, LINE, 0.8, 3); wrap(w('codeLater'), Q - 14, 7.5).forEach((r, i) => text(r, x + Q / 2, top + 24 + i * 10, 7.5, { align: 'center', c: MUTED })); y = Math.max(y, top + Q + 24); }
    }
    y += 8;
    if (doc.classification === 'CONFIDENTIAL') { need(24); const rows = wrap(w('confidentialSay'), T - 34, 8.5); const hh = rows.length * 11 + 10; rect(L, y, T, hh, TONE.critical.bg, TONE.critical.edge); sign('critical', L + 9, y + 14, 9); rows.forEach((r, i) => text(r, L + 24, y + 14 + i * 11, 8.5, { c: TONE.critical.c, f: 'b' })); y += hh + 8; }
  }

  // ------------------------------------------------------------- blocks
  const figures = (b: Extract<Block, { type: 'figures' }>) => {
    const n = b.items.length, most = paper.landscape ? 6 : 4, spare = (q: number) => (q - (n % q)) % q;
    // The number in a row that leaves the fewest empty places in the last one.
    const cols = n <= most ? Math.max(n, 3) : [most, most - 1, ...(paper.landscape ? [most - 2] : [])].reduce((a, q) => (spare(q) < spare(a) ? q : a)), gap = 7, cw = (T - gap * (cols - 1)) / cols;
    const prep = b.items.map((it: FigureItem) => {
      const tone = it.value.n === null ? 'plain' : it.tone ?? 'plain', value = numText(it.value, lang), z = it.value.n === null ? 11.5 : width(fix(value, 'b'), 20, 'b') > cw - 18 ? 14 : 20;
      const labels = wrap(it.label, cw - 18, 8.5), values = wrap(value, cw - 18, z, 'b'), notes = it.note ? wrap(it.note, cw - 18, 7.5) : [];
      return { tone, labels, values, z, notes, h: 10 + labels.length * 11 + values.length * (z + 4) + (tone !== 'plain' ? 13 : 0) + notes.length * 9.5 + 5 };
    });
    const rowH = (i: number) => Math.max(...prep.slice(i, i + cols).map((q) => q.h), 48);
    heading(b.title, rowH(0));
    for (let i = 0; i < n; i += cols) {
      const h = rowH(i); need(h);
      prep.slice(i, i + cols).forEach((q, j) => {
        const x = L + j * (cw + gap), t = TONE[q.tone]; let at = y + 8;
        rect(x, y, cw, h, t.bg, t.edge, 0.7);
        for (const r of q.labels) { at += 9; text(r, x + 9, at, 8.5, { c: q.tone === 'plain' ? MUTED : INK }); at += 2; }
        for (const r of q.values) { at += q.z; text(r, x + 9, at, q.z, { f: 'b', c: q.values[0] && b.items[i + j].value.n === null ? MUTED : t.c }); at += 4; }
        if (q.tone !== 'plain') { at += 8; sign(q.tone, x + 9, at, 8); text(w(q.tone), x + 19, at, 8, { f: 'b', c: t.c }); at += 5; }
        for (const r of q.notes) { at += 7.5; text(r, x + 9, at, 7.5, { c: MUTED }); at += 2; }
      });
      y += h + gap;
    }
    y += 3;
  };

  const months = (group: Extract<Block, { type: 'months' }>[]) => {
    const across = group.length === 1 ? 1 : 2, gap = 22, cw = (T - gap * (across - 1)) / across, plot = across === 1 ? 92 : 66;
    const heads = group.map((b) => wrap(b.title, cw, across === 1 ? 12.5 : 10, 'b'));
    const hh = Math.max(...heads.map((h) => h.length)) * (across === 1 ? 16 : 13) + 8, total = hh + 14 + plot + 24;
    need(total); const top = y;
    group.forEach((b, g) => {
      const x0 = L + g * (cw + gap), z = across === 1 ? 12.5 : 10; let at = top + 2;
      for (const r of heads[g]) { at += z; text(r, x0, at, z, { f: 'b', c: HEAD }); at += 3; }
      const base = top + hh + 14 + plot, max = Math.max(1, ...b.points.map((q) => q.value.n ?? 0)), slot = cw / Math.max(1, b.points.length), bw = Math.min(26, slot * 0.62);
      line(x0, base, x0 + cw, base, MUTED, 0.7);
      b.points.forEach((q, i) => {
        const mid = x0 + slot * (i + 0.5), v = q.value;
        if (v.n === null) text(numText(v, lang), mid + 2.5, base - 5, 7, { rot: -90, c: MUTED });
        else {
          const h = v.n === 0 ? 0 : Math.max(1.5, v.n / max * plot), c = q.tone ? TONE[q.tone].c : BAR, s = fix(numText({ n: v.n }, lang)), vz = Math.min(7.5, 7.5 * (slot - 1) / width(s, 7.5, 'b'));
          if (h) rect(mid - bw / 2, base - h, bw, h, c);
          text(s, mid, base - h - 3, vz, { f: 'b', align: 'center' });
        }
        const [a, year] = q.label.split('|'); if (across === 1 || i % 2 === 0 || slot > 24) text(a, mid, base + 9, 7, { align: 'center', c: MUTED }); if (year && (i === 0 || b.points[i - 1].label.split('|')[1] !== year)) text(year, mid, base + 18, 7, { align: 'center', c: MUTED });
      });
    });
    y = top + total + 2;
    for (const b of group) note(b.note);
    y += 4;
  };

  const bars = (b: Extract<Block, { type: 'bars' }>) => {
    const z = 8.5, max = Math.max(1, ...b.items.map((q) => q.value.n ?? 0)), lw = Math.min(T * 0.4, Math.max(60, ...b.items.map((q) => width(fix(q.label), z))) + 10);
    const vw = Math.max(30, ...b.items.map((q) => width(fix(numText(q.value, lang), 'b'), z, 'b'))) + 22, room = T - lw - vw;
    heading(b.title, Math.min(3, b.items.length) * 16);
    for (const q of b.items) {
      const rows = wrap(q.label, lw - 8, z), h = Math.max(15, rows.length * 11 + 4); need(h);
      rows.forEach((r, i) => text(r, L, y + 10.5 + i * 11, z));
      const v = q.value, len = v.n === null ? 0 : v.n / max * room, tone = q.tone ?? 'plain';
      line(L + lw, y + 1, L + lw, y + h - 1, LINE, 0.6);
      if (len > 0) rect(L + lw, y + 3, Math.max(1.5, len), 9, tone === 'plain' ? BAR : TONE[tone].c);
      const vx = L + lw + Math.max(1.5, len) + 5;
      if (tone !== 'plain' && v.n !== null) sign(tone, vx, y + 10.5, 8);
      text(numText(v, lang), vx + (tone !== 'plain' && v.n !== null ? 10 : 0), y + 10.5, z, { f: v.n === null ? 'r' : 'b', c: v.n === null ? MUTED : tone === 'plain' ? INK : TONE[tone].c });
      y += h;
    }
    y += 4; note(b.note); y += 4;
  };

  const table = (b: Extract<Block, { type: 'table' }>) => {
    const cols = b.columns, pad = 5, strong = (c: Cell) => typeof c === 'object' && !isNum(c) && c.strong === true;
    const cut = rowsShown(b.rows.length, b.total, b.more, lang);
    if (!b.rows.length && !b.blank) { heading(b.title, 18); note(b.empty ?? w('none')); y += 4; return; }
    let z = 8.5, ws: number[] = [];
    for (; ; z -= 0.5) {
      const extra = (c: Cell) => (cellTone(c) !== 'plain' && cellText(c, lang) ? z + 2 : 0);
      const min = cols.map((c, i) => 2 * pad + Math.max(...[c.label].flatMap((s) => fix(s, 'b').split(' ')).map((s) => width(s, z, 'b')), ...b.rows.map((r) => extra(r[i]) + Math.max(0, ...fix(cellText(r[i], lang)).split(' ').map((s) => Math.min(width(s, z, 'b'), s.length > 24 ? 90 : 1e4))))));
      // A long heading may take two or three lines; it does not make its column wide.
      const max = cols.map((c, i) => { const body = Math.max(0, ...b.rows.map((r) => extra(r[i]) + width(fix(cellText(r[i], lang)), z, 'b'))); return Math.max(min[i], 2 * pad + 1 + Math.max(body, Math.min(width(fix(c.label, 'b'), z, 'b'), Math.max(body, 74)))); });
      // Short values (dates, states) stay on one line, then the columns that name a row, as far as there is room.
      cols.map((_, i) => i).sort((i, j) => max[i] - max[j]).forEach((i) => { if (max[i] > 112) return; const rest = min.reduce((q, r, j) => q + (j === i ? 0 : r), 0); if (rest + max[i] <= T * 0.96) min[i] = max[i]; });
      cols.forEach((c, i) => { if (!c.grow) return; const rest = min.reduce((q, r, j) => q + (j === i ? 0 : r), 0); min[i] = Math.max(min[i], Math.min(max[i], T * 0.3, T * 0.96 - rest)); });
      const sum = (a: number[]) => a.reduce((q, r) => q + r, 0);
      if (sum(max) <= T) { const share = cols.map((c) => c.grow ?? (c.align === 'right' ? 0 : 1)), s = sum(share) || cols.length; ws = max.map((q, i) => q + (T - sum(max)) * (sum(share) ? share[i] : 1) / s); break; }
      if (sum(min) <= T) { const spare = sum(max) - sum(min) || 1; ws = min.map((q, i) => q + (T - sum(min)) * (max[i] - q) / spare); break; }
      if (z <= 6.5) { ws = min.map((q) => q * T / sum(min)); break; }
    }
    const lh = z + 2.7, headRows = cols.map((c, i) => wrap(c.label, ws[i] - 2 * pad + 0.5, z, 'b')), headH = Math.max(...headRows.map((r) => r.length)) * lh + 7;
    const xs = ws.reduce<number[]>((a, q) => [...a, a[a.length - 1] + q], [L]);
    const head = () => {
      rect(L, y, T, headH, HEAD);
      headRows.forEach((rows, i) => rows.forEach((r, j) => text(r, cols[i].align === 'right' ? xs[i + 1] - pad : xs[i] + pad, y + z + 2.5 + j * lh, z, { f: 'b', c: '#FFFFFF', align: cols[i].align })));
      y += headH;
    };
    const lines = b.rows.map((r) => r.map((c, i) => wrap(cellText(c, lang), ws[i] - 2 * pad + 0.5 - (cellTone(c) !== 'plain' && cellText(c, lang) ? z + 2 : 0), z, strong(c) || cellTone(c) !== 'plain' ? 'b' : 'r')));
    const rowH = (i: number) => Math.max(Math.max(...lines[i].map((q) => q.length)) * lh + 7, b.byHand ? 21 : 0);
    heading(b.title, headH + (cut ? 14 : 0) + (b.rows.length ? rowH(0) + (b.rows.length > 1 ? rowH(1) : 0) : 48));
    if (cut) note(cut, 'waiting');
    head();
    const full = END - RUN - headH;
    b.rows.forEach((r, i) => {
      let part = lines[i], h = rowH(i);
      if (y + Math.min(h, full) > END) { newPage(); head(); }
      while (h > full) { // a single row longer than a page is continued on the next one
        const take = Math.floor((END - y - 7) / lh); draw(r, part.map((q) => q.slice(0, take)), END - y); part = part.map((q) => q.slice(take)); newPage(); head(); h = Math.max(...part.map((q) => q.length)) * lh + 7;
      }
      draw(r, part, h);
    });
    function draw(r: Cell[], part: string[][], h: number) {
      part.forEach((rows, i) => {
        const tone = cellTone(r[i]), gap = isNumCell(r[i]) && (r[i] as Num).n === null, right = cols[i].align === 'right', c = tone !== 'plain' ? TONE[tone].c : gap ? MUTED : INK, f: Face = tone !== 'plain' || strong(r[i]) ? 'b' : 'r';
        if (tone !== 'plain' && rows.join('')) { rect(xs[i], y, ws[i], h, TONE[tone].bg); const w0 = right ? xs[i + 1] - pad - Math.max(...rows.map((q) => width(q, z, f))) - z - 2 : xs[i] + pad; sign(tone, w0, y + z + 2.5, z); }
        const x = right ? xs[i + 1] - pad : xs[i] + pad + (tone !== 'plain' ? z + 2 : 0);
        rows.forEach((s, j) => text(s, x, y + z + 2.5 + j * lh, z, { f, c, align: cols[i].align }));
      });
      if (b.byHand) for (const x of xs) line(x, y, x, y + h, LINE, 0.5);
      y += h; line(L, y, R, y, b.byHand ? LINE : HAIR, 0.5);
    }
    for (let i = 0; i < (b.blank ?? 0); i++) { const h = 23; if (y + h > END) { newPage(); head(); } for (const x of xs) line(x, y, x, y + h, LINE, 0.5); y += h; line(L, y, R, y, LINE, 0.6); }
    y += 5; note(b.note); y += 6;
  };
  const isNumCell = (c: Cell) => isNum(c);

  const facts = (b: Extract<Block, { type: 'facts' }>) => {
    const cols = 2, gap = 18, cw = (T - gap) / cols, lw = Math.min(cw * 0.45, Math.max(...b.items.map(([k]) => width(fix(k), 8.5))) + 10);
    const prep = b.items.map(([k, v]) => { const tone = cellTone(v), a = wrap(k, lw - 6, 8.5), c = wrap(cellText(v, lang) || w('notStated'), cw - lw - (tone !== 'plain' ? 11 : 0), 8.5, tone !== 'plain' ? 'b' : 'r'); return { a, c, tone, h: Math.max(a.length, c.length) * 11.5 + 6 }; });
    heading(b.title, prep[0]?.h ?? 0);
    for (let i = 0; i < prep.length; i += cols) {
      const pair = prep.slice(i, i + cols), h = Math.max(...pair.map((q) => q.h)); need(h);
      pair.forEach((q, j) => {
        const x = L + j * (cw + gap), on = q.tone !== 'plain';
        q.a.forEach((r, n) => text(r, x, y + 11 + n * 11.5, 8.5, { c: MUTED }));
        if (on) sign(q.tone, x + lw, y + 11, 8.5);
        q.c.forEach((r, n) => text(r, x + lw + (on ? 11 : 0), y + 11 + n * 11.5, 8.5, { c: TONE[q.tone].c, f: on ? 'b' : 'r' }));
        line(x, y + h, x + cw, y + h, HAIR, 0.5);
      });
      y += h;
    }
    y += 10;
  };

  const prose = (b: Extract<Block, { type: 'text' }>) => {
    const tone = b.tone ?? 'plain', rows = wrap(b.text, tone === 'plain' ? T : T - 34, 9.5); heading(b.title, Math.min(3, rows.length) * 13.5);
    if (tone !== 'plain') { const h = rows.length * 13 + 11; need(Math.min(h, END - RUN)); rect(L, y, T, h, TONE[tone].bg, TONE[tone].edge); sign(tone, L + 9, y + 15, 9); rows.forEach((r, i) => text(r, L + 24, y + 15 + i * 13, 9.5, { c: TONE[tone].c })); y += h + 8; return; }
    for (const r of rows) { need(13.5); y += 10; text(r, L, y, 9.5); y += 3.5; } y += 6;
  };

  const form = (b: Extract<Block, { type: 'form' }>) => {
    const gap = 12, six = (T + gap) / 6; const lines: { fields: typeof b.fields; h: number }[] = []; let used = 0;
    const height = (q: (typeof b.fields)[number]) => {
      const ww = (q.span ?? 3) * six - gap, lab = wrap(q.label, ww, 8.5).length * 11;
      return lab + (q.kind === 'box' ? (q.lines ?? 3) * 20 : q.kind === 'choice' ? choiceRows(q.choices ?? [], ww).length * 16 + 4 : 21) + 8;
    };
    for (const q of b.fields) { const s = q.span ?? 3; if (!lines.length || used + s > 6) { lines.push({ fields: [], h: 0 }); used = 0; } const l = lines[lines.length - 1]; l.fields.push(q); l.h = Math.max(l.h, height(q)); used += s; }
    heading(b.title, (lines[0]?.h ?? 0));
    for (const l of lines) {
      need(l.h); let x = L;
      for (const q of l.fields) {
        const ww = (q.span ?? 3) * six - gap, lab = wrap(q.label, ww, 8.5); lab.forEach((r, i) => text(r, x, y + 9 + i * 11, 8.5, { c: INK })); const at = y + lab.length * 11 + 2;
        if (q.kind === 'box') { const h = (q.lines ?? 3) * 20; rect(x, at, ww, h, undefined, MUTED, 0.7); for (let i = 1; i < (q.lines ?? 3); i++) line(x + 6, at + i * 20, x + ww - 6, at + i * 20, HAIR, 0.5); }
        else if (q.kind === 'choice') choiceRows(q.choices ?? [], ww).forEach((row, j) => { for (const c of row) { rect(x + c.x, at + 3 + j * 16, 9, 9, undefined, INK, 0.8); text(c.s, x + c.x + 13, at + 10.8 + j * 16, 8.5); } });
        else if (q.kind === 'date') { const mask = lang === 'fr' ? 'JJMMAAAA' : 'DDMMYYYY', bw = Math.min(17, (ww - 12) / 8); for (let i = 0; i < 8; i++) { const bx = x + i * bw + (i > 3 ? 12 : i > 1 ? 6 : 0); rect(bx, at, bw, 19, undefined, MUTED, 0.7); text(mask[i], bx + bw / 2, at + 13, 8, { align: 'center', c: '#8897A8' }); } }
        else line(x, at + 18, x + ww, at + 18, MUTED, 0.7);
        x += ww + gap;
      }
      y += l.h;
    }
    y += 6;
  };
  function choiceRows(choices: string[], ww: number) {
    const rows: { x: number; s: string }[][] = [[]]; let x = 0;
    for (const s of choices) { const cw = 13 + width(fix(s), 8.5) + 14; if (x > 0 && x + cw - 14 > ww) { rows.push([]); x = 0; } rows[rows.length - 1].push({ x, s }); x += cw; }
    return rows;
  }

  const sign2 = (b: Extract<Block, { type: 'sign' }>) => {
    const cols = Math.min(b.people.length, 2), gap = 14, cw = (T - gap * (cols - 1)) / cols, h = 78; heading(b.title, h);
    for (let i = 0; i < b.people.length; i += cols) {
      need(h + 8);
      b.people.slice(i, i + cols).forEach((who, j) => { const x = L + j * (cw + gap); rect(x, y, cw, h, undefined, LINE, 0.8); text(who, x + 9, y + 15, 9, { f: 'b', c: HEAD }); [w('name'), w('signature'), w('date')].forEach((s, n) => { text(s, x + 9, y + 33 + n * 17, 8, { c: MUTED }); line(x + 62, y + 34 + n * 17, x + cw - 9, y + 34 + n * 17, MUTED, 0.6); }); });
      y += h + 10;
    }
  };

  for (let i = 0; i < doc.blocks.length; i++) {
    const b = doc.blocks[i];
    switch (b.type) {
      case 'figures': if (b.items.length) figures(b); break;
      case 'months': { const next = doc.blocks[i + 1], small = b.points.length <= 13 && next?.type === 'months' && next.points.length <= 13; months(small ? [b, next] : [b]); if (small) i++; break; }
      case 'bars': if (b.items.length) bars(b); else { heading(b.title, 14); note(w('none')); } break;
      case 'table': table(b); break;
      case 'facts': if (b.items.length) facts(b); break;
      case 'text': prose(b); break;
      case 'form': form(b); break;
      case 'sign': sign2(b); break;
    }
  }

  // ------------------------------------------------------------- foot of every page
  sheets.forEach((s, i) => {
    ops = s.ops; const at = H - 28; line(L, at - 11, R, at - 11, LINE, 0.7);
    const left = [paper.registration ? `${paper.registration.number} · ${w('check')} ${paper.registration.checkCode}` : doc.form ? doc.title : w('noNumber'), day(paper.registration?.issuedAt ?? doc.preparedAt, lang)].join(' · ');
    const right = w('page', { n: String(i + 1), total: String(sheets.length) }), cls = w(doc.classification === 'CONFIDENTIAL' ? 'confidential' : doc.classification === 'OPEN' ? 'openAll' : 'internal');
    text(right, R, at, 8, { align: 'right', f: 'b' });
    text(cls, R - width(fix(right, 'b'), 8, 'b') - 14, at, 8, { align: 'right', f: 'b', c: doc.classification === 'CONFIDENTIAL' ? TONE.critical.c : MUTED });
    wrap(left, T - 210, 8).slice(0, 2).forEach((r, j) => text(r, L, at + j * 9.5, 8, { c: MUTED }));
  });
  return sheets;
}

/** Wide tables read better on their side. */
export const wantsLandscape = (doc: Doc): boolean => doc.landscape ?? doc.blocks.some((b) => b.type === 'table' && (b.columns as Column[]).length >= 9);

const day = (iso: string, lang: string) => new Date(iso).toLocaleDateString(loc(lang), { day: 'numeric', month: 'long', year: 'numeric' });
export const when = (iso: string, lang: string) => new Date(iso).toLocaleString(loc(lang), { day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** Black modules on white, in capital letters when the address allows it. Level M; the test scans it from the finished page. */
function qr(value: string, x: number, y: number, size: number): Op[] {
  const q = qrcode(0, 'M'); q.addData(value, 'Byte'); q.make(); const n = q.getModuleCount(), quiet = 3, z = size / (n + quiet * 2); let d = '';
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) if (q.isDark(r, c)) { let e = c; while (e + 1 < n && q.isDark(r, e + 1)) e++; d += `M${c} ${r}L${e + 1} ${r}L${e + 1} ${r + 1}L${c} ${r + 1}Z`; c = e; }
  return [{ k: 'r', x, y, w: size, h: size, c: '#FFFFFF' }, { k: 'p', d, x: x + quiet * z, y: y + quiet * z, z, c: '#08202B', crisp: true }];
}
export type { Point };
