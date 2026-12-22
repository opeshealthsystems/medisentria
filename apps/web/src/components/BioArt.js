import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import '../bioart.css';
const base = (cls, a) => ({ className: `bio ${cls}${a.className ? ` ${a.className}` : ''}`, style: a.style, x: a.x, y: a.y, 'aria-hidden': true, focusable: false });
const PERIOD = 96; // one full turn of the helix, in drawing units
/** Double helix. orientation: the direction it runs. periods: visible turns. One extra turn is drawn so the loop is seamless. */
export function DnaHelix({ orientation = 'vertical', periods = 3, size = '100%', animated = true, className, style }) {
    const A = 22, W = 60, n = periods + 1, len = n * PERIOD;
    const pt = (t, s) => ({ u: W / 2 + s * A * Math.sin((t / PERIOD) * 2 * Math.PI), v: t });
    const strand = (s) => {
        const pts = [];
        for (let t = 0; t <= len; t += 4) {
            const { u, v } = pt(t, s);
            pts.push(`${orientation === 'vertical' ? u : v},${orientation === 'vertical' ? v : u}`);
        }
        return `M${pts.join(' L')}`;
    };
    const rungs = [];
    for (let t = 6; t < len; t += 12) {
        const a = pt(t, 1), b = pt(t, -1);
        if (Math.abs(a.u - b.u) < 6)
            continue;
        const x1 = orientation === 'vertical' ? a.u : a.v, y1 = orientation === 'vertical' ? a.v : a.u, x2 = orientation === 'vertical' ? b.u : b.v, y2 = orientation === 'vertical' ? b.v : b.u;
        rungs.push(_jsxs("g", { children: [_jsx("line", { className: "dna-rung", x1: x1, y1: y1, x2: x2, y2: y2 }), _jsx("circle", { className: "dna-node-a", cx: x1, cy: y1, r: 3.2 }), _jsx("circle", { className: "dna-node-b", cx: x2, cy: y2, r: 3.2 })] }, t));
    }
    const vb = orientation === 'vertical' ? `0 0 ${W} ${periods * PERIOD}` : `0 0 ${periods * PERIOD} ${W}`;
    // Vertical: fixed width, height follows the drawing. Horizontal: fixed height, fills the width and clips at the container's edge.
    const dim = orientation === 'vertical' ? { width: size, height: 'auto' } : { width: '100%', height: size };
    return (_jsx("svg", { ...base(`dna dna-${orientation}`, { className, style }), viewBox: vb, preserveAspectRatio: orientation === 'vertical' ? 'xMidYMin slice' : 'xMinYMid slice', ...dim, children: _jsxs("g", { className: animated ? 'dna-flow' : undefined, children: [_jsx("path", { className: "dna-strand-b", d: strand(-1) }), rungs, _jsx("path", { className: "dna-strand-a", d: strand(1) })] }) }));
}
/** Enveloped virus: round body, evenly spaced spike stalks with heads, surface proteins and an inner core. flagged marks it as the detected signal. */
export function VirusParticle({ size = 120, flagged = false, className, style, x, y }) {
    const spikes = Array.from({ length: 18 }, (_, i) => (i * 360) / 18);
    return (_jsxs("svg", { ...base('virus', { className, style, x, y }), viewBox: "0 0 120 120", width: size, height: size, children: [spikes.map((deg) => (_jsxs("g", { transform: `rotate(${deg} 60 60)`, children: [_jsx("line", { className: "v-stalk", x1: "60", y1: "27", x2: "60", y2: "14" }), _jsx("circle", { className: flagged && deg % 90 === 0 ? 'v-head flagged' : 'v-head', cx: "60", cy: "11", r: "4.2" })] }, deg))), _jsx("circle", { className: "v-body", cx: "60", cy: "60", r: "33" }), _jsx("circle", { className: "v-core", cx: "60", cy: "60", r: "15" }), [0, 72, 144, 216, 288].map((deg) => _jsx("circle", { className: "v-protein", cx: "60", cy: "38", r: "3.4", transform: `rotate(${deg + 20} 60 60)` }, deg)), [36, 108, 180, 252, 324].map((deg) => _jsx("circle", { className: "v-protein small", cx: "60", cy: "45", r: "2.2", transform: `rotate(${deg + 20} 60 60)` }, deg))] }));
}
/** Rod-shaped bacterium with a capsule outline, internal granules and flagella. */
export function Bacterium({ size = 140, className, style, x, y }) {
    return (_jsxs("svg", { ...base('bacterium', { className, style, x, y }), viewBox: "0 0 160 70", width: size, height: Number.isFinite(Number(size)) ? Number(size) * 0.4375 : undefined, children: [_jsx("path", { className: "b-flagellum", d: "M30 35 C18 24 12 46 2 35" }), _jsx("path", { className: "b-flagellum", d: "M30 28 C20 14 10 30 4 20" }), _jsx("path", { className: "b-flagellum", d: "M30 42 C20 56 10 40 4 52" }), _jsx("rect", { className: "b-capsule", x: "28", y: "12", width: "124", height: "46", rx: "23" }), _jsx("rect", { className: "b-body", x: "34", y: "18", width: "112", height: "34", rx: "17" }), [62, 88, 114, 134].map((x, i) => _jsx("circle", { className: "b-granule", cx: x, cy: i % 2 ? 40 : 30, r: "3.4" }, x)), _jsx("path", { className: "b-nucleoid", d: "M52 35 C62 24 72 46 82 35 S102 24 112 35" })] }));
}
/** A cell: membrane, nucleus and two organelles. */
export function Cell({ size = 110, className, style, x, y }) {
    return (_jsxs("svg", { ...base('cell', { className, style, x, y }), viewBox: "0 0 120 120", width: size, height: size, children: [_jsx("circle", { className: "c-membrane", cx: "60", cy: "60", r: "46" }), _jsx("circle", { className: "c-nucleus", cx: "52", cy: "56", r: "18" }), _jsx("circle", { className: "c-nucleolus", cx: "52", cy: "56", r: "6" }), _jsx("ellipse", { className: "c-organelle", cx: "86", cy: "80", rx: "9", ry: "5", transform: "rotate(-30 86 80)" }), _jsx("ellipse", { className: "c-organelle", cx: "80", cy: "36", rx: "7", ry: "4", transform: "rotate(20 80 36)" }), _jsx("circle", { className: "c-organelle", cx: "42", cy: "88", r: "4.5" })] }));
}
/** Monitoring display: concentric range rings, a rotating sweep and a few detected signals (one flagged). */
export function MonitorRings({ size = 220, sweep = true, className, style, x, y }) {
    return (_jsxs("svg", { ...base('rings', { className, style, x, y }), viewBox: "0 0 200 200", width: size, height: size, children: [_jsx("circle", { className: "r-disc", cx: "100", cy: "100", r: "86" }), [28, 57, 86].map((r) => _jsx("circle", { className: "r-ring", cx: "100", cy: "100", r: r }, r)), _jsx("line", { className: "r-axis", x1: "14", y1: "100", x2: "186", y2: "100" }), _jsx("line", { className: "r-axis", x1: "100", y1: "14", x2: "100", y2: "186" }), _jsxs("g", { className: sweep ? 'r-sweep' : undefined, children: [_jsx("path", { className: "r-wedge", d: "M100 100 L186 100 A86 86 0 0 0 161 39 Z" }), _jsx("line", { className: "r-arm", x1: "100", y1: "100", x2: "186", y2: "100" })] }), _jsx("circle", { className: "r-dot", cx: "66", cy: "62", r: "4.5" }), _jsx("circle", { className: "r-dot", cx: "138", cy: "130", r: "4.5" }), _jsx("circle", { className: "r-dot", cx: "72", cy: "140", r: "3.5" }), _jsx("circle", { className: "r-flag-ring", cx: "142", cy: "58", r: "11" }), _jsx("circle", { className: "r-flag", cx: "142", cy: "58", r: "5.5" }), _jsx("circle", { className: "r-center", cx: "100", cy: "100", r: "4" })] }));
}
/** Calm composed art for hero and section backgrounds. 'cluster' is square, 'band' is a wide strip. Fills its container and clips inside it. */
export function PathogenField({ layout = 'cluster', className, style, animated = true }) {
    const d = (n) => (animated ? ` drift ${n}` : '');
    if (layout === 'band') {
        return (_jsxs("svg", { ...base('field field-band', { className, style }), viewBox: "0 0 640 200", width: "100%", height: "100%", preserveAspectRatio: "xMidYMid slice", children: [_jsx("g", { className: `f-item${d('d1')}`, children: _jsx(Cell, { size: 104, x: 18, y: 50 }) }), _jsx("g", { className: `f-item${d('d2')}`, children: _jsx(VirusParticle, { size: 150, flagged: true, x: 150, y: 22 }) }), _jsx("g", { className: `f-item${d('d3')}`, children: _jsx("g", { transform: "rotate(-12 400 100)", children: _jsx(Bacterium, { size: 190, x: 305, y: 70 }) }) }), _jsx("g", { className: `f-item${d('d2')}`, children: _jsx(VirusParticle, { size: 96, x: 500, y: 14 }) }), _jsx("g", { className: `f-item${d('d1')}`, children: _jsx(Cell, { size: 64, x: 566, y: 118 }) }), _jsx("g", { className: `f-item${d('d3')}`, children: _jsx(VirusParticle, { size: 52, x: 118, y: 136 }) }), [[300, 36, 4], [470, 164, 5], [620, 60, 4], [250, 176, 3.5], [140, 12, 3]].map(([cx, cy, r]) => _jsx("circle", { className: "f-dot", cx: cx, cy: cy, r: r }, `${cx}-${cy}`))] }));
    }
    return (_jsxs("svg", { ...base('field', { className, style }), viewBox: "0 0 420 420", width: "100%", height: "100%", preserveAspectRatio: "xMidYMid slice", children: [_jsx("g", { className: `f-item${d('d1')}`, children: _jsx(Cell, { size: 150, x: 16, y: 34 }) }), _jsx("g", { className: `f-item${d('d2')}`, children: _jsx(VirusParticle, { size: 210, flagged: true, x: 190, y: 20 }) }), _jsx("g", { className: `f-item${d('d3')}`, children: _jsx("g", { transform: "rotate(-18 130 335)", children: _jsx(Bacterium, { size: 190, x: 40, y: 300 }) }) }), _jsx("g", { className: `f-item${d('d2')}`, children: _jsx(VirusParticle, { size: 84, x: 300, y: 250 }) }), _jsx("g", { className: `f-item${d('d1')}`, children: _jsx(Cell, { size: 78, x: 246, y: 340 }) }), _jsx("g", { className: `f-item${d('d3')}`, children: _jsx(VirusParticle, { size: 56, x: 150, y: 196 }) }), [[28, 214, 5], [370, 190, 4], [120, 392, 4], [388, 120, 5], [214, 304, 3.5]].map(([cx, cy, r]) => _jsx("circle", { className: "f-dot", cx: cx, cy: cy, r: r }, `${cx}-${cy}`))] }));
}
