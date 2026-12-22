import { useCallback, useEffect, useState } from 'react';
import { explain } from '../api';
import { useSession } from '../session';

/** undefined, null and {} carry no data. An empty array is a real (empty) list and is kept. */
export function isEmpty(d: unknown): boolean {
  return d === undefined || d === null || (typeof d === 'object' && !Array.isArray(d) && Object.getPrototypeOf(d) === Object.prototype && Object.keys(d as object).length === 0);
}

/**
 * Loads one thing and keeps it on screen across reload(). When the deps change (another filter, area or record) the old answer
 * belongs to the previous choice, so it is not returned: data is null and loading is true until the new answer arrives.
 * keepPrevious is for a page that tags each answer with what was asked and hides stale figures itself (to keep a picker on screen).
 */
export function useLoad<T>(fn: () => Promise<T>, deps: unknown[] = [], { keepPrevious = false }: { keepPrevious?: boolean } = {}) {
  const { lang } = useSession();
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const load = useCallback(fn, deps);
  type Load = typeof load;
  const [answer, setAnswer] = useState<{ of: Load; data: T | null } | null>(null);
  const [failure, setFailure] = useState<{ of: Load; message: string } | null>(null);
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let live = true;
    setFailure(null);
    // A 204 / empty body (undefined) or an empty object carries no data: treat it exactly like null, never as a value to render.
    load().then((d) => { if (live) { setAnswer({ of: load, data: isEmpty(d) ? null : d }); setFailure(null); } }).catch((e) => { if (live) setFailure({ of: load, message: explain(e, lang) }); });
    return () => { live = false; };
  }, [load, tick, lang]);
  // Decided while rendering, not in the effect, so not even one frame shows the old answer under the new choice.
  const current = answer !== null && (keepPrevious || answer.of === load) ? answer : null;
  const data = current ? current.data : null;
  const error = failure !== null && failure.of === load ? failure.message : null;
  return { data, error, loading: current === null && error === null, reload: () => setTick((n) => n + 1) };
}
