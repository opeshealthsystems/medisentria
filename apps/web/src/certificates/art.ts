/** The drawn layers of a certificate (docs/design/vaccination-certificates.md, sections 3 to 5). Everything is a formula; there are no image files. */
const f = (v: number) => v.toFixed(1);
const TURN = Math.PI * 2;

/** DNA strand from top to bottom: six fine lines for each side, with double rungs. */
export function dna(w: number, h: number, turns: number, shift = 0): { sides: string; rungs: string } {
  const A = w * 0.36, cx = w / 2 - 4; let sides = '', rungs = '';
  for (const s of [1, -1]) for (let j = 0; j < 6; j++) for (let y = 0; y <= h; y += 4) sides += `${y ? 'L' : 'M'}${f(cx + s * A * Math.sin((y / h) * turns * TURN + shift) + j * 1.7)} ${y}`;
  for (let y = 6; y < h; y += 9) { const s = A * Math.sin((y / h) * turns * TURN + shift); if (Math.abs(s) > w * 0.07) rungs += `M${f(cx + s + 4)} ${y}L${f(cx - s + 4)} ${y}M${f(cx + s + 4)} ${y + 2}L${f(cx - s + 4)} ${y + 2}`; }
  return { sides, rungs };
}

const BEAT = [[0, 0], [0.3, 0], [0.35, -0.12], [0.4, 0], [0.45, 0], [0.48, 0.15], [0.52, -1], [0.56, 0.42], [0.6, 0], [0.68, 0], [0.74, -0.22], [0.8, 0], [1, 0]];
export function heartbeat(w: number, y: number, height: number, beats: number, lines = 5): string {
  const per = w / beats; let d = '';
  for (let j = 0; j < lines; j++) for (let k = 0; k < beats; k++) d += BEAT.map(([x, v], i) => `${i || k ? 'L' : 'M'}${f((k + x) * per)} ${f(y + j * 2.2 + v * height)}`).join('');
  return d;
}

/** Woven border: four waves on each side. m: distance from the edge to the middle of the border. */
export function border(w: number, h: number, m: number, a = 5): string {
  let d = '';
  const side = (len: number, at: (x: number, v: number) => string) => { const waves = Math.round(len / 38); for (let j = 0; j < 4; j++) for (let x = 0; x <= len; x += 3) d += (x ? 'L' : 'M') + at(x, a * Math.sin((x / len) * TURN * waves + (j * Math.PI) / 2)); };
  side(w - 2 * m, (x, v) => `${f(m + x)} ${f(m + v)}`); side(w - 2 * m, (x, v) => `${f(m + x)} ${f(h - m + v)}`);
  side(h - 2 * m, (x, v) => `${f(m + v)} ${f(m + x)}`); side(h - 2 * m, (x, v) => `${f(w - m + v)} ${f(m + x)}`);
  return d;
}

/** The rosette of one certificate: petals, inner rhythm, depth and turn all come from its fingerprint, so a changed paper no longer matches what the checking page draws. */
export function rosette(cx: number, cy: number, R: number, fingerprint: string, rings = 8): string {
  const b = (i: number) => parseInt(fingerprint.slice(i * 2, i * 2 + 2), 16) || 0;
  const petals = 7 + (b(0) % 8), inner = 2 + (b(1) % 4), third = 3 + (b(2) % 9), depth = 0.26 + (b(3) / 255) * 0.14, turn = (b(4) / 255) * TURN, wave = 0.04 + (b(5) / 255) * 0.08;
  let d = '';
  for (let j = 0; j < rings; j++) for (let i = 0; i <= 720; i++) {
    const t = (i / 720) * TURN, r = R * (1 - j * 0.075) * (1 - depth - wave + depth * Math.cos(petals * t) * Math.cos(inner * t) + wave * Math.sin(third * t));
    d += `${i ? 'L' : 'M'}${f(cx + r * Math.cos(t + turn))} ${f(cy + r * Math.sin(t + turn))}`;
  }
  return d;
}

