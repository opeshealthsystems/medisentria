import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useId } from 'react';
import { useAuthText } from '../authText';
import '../sentinel.css';
/**
 * Animated sign-in scene: a large ground-station dish, carried on a DNA-helix pillar, sweeps a scan beam across the sky.
 * The beam leaves a stepped trailing sweep, sends pulse waves outward, and a lock-on reticle snaps onto each microbe the
 * moment the beam crosses it. Pure SVG + CSS (no library, no data). Decorative: the SVG is aria-hidden; the scan log is real text.
 * Flat only: solid fills and strokes, no gradient, glow, blur or shadow. Under reduced motion everything rests.
 *
 * Timing: the beam sweeps from 78 to 10 degrees above the horizon in 7 s and returns in 1 s (8 s cycle). A target at elevation
 * phi is crossed at (78-phi)/68 x 7 s, so its lock animation is delayed by that time and repeats every 8 s.
 */
const PIVOT = { x: 150, y: 290 };
const GROUND_Y = 446;
const SWEEP_SECONDS = 7;
const rad = (d) => (d * Math.PI) / 180;
const TARGETS = [
    { kind: 'virus', elevation: 62, radius: 270, label: 'auth.scanVirus', bob: 9 },
    { kind: 'blood', elevation: 52, radius: 200, label: 'auth.scanBlood', bob: 11 },
    { kind: 'bacterium', elevation: 44, radius: 340, label: 'auth.scanBacterium', bob: 13 },
    { kind: 'parasite', elevation: 30, radius: 310, label: 'auth.scanParasite', bob: 10 },
    { kind: 'cocci', elevation: 20, radius: 250, label: 'auth.scanCocci', bob: 12 },
];
const place = (t) => ({ x: PIVOT.x + t.radius * Math.cos(rad(t.elevation)), y: PIVOT.y - t.radius * Math.sin(rad(t.elevation)) });
const delayOf = (t) => Math.max(0, ((78 - t.elevation) / 68) * SWEEP_SECONDS - 0.3);
function Virus() {
    const spikes = Array.from({ length: 14 }, (_, i) => rad((360 / 14) * i));
    return (_jsxs("g", { children: [spikes.map((a, i) => _jsxs("g", { children: [_jsx("line", { x1: 15 * Math.cos(a), y1: 15 * Math.sin(a), x2: 23 * Math.cos(a), y2: 23 * Math.sin(a), className: "sn-line" }), _jsx("circle", { cx: 25 * Math.cos(a), cy: 25 * Math.sin(a), r: "2.4", className: "sn-dot-fill" })] }, i)), _jsx("circle", { r: "15", className: "sn-body" }), _jsx("circle", { r: "7", className: "sn-line sn-thin" }), _jsx("circle", { cx: "-4", cy: "-3", r: "1.6", className: "sn-dot-fill" }), _jsx("circle", { cx: "4", cy: "4", r: "1.6", className: "sn-dot-fill" })] }));
}
function Bacterium() {
    return (_jsxs("g", { children: [_jsx("path", { d: "M26 2 C38 -8 46 10 58 0 S72 8 80 0", className: "sn-line sn-thin sn-dim" }), _jsx("path", { d: "M26 7 C36 14 48 -2 60 8 S72 2 78 8", className: "sn-line sn-thin sn-dim" }), _jsx("rect", { x: "-28", y: "-10", width: "56", height: "20", rx: "10", className: "sn-body" }), _jsx("path", { d: "M-16 0 C-10 -5 -4 5 2 0 S12 -4 18 1", className: "sn-line sn-thin sn-dim" })] }));
}
function Parasite() {
    return (_jsxs("g", { children: [_jsx("path", { d: "M-34 8 C-24 -16 -10 16 2 -6 S24 10 34 -10", className: "sn-line sn-thick" }), _jsx("path", { d: "M-34 14 C-24 -10 -10 22 2 0 S24 16 34 -4", className: "sn-line sn-thin sn-dim" }), _jsx("ellipse", { cx: "-4", cy: "-1", rx: "5", ry: "3.4", className: "sn-body" }), _jsx("path", { d: "M34 -10 C44 -24 54 -14 62 -26", className: "sn-line sn-thin" })] }));
}
function Cocci() {
    return _jsx("g", { children: [-26, -9, 8, 25].map((x, i) => _jsx("circle", { cx: x, cy: i % 2 ? 5 : -5, r: "9.5", className: "sn-body" }, x)) });
}
function BloodStage() {
    return (_jsxs("g", { children: [_jsx("circle", { r: "22", className: "sn-body" }), _jsx("circle", { r: "13", className: "sn-line sn-thin sn-dim" }), _jsx("circle", { cx: "-4", cy: "-2", r: "7", className: "sn-ring-accent" }), _jsx("circle", { cx: "2", cy: "-2", r: "2.6", className: "sn-accent-fill" })] }));
}
const ART = { virus: Virus, bacterium: Bacterium, parasite: Parasite, cocci: Cocci, blood: BloodStage };
/** A double helix drawn over extra periods so translating by exactly one period loops seamlessly. */
function Helix({ x, top, bottom, period, amp, rung, className }) {
    const pts = (phase) => { const out = []; for (let y = top - period; y <= bottom + period; y += 4)
        out.push(`${(x + amp * Math.sin((2 * Math.PI * y) / period + phase)).toFixed(1)} ${y}`); return 'M' + out.join(' L'); };
    const rungs = [];
    for (let y = top - period; y <= bottom + period; y += rung) {
        const dx = amp * Math.sin((2 * Math.PI * y) / period);
        rungs.push(_jsx("line", { x1: x + dx, y1: y, x2: x - dx, y2: y, className: "sn-rung" }, y));
    }
    return _jsxs("g", { className: className, children: [rungs, _jsx("path", { d: pts(0), className: "sn-strand" }), _jsx("path", { d: pts(Math.PI), className: "sn-strand sn-strand-b" })] });
}
function Dish({ core, soft }) {
    const ribs = [-72, -48, -24, 0, 24, 48, 72].map((d) => ({ x: 16 * Math.cos(rad(d - 90 + 90)), y: 92 * Math.sin(rad(d)) }));
    return (_jsxs("g", { children: [_jsx("path", { d: "M164 0 L418 -48 A258 258 0 0 1 418 48 Z", fill: `url(#${soft})`, className: "sn-trail sn-trail-3" }), _jsx("path", { d: "M164 0 L418 -48 A258 258 0 0 1 418 48 Z", fill: `url(#${soft})`, className: "sn-trail sn-trail-2" }), _jsx("path", { d: "M164 0 L418 -48 A258 258 0 0 1 418 48 Z", fill: `url(#${soft})`, className: "sn-trail sn-trail-1" }), _jsx("path", { d: "M164 0 L418 -34 A256 256 0 0 1 418 34 Z", fill: `url(#${soft})` }), _jsx("path", { d: "M164 0 L418 -16 A255 255 0 0 1 418 16 Z", fill: `url(#${core})` }), _jsx("line", { x1: "164", y1: "0", x2: "418", y2: "0", stroke: `url(#${core})`, strokeWidth: "2.5", strokeLinecap: "round" }), [0, 0.6, 1.2].map((d) => _jsx("path", { d: "M0 -40 A46 46 0 0 1 0 40", className: "sn-pulse", style: { animationDelay: `${d}s` } }, d)), _jsxs("g", { transform: "scale(1.32)", children: [_jsx("path", { d: "M0 -92 C-62 -44 -62 44 0 92 Z", className: "sn-bowl" }), _jsx("ellipse", { cx: "0", cy: "0", rx: "17", ry: "92", className: "sn-face" }), _jsx("ellipse", { cx: "0", cy: "0", rx: "11", ry: "60", className: "sn-line sn-thin sn-dim" }), _jsx("ellipse", { cx: "0", cy: "0", rx: "5", ry: "28", className: "sn-line sn-thin sn-dim" }), ribs.map((r, i) => _jsx("line", { x1: "0", y1: "0", x2: r.x, y2: r.y, className: "sn-rib" }, i)), _jsx("ellipse", { cx: "0", cy: "0", rx: "17", ry: "92", className: "sn-rim" }), _jsx("line", { x1: "0", y1: "0", x2: "112", y2: "0", className: "sn-line sn-thick" }), _jsx("line", { x1: "14", y1: "-88", x2: "112", y2: "0", className: "sn-line" }), _jsx("line", { x1: "14", y1: "88", x2: "112", y2: "0", className: "sn-line" }), _jsx("polygon", { points: "104,-8 122,-4 122,4 104,8", className: "sn-body" }), _jsx("circle", { cx: "124", cy: "0", r: "4.5", className: "sn-accent-fill" })] })] }));
}
export function SentinelScene({ variant = 'panel' }) {
    const a = useAuthText();
    const uid = useId().replace(/:/g, '');
    const clipSide = `sn-clip-${uid}`, clipPillar = `sn-pillar-${uid}`;
    const stars = [[40, 40], [96, 150], [210, 52], [330, 30], [480, 70], [520, 150], [60, 250], [250, 130], [455, 215], [395, 30], [560, 40], [30, 330]];
    const ticks = Array.from({ length: 15 }, (_, i) => 10 + i * 5); // elevation ticks on the outer range ring
    return (_jsxs("figure", { className: `sn sn-${variant}`, children: [_jsxs("svg", { className: "sn-svg", viewBox: "0 0 640 496", preserveAspectRatio: "xMidYMid meet", "aria-hidden": "true", focusable: "false", children: [_jsxs("defs", { children: [_jsx("clipPath", { id: clipSide, children: _jsx("rect", { x: "560", y: "30", width: "80", height: "416" }) }), _jsxs("linearGradient", { id: `sn-core-${uid}`, gradientUnits: "userSpaceOnUse", x1: "164", y1: "0", x2: "418", y2: "0", children: [_jsx("stop", { offset: "0", stopColor: "#FFF4D8", stopOpacity: "0.95" }), _jsx("stop", { offset: "0.4", stopColor: "#F8D28A", stopOpacity: "0.55" }), _jsx("stop", { offset: "1", stopColor: "#F0A640", stopOpacity: "0" })] }), _jsxs("linearGradient", { id: `sn-soft-${uid}`, gradientUnits: "userSpaceOnUse", x1: "164", y1: "0", x2: "418", y2: "0", children: [_jsx("stop", { offset: "0", stopColor: "#F8D28A", stopOpacity: "0.34" }), _jsx("stop", { offset: "0.5", stopColor: "#F0A640", stopOpacity: "0.12" }), _jsx("stop", { offset: "1", stopColor: "#F0A640", stopOpacity: "0" })] }), _jsx("clipPath", { id: clipPillar, children: _jsx("rect", { x: PIVOT.x - 36, y: PIVOT.y + 8, width: "72", height: GROUND_Y - PIVOT.y - 8 }) })] }), stars.map(([x, y]) => _jsx("circle", { cx: x, cy: y, r: "1.6", className: "sn-star" }, `${x}${y}`)), [120, 220, 320].map((r) => _jsx("circle", { cx: PIVOT.x, cy: PIVOT.y, r: r, className: "sn-range" }, r)), ticks.map((d) => _jsx("line", { x1: PIVOT.x + 322 * Math.cos(rad(d)), y1: PIVOT.y - 322 * Math.sin(rad(d)), x2: PIVOT.x + (d % 10 === 0 ? 312 : 316) * Math.cos(rad(d)), y2: PIVOT.y - (d % 10 === 0 ? 312 : 316) * Math.sin(rad(d)), className: "sn-tick-ring" }, d)), _jsx("circle", { cx: "320", cy: "456", r: "250", className: "sn-orbit" }), _jsx("g", { className: "sn-orbit-swing", children: _jsxs("g", { transform: "translate(320 206)", children: [_jsx("rect", { x: "-9", y: "-6", width: "18", height: "12", className: "sn-body" }), _jsx("rect", { x: "-40", y: "-4", width: "28", height: "8", className: "sn-solar" }), _jsx("rect", { x: "12", y: "-4", width: "28", height: "8", className: "sn-solar" }), _jsx("line", { x1: "-26", y1: "-4", x2: "-26", y2: "4", className: "sn-line sn-thin" }), _jsx("line", { x1: "26", y1: "-4", x2: "26", y2: "4", className: "sn-line sn-thin" }), _jsx("path", { d: "M-5 8 Q0 15 5 8", className: "sn-line sn-thin" }), _jsx("line", { x1: "0", y1: "6", x2: "0", y2: "-12", className: "sn-line sn-thin" })] }) }), _jsx("g", { clipPath: `url(#${clipSide})`, children: _jsx(Helix, { x: 604, top: 30, bottom: 446, period: 120, amp: 24, rung: 15, className: "sn-helix" }) }), TARGETS.map((t, i) => {
                        const { x, y } = place(t);
                        const Art = ART[t.kind];
                        const delay = { animationDelay: `${delayOf(t).toFixed(2)}s` };
                        return (_jsx("g", { transform: `translate(${x.toFixed(1)} ${y.toFixed(1)})`, className: i === 0 ? 'sn-target sn-rest' : 'sn-target', children: _jsxs("g", { className: "sn-bob", style: { animationDuration: `${t.bob}s`, animationDelay: `-${i * 2.3}s` }, children: [_jsx(Art, {}), _jsxs("g", { className: "sn-flag", style: delay, children: [_jsx("circle", { r: "30", className: "sn-ping", style: delay }), _jsxs("g", { className: "sn-lock", style: delay, children: [_jsx("circle", { r: "44", className: "sn-marker sn-spin" }), [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([sx, sy]) => _jsx("path", { d: `M${sx * 38} ${sy * 22} L${sx * 38} ${sy * 38} L${sx * 22} ${sy * 38}`, className: "sn-bracket" }, `${sx}${sy}`)), _jsx("line", { x1: "-7", y1: "0", x2: "7", y2: "0", className: "sn-cross" }), _jsx("line", { x1: "0", y1: "-7", x2: "0", y2: "7", className: "sn-cross" })] })] })] }) }, t.kind));
                    }), _jsx("rect", { x: "0", y: GROUND_Y, width: "640", height: "50", className: "sn-ground" }), _jsx("line", { x1: "0", y1: GROUND_Y, x2: "640", y2: GROUND_Y, className: "sn-horizon" }), Array.from({ length: 32 }, (_, i) => _jsx("line", { x1: i * 20 + 10, y1: GROUND_Y, x2: i * 20 + 10, y2: i % 4 === 0 ? GROUND_Y + 12 : GROUND_Y + 6, className: "sn-tick" }, i)), _jsx("g", { clipPath: `url(#${clipPillar})`, children: _jsx(Helix, { x: PIVOT.x, top: PIVOT.y, bottom: GROUND_Y, period: 48, amp: 22, rung: 12, className: "sn-helix-pillar" }) }), _jsx("rect", { x: PIVOT.x - 46, y: GROUND_Y - 8, width: "92", height: "8", className: "sn-body" }), _jsx("rect", { x: PIVOT.x - 24, y: PIVOT.y + 2, width: "48", height: "8", className: "sn-body" }), _jsxs("g", { transform: `translate(${PIVOT.x} ${PIVOT.y})`, children: [_jsx("g", { className: "sn-sweep", children: _jsx(Dish, { core: `sn-core-${uid}`, soft: `sn-soft-${uid}` }) }), _jsx("circle", { r: "10", className: "sn-body" }), _jsx("circle", { r: "3", className: "sn-accent-fill" })] })] }), variant === 'panel' && (_jsxs("figcaption", { className: "sn-log", children: [_jsx("p", { className: "sn-log-title", children: a('auth.scanTitle') }), _jsx("ul", { children: TARGETS.map((t) => (_jsxs("li", { children: [_jsx("span", { className: "sn-log-dot", style: { animationDelay: `${delayOf(t).toFixed(2)}s` }, "aria-hidden": "true" }), _jsx("span", { children: a(t.label) }), _jsx("span", { className: "sn-log-hit", style: { animationDelay: `${delayOf(t).toFixed(2)}s` }, children: a('auth.scanDetected') })] }, t.kind))) })] }))] }));
}
