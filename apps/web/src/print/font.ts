import regular from './fonts/docinter-400.ttf?url';
import bold from './fonts/docinter-650.ttf?url';
import serif from './fonts/docnewsreader-600.ttf?url';

export type Face = 'r' | 'b' | 's';
export const FAMILY: Record<Face, string> = { r: 'DocInter', b: 'DocInterBold', s: 'DocNewsreader' };
export const FILES: Record<Face, string> = { r: regular, b: bold, s: serif };

/** The widths of a font, read from the font file itself: preview, paper and PDF break lines at the same place because they share these numbers. */
export interface Metrics { has: (c: number) => boolean; width: (c: number) => number }
export function readFont(buffer: ArrayBuffer): Metrics {
  const v = new DataView(buffer), at: Record<string, number> = {};
  for (let i = 0; i < v.getUint16(4); i++) { const o = 12 + i * 16; at[String.fromCharCode(v.getUint8(o), v.getUint8(o + 1), v.getUint8(o + 2), v.getUint8(o + 3))] = v.getUint32(o + 8); }
  const em = v.getUint16(at.head + 18), longs = v.getUint16(at.hhea + 34);
  let sub = 0;
  for (let i = 0; i < v.getUint16(at.cmap + 2); i++) { const s = at.cmap + v.getUint32(at.cmap + 4 + i * 8 + 4); if (v.getUint16(s) === 4) sub = s; }
  if (!sub) throw new Error('font without a character table');
  const n = v.getUint16(sub + 6) / 2, glyphs = new Map<number, number>();
  for (let i = 0; i < n; i++) {
    const end = v.getUint16(sub + 14 + i * 2), start = v.getUint16(sub + 16 + n * 2 + i * 2), delta = v.getUint16(sub + 16 + n * 4 + i * 2), ro = sub + 16 + n * 6 + i * 2, range = v.getUint16(ro);
    for (let c = start; c <= end && c !== 0xffff; c++) {
      let g = range === 0 ? c : v.getUint16(ro + range + (c - start) * 2);
      if (g !== 0 || range === 0) g = (g + delta) & 0xffff;
      if (g) glyphs.set(c, v.getUint16(at.hmtx + Math.min(g, longs - 1) * 4) / em);
    }
  }
  return { has: (c) => glyphs.has(c), width: (c) => glyphs.get(c) ?? 0.6 };
}

export type Fonts = Record<Face, Metrics>;
export interface FontSet { metrics: Fonts; bytes: Record<Face, ArrayBuffer> }

/** Characters the fonts do not hold are replaced here once, so every output shows the same thing: narrow spaces become ordinary ones, an unknown letter loses its accent, and what is left becomes "?". */
export function clean(s: string, m: Metrics): string {
  let out = '';
  for (const ch of s.normalize('NFC').replace(/[\u202f\u2007\u2009]/g, '\u00a0').replace(/\u2192/g, '>').replace(/[\r\n\t]+/g, ' ')) {
    const c = ch.codePointAt(0)!;
    if (c === 0xad || (c >= 0x200b && c <= 0x200f) || c < 32) continue;
    if (m.has(c)) out += ch;
    else { const base = ch.normalize('NFD')[0]; out += base !== ch && m.has(base.codePointAt(0)!) ? base : '?'; }
  }
  return out;
}
export function textWidth(s: string, size: number, m: Metrics): number { let w = 0; for (const ch of s) w += m.width(ch.codePointAt(0)!); return w * size; }

let loading: Promise<FontSet> | null = null;
/** Loads the three font files of the platform once, for measuring, for the screen and for the PDF. Nothing comes from another address. */
export function loadFonts(): Promise<FontSet> {
  loading ??= (async () => {
    const faces: Face[] = ['r', 'b', 's'];
    const files = await Promise.all(faces.map(async (f) => { const r = await fetch(FILES[f]); if (!r.ok) throw new Error('font'); return r.arrayBuffer(); }));
    if (typeof FontFace === 'function') await Promise.all(faces.map(async (f, i) => { const face = new FontFace(FAMILY[f], files[i].slice(0)); await face.load(); document.fonts.add(face); }));
    const by = <T,>(g: (b: ArrayBuffer) => T) => Object.fromEntries(faces.map((f, i) => [f, g(files[i])])) as Record<Face, T>;
    return { metrics: by(readFont), bytes: by((b) => b) };
  })().catch((e) => { loading = null; throw e; });
  return loading;
}
