import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import './seal.css';
import { MARK_HEX, SEAL_BOTTOM, SEAL_CENTREHEX, SEAL_DIAMONDS, SEAL_DNAA, SEAL_DNAB, SEAL_PEAK, SEAL_PULSE, SEAL_R, SEAL_RINGHEX, SEAL_RUNGS, SEAL_TICKMAJOR, SEAL_TICKMINOR, SEAL_TOP, } from './sealGeometry';
/** Full seal for 96px and up (the ring lettering is only readable from about 240px). All lettering is outlined: no font is needed. */
export function Seal({ size = 160, tone = 'ink', label = 'MEDISENTRIA', decorative = false, className }) {
    const r = SEAL_R;
    return (_jsxs("svg", { className: `seal seal--${tone}${className ? ` ${className}` : ''}`, viewBox: "0 0 600 600", width: size, height: size, focusable: "false", ...(decorative ? { 'aria-hidden': true } : { role: 'img', 'aria-label': label }), children: [_jsx("circle", { className: "f-bg", cx: "300", cy: "300", r: r.disc }), _jsx("circle", { className: "s-fg", cx: "300", cy: "300", r: r.rim1, strokeWidth: "3" }), _jsx("circle", { className: "s-fg", cx: "300", cy: "300", r: r.rim2, strokeWidth: "1" }), _jsx("path", { className: "s-fg", d: SEAL_TICKMINOR, strokeWidth: "1.2" }), _jsx("path", { className: "s-fg", d: SEAL_TICKMAJOR, strokeWidth: "2.4" }), _jsx("path", { className: "f-fg", d: SEAL_TOP }), _jsx("path", { className: "f-fg", d: SEAL_BOTTOM }), _jsx("path", { className: "hex-acc", d: SEAL_DIAMONDS, strokeWidth: "1" }), _jsx("circle", { className: "s-fg", cx: "300", cy: "300", r: r.ringA, strokeWidth: "1.5" }), _jsx("path", { className: "s-dim", d: SEAL_RUNGS, strokeWidth: "0.9" }), _jsx("path", { className: "s-dim", d: SEAL_DNAB, strokeWidth: "1.6", strokeLinejoin: "round" }), _jsx("path", { className: "s-fg", d: SEAL_DNAA, strokeWidth: "1.6", strokeLinejoin: "round" }), _jsx("circle", { className: "s-fg", cx: "300", cy: "300", r: r.ringB, strokeWidth: "1.2" }), _jsx("circle", { className: "s-dim", cx: "300", cy: "300", r: r.field1, strokeWidth: "0.8" }), _jsx("circle", { className: "s-dim", cx: "300", cy: "300", r: r.field2, strokeWidth: "0.8", strokeDasharray: "1 5", strokeLinecap: "round" }), _jsx("path", { className: "s-fg", d: SEAL_RINGHEX, strokeWidth: "1.6", strokeLinejoin: "round" }), _jsx("path", { className: "hex-acc", d: SEAL_CENTREHEX, strokeWidth: "1.6", strokeLinejoin: "round" }), _jsx("path", { className: "s-bg", d: SEAL_PULSE, strokeWidth: "11", strokeLinecap: "round", strokeLinejoin: "round" }), _jsx("path", { className: "s-fg", d: SEAL_PULSE, strokeWidth: "5", strokeLinecap: "round", strokeLinejoin: "round" }), _jsx("circle", { className: "hex-acc", cx: SEAL_PEAK[0], cy: SEAL_PEAK[1], r: "6", strokeWidth: "2.5", style: { stroke: 'var(--seal-bg)' } })] }));
}
/**
 * Simplified mark for 16 to 64px: no ring lettering or fine rings, heavier strokes.
 * Below 24px (or with minimal) it drops the inner ring and thickens the pulse so it stays crisp in a browser tab.
 */
export function SealMark({ size = 40, tone = 'ink', minimal, label = 'MEDISENTRIA', decorative = false, className }) {
    const min = minimal ?? size < 24;
    const pts = min ? 'M12 32H24L29 14L36 46L40 32H52' : 'M10 32H23L28 15L35 45L39 32H54';
    const pw = min ? 5.2 : 3.2;
    return (_jsxs("svg", { className: `seal seal--${tone}${className ? ` ${className}` : ''}`, viewBox: "0 0 64 64", width: size, height: size, focusable: "false", ...(decorative ? { 'aria-hidden': true } : { role: 'img', 'aria-label': label }), children: [_jsx("circle", { className: "f-bg", cx: "32", cy: "32", r: "32" }), !min && _jsx("circle", { className: "s-fg", cx: "32", cy: "32", r: "28", strokeWidth: "1.6" }), !min && _jsx("path", { className: "s-acc", d: MARK_HEX, strokeWidth: "2.2", strokeLinejoin: "round" }), _jsx("path", { className: min ? 's-acc' : 's-fg', d: pts, strokeWidth: pw, strokeLinecap: "round", strokeLinejoin: "round" })] }));
}
/**
 * Header lockup: mark, MEDISENTRIA in Newsreader, and an optional strapline that hides below 480px.
 * variant "light" is for paper backgrounds (ink lettering); "dark" is for ink backgrounds (bone lettering, inverted mark).
 * Pass the translated strapline in `tagline`, or false for the name only. The mark is decorative: the visible name is the accessible text.
 */
export function Logo({ variant = 'light', markSize = 40, tagline = 'Health intelligence & surveillance', className }) {
    return (_jsxs("span", { className: `logo logo--${variant}${className ? ` ${className}` : ''}`, children: [_jsx(SealMark, { size: markSize, tone: variant === 'dark' ? 'paper' : 'ink', decorative: true }), _jsxs("span", { className: "logo-text", children: [_jsx("span", { className: "logo-word", children: "MEDISENTRIA" }), tagline !== false && _jsx("span", { className: "logo-tag", children: tagline })] })] }));
}
