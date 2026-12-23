// The seal, drawn on a 400 by 400 field around (200, 200). All shapes are computed, so it stays sharp at any size and on any printer.
const T = Math.PI * 2, n = (v: number) => v.toFixed(2);
const ring = (r: (a: number) => number, steps: number) => { let d = ''; for (let i = 0; i < steps; i++) { const a = (i / steps) * T, q = r(a); d += `${i ? 'L' : 'M'}${n(200 + q * Math.cos(a))} ${n(200 + q * Math.sin(a))}`; } return d + 'Z'; };
const circle = (r: number) => `M${200 - r} 200a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0Z`;
/** The path letters stand on. Upper letters read clockwise, lower ones the other way, so both stay upright. */
export const arc = (r: number, lower: boolean) => (lower ? `M${200 - r} 200A${r} ${r} 0 0 0 ${200 + r} 200` : `M${200 - r} 200A${r} ${r} 0 0 1 ${200 + r} 200`);
export const fullArc = (r: number) => `M${200 - r} 200A${r} ${r} 0 1 1 ${200 + r} 200A${r} ${r} 0 1 1 ${200 - r} 200`;

/** Milled edge: 72 teeth. */
export const edge = ring((a) => 194 + 4.5 * Math.cos(72 * a), 720);
/** Woven band: ten crossing lines and their mirror image make a mesh. The two turn against each other on a live seal. */
export const weave = (way: 1 | -1) => { let d = ''; for (let j = 0; j < 10; j++) d += ring((a) => 166.5 + 14.5 * Math.sin(way * 18 * a + (j / 10) * T) * (0.72 + 0.28 * Math.cos(36 * a)), 1080); return d; };
/** Fine band between the lettered ring and the emblem, from the certificate's own fingerprint: its lobes, bundles and rhythm differ from seal to seal. */
export const own = (fingerprint: string) => {
  const v = (k: number) => parseInt(fingerprint.slice(k * 2, k * 2 + 2), 16) || 0, lobes = 9 + (v(0) % 15), second = 2 + (v(1) % 6), share = 0.25 + (v(2) % 40) / 100, step = 0.3 + (v(3) % 30) / 100, turn = (v(4) / 256) * T;
  let d = ''; for (const way of [1, -1]) for (let j = 0; j < 6; j++) d += ring((a) => 75.5 + 7.5 * ((1 - share) * Math.sin(way * lobes * a + j * step + turn) + share * Math.sin(second * lobes * a + j * step)), 720); return d;
};
export const beads = Array.from({ length: 60 }, (_, i) => ({ x: 200 + 100.5 * Math.sin((i / 60) * T), y: 200 - 100.5 * Math.cos((i / 60) * T) }));
export const annulus = (outer: number, inner: number) => circle(outer) + circle(inner);

/** The staff of Asclepius with its one snake: back passes behind the staff, front lies over it, bends join the two. */
export const emblem = (() => {
  const turns = 2.25, N = 240, start = Math.PI / 2, at = (t: number) => { const f = start + t * turns * T; return { x: 200 + (27 - 15 * t) * Math.sin(f), y: 161 + 80 * t, over: Math.cos(f) <= 0, bend: Math.abs(Math.sin(f)) > 0.62, w: 6.6 - 5.8 * t ** 2.2 }; };
  const part = (keep: (p: ReturnType<typeof at>) => boolean) => {
    let d = '', run: number[] = [];
    const end = () => {
      if (run.length > 1) { const side = (s: number) => run.map((i) => { const p = at(i / N), a = at(Math.max(0, i - 1) / N), b = at(Math.min(N, i + 1) / N), l = Math.hypot(b.x - a.x, b.y - a.y) || 1; return `${n(p.x - (s * p.w * (b.y - a.y)) / l)} ${n(p.y + (s * p.w * (b.x - a.x)) / l)}`; }); d += `M${side(1).join('L')}L${side(-1).reverse().join('L')}Z`; }
      run = [];
    };
    for (let i = 0; i <= N; i++) if (keep(at(i / N))) run.push(i); else end();
    end(); return d;
  };
  return { back: part((p) => !p.over), front: part((p) => p.over), bends: part((p) => p.bend), staff: 'M194 156Q200 151 206 156L203.4 258Q200 264 196.6 258Z', knob: { y: 147, r: 8.4 }, head: 'M220.4 163C216 152 220 142 230 140C239 138.5 247 142 252 148C247 155 239 156.5 233 156.500C231.5 159 233.5 162 233.6 165Z', eye: { x: 236, y: 146 }, tongue: 'M251 148l7 1.500l4.5 -2m-4.5 2l3.5 3.5' };
})();
