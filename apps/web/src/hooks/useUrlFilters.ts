import { useCallback, useEffect, useMemo, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';

/**
 * Validator for one URL filter key. Only safe values belong in the address bar: states, periods, sort keys, sub-views.
 * Free-text searches (which may hold names or other sensitive values) must never be given a URL key.
 */
export type FilterRule = { kind: 'oneOf'; values: readonly string[] } | { kind: 'date' } | { kind: 'month' } | { kind: 'code' } | { kind: 'page' };
export const oneOf = (values: readonly string[]): FilterRule => ({ kind: 'oneOf', values });
export const isoDate: FilterRule = { kind: 'date' };
export const isoMonth: FilterRule = { kind: 'month' };
/** An official register code (for example an administrative area). Never for person or free-text values. */
export const registerCode: FilterRule = { kind: 'code' };
export const pageNumber: FilterRule = { kind: 'page' };
export type FilterSpec = Readonly<Record<string, FilterRule>>;
export type FilterValues<S extends FilterSpec> = { [K in keyof S]: string };

const DATE = /^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;
const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
const REGISTER_CODE = /^[A-Za-z0-9][A-Za-z0-9_.-]{0,59}$/;
const MAX_PAGE = 10000;

/** Returns the value when the rule accepts it, otherwise '' (unset). Page numbers are clamped. */
export function validFilter(rule: FilterRule, raw: string | null): string {
  if (raw === null || raw === '') return '';
  switch (rule.kind) {
    case 'oneOf': return rule.values.includes(raw) ? raw : '';
    case 'date': return DATE.test(raw) && !Number.isNaN(Date.parse(raw)) ? raw : '';
    case 'month': return MONTH.test(raw) ? raw : '';
    case 'code': return REGISTER_CODE.test(raw) ? raw : '';
    case 'page': {
      if (!/^\d{1,6}$/.test(raw)) return '';
      const n = Math.min(Math.max(Number(raw), 1), MAX_PAGE);
      return String(n);
    }
  }
}

/** Reads only allowlisted keys; unknown keys and invalid values are ignored. */
export function parseFilters<S extends FilterSpec>(params: URLSearchParams, spec: S): FilterValues<S> {
  const out = {} as Record<string, string>;
  for (const [key, rule] of Object.entries(spec)) out[key] = validFilter(rule, params.get(key));
  return out as FilterValues<S>;
}

/** Writes the allowlisted keys back (empty and invalid values are removed); every other key in the address bar is dropped. */
export function writeFilters<S extends FilterSpec>(spec: S, values: Partial<FilterValues<S>>): URLSearchParams {
  const next = new URLSearchParams();
  for (const [key, rule] of Object.entries(spec)) {
    const v = validFilter(rule, (values as Record<string, string | undefined>)[key] ?? null);
    if (v) next.set(key, v);
  }
  return next;
}

/** List filters and sub-views kept in validated query parameters, so a filtered list survives refresh, back and sharing. */
export function useUrlFilters<S extends FilterSpec>(spec: S): [FilterValues<S>, (patch: Partial<FilterValues<S>>) => void] {
  const [params, setParams] = useSearchParams();
  const values = useMemo(() => parseFilters(params, spec), [params, spec]);
  // Two choices made before the page has redrawn must both count, so the second starts from the first and not from what is on screen.
  const latest = useRef(params);
  useEffect(() => { latest.current = params; }, [params]);
  const set = useCallback((patch: Partial<FilterValues<S>>) => {
    latest.current = new URLSearchParams(writeFilters(spec, { ...parseFilters(latest.current, spec), ...patch }));
    setParams(latest.current, { replace: true });
  }, [setParams, spec]);
  return [values, set];
}