export type GermKey = 'yf' | 'po' | 'co' | 'me' | 'ch' | 'ms' | 'eb' | 'mp' | 'any';
/** Simplified drawing of the germ on a 100 by 100 field, as SVG inside a group that sets the stroke. The colour is one of our own constants, never text from a person. */
export function germ(k: GermKey, c: string): string {
  type P = [number, number];
  const T = TURN, P = (r: number, a: number, x = 50, y = 50): P => [x + r * Math.cos(a), y + r * Math.sin(a)], L = (a: P, b: P) => `M${f(a[0])} ${f(a[1])}L${f(b[0])} ${f(b[1])}`;
  const C = (x: number, y: number, r: number, z = '') => `<circle cx="${f(x)}" cy="${f(y)}" r="${r}" ${z}/>`, F = `fill="${c}" stroke="none"`, S = `fill="${c}" fill-opacity=".14"`;
  const ring = (N: number, R: number, o = 0) => Array.from({ length: N }, (_, i) => P(R, (i / N) * T + o)), poly = (p: P[], z = '') => `<path d="M${p.map((q) => q.map(f).join(' ')).join('L')}Z" ${z}/>`;
  let g = '';
  if(k==='yf'){g=C(50,50,38,S);for(let y=0;y<4;y++){const R=[8,17,26,34][y],N=[5,10,15,20][y];for(const q of ring(N,R,y*.3))g+=C(...q,3.1)}g+=C(50,50,2.6,F)}
  if(k==='po'){const h=ring(6,42,-T/4),m=ring(3,21,T/4);g=poly(h,S)+poly(m);let d='';h.forEach(q=>{m.forEach(w=>{if(Math.hypot(q[0]-w[0],q[1]-w[1])<41)d+=L(q,w)})});g+=`<path d="${d}"/>`;for(const q of [...h,...m])g+=C(...q,3.4,F)}
  if(k==='co'){g=C(50,50,29,S)+C(50,50,24,'stroke-dasharray="2 3"');for(let i=0;i<16;i++){const a=i/16*T;g+=`<path d="${L(P(29,a),P(39,a))}" stroke-width="2"/>`+C(...P(41.5,a),3.4,F)}for(const q of [...ring(3,9),...ring(6,17,.5)])g+=C(...q,2)}
  if(k==='me'){for(const [x,y,a] of [[35,34,-25],[66,60,20],[31,74,60]])g+=`<g transform="rotate(${a} ${x} ${y})"><path d="M${x-1.5} ${y-13}a13 13 0 1 0 0 26zM${x+1.5} ${y-13}a13 13 0 1 1 0 26z" ${S}/><path d="M${x-5} ${y-7}a8 8 0 0 0 0 14M${x+5} ${y-7}a8 8 0 0 1 0 14"/></g>`;g+=C(50,50,46,'stroke-dasharray="1 4"')}
  if(k==='ch'){g=`<path d="M17 60C18 30 45 14 69 24c10 4 9 18-2 18C52 40 41 47 38 63c-2 12-21 9-21-3z" ${S}/><path d="M25 58c2-18 16-29 38-26" stroke-dasharray="2 4"/><path d="M75 34c8 2 6 11 12 13s-1 11 5 14-3 11 1 17" stroke-width="2"/>`}
  if(k==='ms'){const b=Array.from({ length: 48 }, (_, i) =>P(33+2.2*Math.sin(i/48*T*3)+1.6*Math.cos(i/48*T*5),i/48*T));g=poly(b,S);for(let i=0;i<48;i+=2){const a=i/48*T,R=33+2.2*Math.sin(a*3)+1.6*Math.cos(a*5);g+=`<path d="${L(P(R,a),P(R+7,a))}" stroke-width="${i%4?1.4:2.4}"/>`}g+='<path d="M31 47c7-13 13 11 20-2s13 9 19-1M33 61c6-11 12 9 18-2s11 7 16-1" stroke-width="2"/>'}
  if(k==='eb'){const w='M20 84C8 66 28 58 41 65S69 70 62 50 34 38 38 22 70 8 82 24 74 44 66 34';g=`<path d="${w}" stroke-width="11" stroke-linecap="round" opacity=".26"/><path d="${w}" stroke-width="11.5" stroke-dasharray="1.1 2.6"/><path d="${w}" stroke-width="2"/>`}
  if(k==='mp'){g=`<rect x="11" y="22" width="78" height="56" rx="25" ${S}/><rect x="16" y="27" width="68" height="46" rx="20"/><path d="M27 40c9-7 16 4 23 4s14-11 23-4 9 13 0 20-16-4-23-4-14 11-23 4-9-13 0-20z" fill="${c}" fill-opacity=".3"/><path d="M42 33c5 4 11 4 16 0M42 67c5-4 11-4 16 0" stroke-width="2"/>`}
  if (k === 'any') g = C(50, 50, 34, S) + ring(12, 34).map((q) => C(q[0], q[1], 3.4, F)).join('') + ring(6, 17).map((q) => C(q[0], q[1], 4)).join('') + C(50, 50, 4, F);
  return g;
}
