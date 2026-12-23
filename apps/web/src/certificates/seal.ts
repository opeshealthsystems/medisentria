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
  let d = ''; for (const way of [1, -1]) for (let j = 0; j < 6; j++) d += ring((a) => 80 + 5.2 * ((1 - share) * Math.sin(way * lobes * a + j * step + turn) + share * Math.sin(second * lobes * a + j * step)), 720); return d;
};
export const beads = Array.from({ length: 60 }, (_, i) => ({ x: 200 + 100.5 * Math.sin((i / 60) * T), y: 200 - 100.5 * Math.cos((i / 60) * T) }));
export const annulus = (outer: number, inner: number) => circle(outer) + circle(inner);
