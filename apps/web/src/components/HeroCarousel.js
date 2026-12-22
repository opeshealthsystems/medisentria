import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Pause, Play } from 'lucide-react';
import { useLanding } from '../landingText';
import { ChainPlate, CurvePlate, HelixPlate, MapPlate } from './HeroPlates';
const COUNT = 4;
const INTERVAL_MS = 8000;
const PLATES = [MapPlate, CurvePlate, HelixPlate, ChainPlate];
const prefersReducedMotion = () => typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
/**
 * Four plates in a calm carousel. Accessibility: a labelled region, each slide a group "n of 4", dots as tabs with arrow keys,
 * a visible Pause/Play control, and no autoplay at all when the visitor prefers reduced motion. Auto-advance also holds while
 * the pointer is over it, while focus is inside it and while the browser tab is hidden. Only the active slide is reachable.
 */
export function HeroCarousel() {
    const l = useLanding();
    const uid = useId().replace(/[^a-zA-Z0-9]/g, '');
    const [index, setIndex] = useState(0);
    const [userPaused, setUserPaused] = useState(prefersReducedMotion);
    const [hover, setHover] = useState(false);
    const [focusIn, setFocusIn] = useState(false);
    const [tabHidden, setTabHidden] = useState(() => typeof document !== 'undefined' && document.hidden);
    const tabs = useRef([]);
    const playing = !userPaused && !hover && !focusIn && !tabHidden;
    useEffect(() => {
        const onVisibility = () => setTabHidden(document.hidden);
        document.addEventListener('visibilitychange', onVisibility);
        return () => document.removeEventListener('visibilitychange', onVisibility);
    }, []);
    useEffect(() => {
        if (!playing)
            return undefined;
        const id = window.setTimeout(() => setIndex((i) => (i + 1) % COUNT), INTERVAL_MS);
        return () => window.clearTimeout(id);
    }, [playing, index]);
    const go = useCallback((next, focus = false) => {
        const i = (next + COUNT) % COUNT;
        setIndex(i);
        if (focus)
            tabs.current[i]?.focus();
    }, []);
    const onTabKey = (e) => {
        const map = { ArrowRight: index + 1, ArrowLeft: index - 1, Home: 0, End: COUNT - 1 };
        if (!(e.key in map))
            return;
        e.preventDefault();
        go(map[e.key], true);
    };
    return (_jsxs("section", { className: "hm-plates", "aria-roledescription": "carousel", "aria-label": l('car.label'), onMouseEnter: () => setHover(true), onMouseLeave: () => setHover(false), onFocus: () => setFocusIn(true), onBlur: (e) => { if (!e.currentTarget.contains(e.relatedTarget))
            setFocusIn(false); }, children: [_jsx("div", { className: "hm-slides", "aria-live": userPaused ? 'polite' : 'off', "aria-atomic": "false", children: PLATES.map((Plate, i) => {
                    const n = i + 1;
                    const active = i === index;
                    return (_jsxs("div", { id: `${uid}-slide-${n}`, className: "hm-slide", role: "group", "aria-roledescription": "slide", "aria-label": l('car.slide', { n, total: COUNT }), "data-active": active, "aria-hidden": !active, inert: !active, children: [_jsxs("div", { className: "hm-plate-head", children: [_jsx("b", { children: l(`car.plate${n}`) }), _jsx("span", { children: l('car.synthetic') })] }), _jsx(Plate, {}), _jsxs("div", { className: "hm-plate-text", children: [_jsx("p", { className: "hm-plate-title", children: l(`car.t${n}`) }), _jsx("p", { children: l(`car.d${n}`) })] })] }, n));
                }) }), _jsxs("div", { className: "hm-controls", children: [_jsx("button", { type: "button", className: "hm-ctl", onClick: () => go(index - 1), "aria-label": l('car.prev'), children: _jsx(ChevronLeft, { size: 20, "aria-hidden": "true", focusable: "false" }) }), _jsx("div", { className: "hm-tabs", role: "tablist", "aria-label": l('car.tabs'), children: Array.from({ length: COUNT }, (_, i) => (_jsx("button", { ref: (el) => { tabs.current[i] = el; }, type: "button", role: "tab", id: `${uid}-tab-${i + 1}`, "aria-selected": i === index, "aria-controls": `${uid}-slide-${i + 1}`, "aria-label": l('car.slide', { n: i + 1, total: COUNT }), tabIndex: i === index ? 0 : -1, className: "hm-tab", onClick: () => go(i), onKeyDown: onTabKey, children: _jsx("span", { "aria-hidden": "true" }) }, i))) }), _jsx("button", { type: "button", className: "hm-ctl", onClick: () => go(index + 1), "aria-label": l('car.next'), children: _jsx(ChevronRight, { size: 20, "aria-hidden": "true", focusable: "false" }) }), _jsxs("button", { type: "button", className: "hm-ctl hm-pp", onClick: () => setUserPaused((v) => !v), "aria-pressed": userPaused, children: [userPaused ? _jsx(Play, { size: 18, "aria-hidden": "true", focusable: "false" }) : _jsx(Pause, { size: 18, "aria-hidden": "true", focusable: "false" }), _jsx("span", { children: userPaused ? l('car.play') : l('car.pause') })] })] })] }));
}
