export type Seg = ['M' | 'L', number, number] | ['C', number, number, number, number, number, number] | ['Z'];

const cache = new Map<string, Seg[]>();
/** An SVG path as moves, lines and curves in absolute numbers, for the PDF. Covers what the platform's own drawings use (M L H V C Q Z, large and small letters); anything else is refused rather than drawn wrongly. */
export function parsePath(d: string): Seg[] {
  const known = cache.get(d); if (known) return known;
  const out: Seg[] = [], tokens = d.match(/[a-zA-Z]|-?(?:\d+\.?\d*|\.\d+)(?:e-?\d+)?/g) ?? [];
  let i = 0, cmd = '', x = 0, y = 0, sx = 0, sy = 0;
  const n = () => Number(tokens[i++]);
  while (i < tokens.length) {
    if (/[a-zA-Z]/.test(tokens[i])) cmd = tokens[i++];
    const rel = cmd === cmd.toLowerCase(), ox = rel ? x : 0, oy = rel ? y : 0;
    switch (cmd.toUpperCase()) {
      case 'M': x = ox + n(); y = oy + n(); sx = x; sy = y; out.push(['M', x, y]); cmd = rel ? 'l' : 'L'; break;
      case 'L': x = ox + n(); y = oy + n(); out.push(['L', x, y]); break;
      case 'H': x = ox + n(); out.push(['L', x, y]); break;
      case 'V': y = oy + n(); out.push(['L', x, y]); break;
      case 'C': { const p = [ox + n(), oy + n(), ox + n(), oy + n(), ox + n(), oy + n()] as const; x = p[4]; y = p[5]; out.push(['C', ...p]); break; }
      case 'Q': { const qx = ox + n(), qy = oy + n(), ex = ox + n(), ey = oy + n(); out.push(['C', x + (qx - x) * 2 / 3, y + (qy - y) * 2 / 3, ex + (qx - ex) * 2 / 3, ey + (qy - ey) * 2 / 3, ex, ey]); x = ex; y = ey; break; }
      case 'Z': out.push(['Z']); x = sx; y = sy; break;
      default: throw new Error(`path ${cmd}`);
    }
  }
  cache.set(d, out);
  return out;
}
/** A circle as four curves. */
export function circlePath(cx: number, cy: number, r: number): string {
  const k = r * 0.5523; return `M${cx + r} ${cy}C${cx + r} ${cy + k} ${cx + k} ${cy + r} ${cx} ${cy + r}C${cx - k} ${cy + r} ${cx - r} ${cy + k} ${cx - r} ${cy}C${cx - r} ${cy - k} ${cx - k} ${cy - r} ${cx} ${cy - r}C${cx + k} ${cy - r} ${cx + r} ${cy - k} ${cx + r} ${cy}Z`;
}
