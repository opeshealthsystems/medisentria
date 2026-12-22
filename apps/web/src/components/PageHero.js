import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { usePub } from './PublicShell';
import '../pages/pageHero.css';
/**
 * Shared header for the public information pages (atlas direction): dark ink band, small kicker, the one h1 in the serif face,
 * a calm lead paragraph and one restrained linework figure. The figure is decorative (aria-hidden); its caption is plain text.
 */
export function PageHero({ id, title, lead, art, caption, children }) {
    const p = usePub();
    return (_jsx("section", { className: "p-surface-ink page-hero", "aria-labelledby": id, children: _jsxs("div", { className: "p-container page-hero-inner", children: [_jsxs("div", { className: "page-hero-copy", children: [_jsx("p", { className: "p-kicker p-rise", children: p('pub.pilotBadge') }), _jsx("h1", { id: id, className: "page-hero-title p-rise", children: title }), _jsx("p", { className: "p-lead page-hero-lead p-rise", children: lead }), children] }), art && (_jsxs("figure", { className: "p-figure page-hero-figure p-rise", children: [_jsx("div", { className: "page-hero-art", "aria-hidden": "true", children: art }), caption && _jsx("figcaption", { className: "p-caption", children: caption })] }))] }) }));
}
/* ---- Linework figures (decorative, flat, stroke-only; colour comes from CSS so they follow the surface) ---- */
const TAU = Math.PI * 2;
/** Double helix as precise linework: two strands, base-pair rungs at even spacing, one amber base pair. */
export function HelixLines() {
    const W = 360, H = 220, cy = 110, amp = 62, period = 120, rungs = 36;
    const pts = (sign) => Array.from({ length: 73 }, (_, i) => { const x = (i / 72) * W; return `${x.toFixed(1)},${(cy + sign * amp * Math.sin((x / period) * TAU)).toFixed(1)}`; }).join(' ');
    return (_jsxs("svg", { viewBox: `0 0 ${W} ${H}`, className: "fig-svg", focusable: "false", children: [Array.from({ length: rungs }, (_, i) => {
                const x = ((i + 0.5) / rungs) * W;
                const y = amp * Math.sin((x / period) * TAU);
                return _jsx("line", { x1: x, x2: x, y1: cy - y, y2: cy + y, className: i === 21 ? 'fig-accent' : 'fig-fine' }, i);
            }), _jsx("polyline", { points: pts(1), className: "fig-line", fill: "none" }), _jsx("polyline", { points: pts(-1), className: "fig-line", fill: "none" })] }));
}
/** Concentric rings with graduated ticks, one sweep line and a few signal points. */
export function RingLines() {
    const C = 110, radii = [28, 52, 76, 100];
    const ticks = Array.from({ length: 72 }, (_, i) => { const a = (i / 72) * TAU, r1 = 100, r2 = i % 6 === 0 ? 108 : 104; return { i, x1: C + r1 * Math.cos(a), y1: C + r1 * Math.sin(a), x2: C + r2 * Math.cos(a), y2: C + r2 * Math.sin(a) }; });
    const dots = [[0.62, -0.4, true], [-0.5, 0.35, false], [0.2, 0.7, false], [-0.15, -0.65, false]];
    return (_jsxs("svg", { viewBox: "0 0 220 220", className: "fig-svg fig-square", focusable: "false", children: [radii.map((r) => _jsx("circle", { cx: C, cy: C, r: r, className: "fig-fine", fill: "none" }, r)), ticks.map((t) => _jsx("line", { x1: t.x1, y1: t.y1, x2: t.x2, y2: t.y2, className: "fig-fine" }, t.i)), _jsx("line", { x1: C - 100, y1: C, x2: C + 100, y2: C, className: "fig-fine" }), _jsx("line", { x1: C, y1: C - 100, x2: C, y2: C + 100, className: "fig-fine" }), _jsx("line", { x1: C, y1: C, x2: C + 90 * Math.cos(-0.7), y2: C + 90 * Math.sin(-0.7), className: "fig-accent" }), dots.map(([dx, dy, hot], i) => _jsx("circle", { cx: C + dx * 100, cy: C + dy * 100, r: hot ? 5 : 3.5, className: hot ? 'fig-dot-hot' : 'fig-dot' }, i))] }));
}
