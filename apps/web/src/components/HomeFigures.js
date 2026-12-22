import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
// Small line figures for the "What the platform does" section (Fig. 01 to 04). Decorative, no words inside, flat linework.
const hex = (cx, cy, r) => Array.from({ length: 6 }, (_, i) => {
    const a = (Math.PI / 180) * (60 * i - 30);
    return `${(cx + r * Math.cos(a)).toFixed(1)},${(cy + r * Math.sin(a)).toFixed(1)}`;
}).join(' ');
const Frame = ({ children }) => (_jsx("svg", { viewBox: "0 0 320 150", role: "presentation", "aria-hidden": "true", focusable: "false", children: children }));
export function FigEarly() {
    const pts = [[20, 108], [60, 100], [100, 106], [140, 92], [180, 96], [220, 80], [250, 64], [288, 26]];
    return (_jsxs(Frame, { children: [_jsx("line", { x1: "20", x2: "300", y1: "130", y2: "130", className: "f-stroke" }), _jsx("line", { x1: "20", x2: "300", y1: "56", y2: "56", className: "f-dash" }), _jsx("polyline", { points: pts.map((p) => p.join(',')).join(' '), className: "f-stroke f-bold" }), _jsx("circle", { cx: "288", cy: "26", r: "6", className: "f-amber" })] }));
}
export function FigPicture() {
    const w = Math.sqrt(3) * 24;
    const cells = [[0, 0], [w, 0], [-w, 0], [w / 2, 36], [-w / 2, 36], [w / 2, -36], [-w / 2, -36]];
    return (_jsxs(Frame, { children: [cells.map(([dx, dy], i) => _jsx("polygon", { points: hex(160 + dx, 75 + dy, 24), className: i === 0 ? 'f-amber' : 'f-stroke' }, i)), _jsx("circle", { cx: 160, cy: 75, r: "4", className: "f-solid" }), _jsx("circle", { cx: 160 + w, cy: 75, r: "3", className: "f-solid" }), _jsx("circle", { cx: 160 - w / 2, cy: 111, r: "3", className: "f-solid" })] }));
}
export function FigProgrammes() {
    const rows = [[26, 230], [58, 170], [90, 110], [122, 54]];
    return (_jsx(Frame, { children: rows.map(([y, fill]) => (_jsxs("g", { children: [_jsx("rect", { x: "30", y: y - 8, width: "260", height: "16", className: "f-stroke" }), _jsx("rect", { x: "30", y: y - 8, width: fill, height: "16", className: "f-solid" })] }, y))) }));
}
export function FigRecords() {
    const xs = [40, 120, 200, 280];
    return (_jsxs(Frame, { children: [_jsx("line", { x1: "40", x2: "280", y1: "75", y2: "75", className: "f-stroke f-bold" }), xs.map((x, i) => _jsx("circle", { cx: x, cy: "75", r: i === 2 ? 16 : 12, className: i === 2 ? 'f-amber' : 'f-paper' }, x)), xs.map((x) => _jsx("line", { x1: x, x2: x, y1: "108", y2: "122", className: "f-stroke" }, `t${x}`))] }));
}
