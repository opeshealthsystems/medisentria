import { memo, useMemo } from 'react';
import { FAMILY } from './font';
import { sealParts, type Op, type Sheet } from './layout';

const n = (v: number) => Math.round(v * 100) / 100;
function draw(o: Op, i: number) {
  switch (o.k) {
    case 't': return <text key={i} x={n(o.x)} y={n(o.y)} fontSize={o.z} fontFamily={`${FAMILY[o.f]}, Inter, sans-serif`} fill={o.c} xmlSpace="preserve" transform={o.rot ? `rotate(${n(o.rot)} ${n(o.x)} ${n(o.y)})` : undefined}>{o.s}</text>;
    case 'r': return <rect key={i} x={n(o.x)} y={n(o.y)} width={n(o.w)} height={n(o.h)} fill={o.c ?? 'none'} stroke={o.sc} strokeWidth={o.sw} strokeDasharray={o.dash} />;
    case 'l': return <line key={i} x1={n(o.x1)} y1={n(o.y1)} x2={n(o.x2)} y2={n(o.y2)} stroke={o.c} strokeWidth={o.sw} />;
    case 'p': return <path key={i} d={o.d} transform={`translate(${n(o.x)} ${n(o.y)}) scale(${o.z})`} fill={o.c ?? 'none'} stroke={o.sc} strokeWidth={o.sw} strokeLinecap="round" strokeLinejoin="round" shapeRendering={o.d.length > 4000 && o.c === '#08202B' ? 'crispEdges' : undefined} />;
    case 'seal': return <g key={i} transform={`translate(${n(o.x)} ${n(o.y)}) scale(${o.size / 600})`}>{sealParts(o.ink).map((s, j) => <path key={j} d={s.d} fill={s.c ?? 'none'} stroke={s.sc} strokeWidth={s.sw} strokeLinecap="round" strokeLinejoin="round" />)}</g>;
  }
}

/** One page exactly as it is printed. The words are real text; for a screen reader the page is one picture, and the reading version beside it holds the same content in order. */
export const SheetView = memo(function SheetView({ sheet, label }: { sheet: Sheet; label?: string }) {
  const parts = useMemo(() => [...sheet.back, ...sheet.ops].map(draw), [sheet]);
  return <svg className="prn-sheet" viewBox={`0 0 ${sheet.w} ${sheet.h}`} focusable="false" style={{ fontKerning: 'none' }} {...(label ? { role: 'img', 'aria-label': label } : { 'aria-hidden': true })}><rect width={sheet.w} height={sheet.h} fill="#FFFFFF" />{parts}</svg>;
});
