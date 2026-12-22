import { useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';
export const oneOf = (values) => ({ kind: 'oneOf', values });
export const isoDate = { kind: 'date' };
export const pageNumber = { kind: 'page' };
const DATE = /^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;
const MAX_PAGE = 10000;
/** Returns the value when the rule accepts it, otherwise '' (unset). Page numbers are clamped. */
export function validFilter(rule, raw) {
    if (raw === null || raw === '')
        return '';
    switch (rule.kind) {
        case 'oneOf': return rule.values.includes(raw) ? raw : '';
        case 'date': return DATE.test(raw) && !Number.isNaN(Date.parse(raw)) ? raw : '';
        case 'page': {
            if (!/^\d{1,6}$/.test(raw))
                return '';
            const n = Math.min(Math.max(Number(raw), 1), MAX_PAGE);
            return String(n);
        }
    }
}
/** Reads only allowlisted keys; unknown keys and invalid values are ignored. */
export function parseFilters(params, spec) {
    const out = {};
    for (const [key, rule] of Object.entries(spec))
        out[key] = validFilter(rule, params.get(key));
    return out;
}
/** Writes the allowlisted keys back (empty and invalid values are removed); every other key in the address bar is dropped. */
export function writeFilters(spec, values) {
    const next = new URLSearchParams();
    for (const [key, rule] of Object.entries(spec)) {
        const v = validFilter(rule, values[key] ?? null);
        if (v)
            next.set(key, v);
    }
    return next;
}
/** List filters and sub-views kept in validated query parameters, so a filtered list survives refresh, back and sharing. */
export function useUrlFilters(spec) {
    const [params, setParams] = useSearchParams();
    const values = useMemo(() => parseFilters(params, spec), [params, spec]);
    const set = useCallback((patch) => {
        setParams((prev) => writeFilters(spec, { ...parseFilters(prev, spec), ...patch }), { replace: true });
    }, [setParams, spec]);
    return [values, set];
}
