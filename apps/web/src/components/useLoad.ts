import { useCallback, useEffect, useState } from 'react';
import { explain } from '../api';
import { useSession } from '../session';

/** undefined, null and {} carry no data. An empty array is a real (empty) list and is kept. */
export function isEmpty(d: unknown): boolean {
  return d === undefined || d === null || (typeof d === 'object' && !Array.isArray(d) && Object.getPrototypeOf(d) === Object.prototype && Object.keys(d as object).length === 0);
}

export function useLoad<T>(fn: () => Promise<T>, deps: unknown[] = []) {
  const { lang } = useSession();
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [tick, setTick] = useState(0);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const load = useCallback(fn, deps);
  useEffect(() => {
    let live = true;
    setError(null);
    // A 204 / empty body (undefined) or an empty object carries no data: treat it exactly like null, never as a value to render.
    load().then((d) => { if (live) { setData(isEmpty(d) ? null : d); setDone(true); setError(null); } }).catch((e) => { if (live) setError(explain(e, lang)); });
    return () => { live = false; };
  }, [load, tick, lang]);
  return { data, error, loading: !done && data === null && error === null, reload: () => setTick((n) => n + 1) };
}
