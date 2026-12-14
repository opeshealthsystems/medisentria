import { useCallback, useEffect, useRef, useState } from 'react';
import { apiPage, explain, pagedPath } from '../api';
import { useSession } from '../session';

/**
 * Loads a keyset-paged list (see server Keyset): the first page now, further pages on loadMore(). The result also fits
 * Async (data, error, loading, reload) so a page keeps one rendering path. Changing the path (a filter) starts again from the
 * first page; reload() re-reads the first page. A failed "load more" keeps the rows already shown and reports separately.
 */
/** path null means the caller may not read this list: nothing is requested and the list is empty. */
export function usePagedList<T>(path: string | null, limit?: number) {
  const { lang } = useSession();
  const [items, setItems] = useState<T[] | null>(null);
  const [next, setNext] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [tick, setTick] = useState(0);
  const generation = useRef(0);
  const shown = useRef<string | null>(path);
  useEffect(() => {
    const mine = ++generation.current;
    // A different list (a new filter) starts clean; a plain reload keeps what is shown until the fresh first page arrives.
    if (shown.current !== path) { shown.current = path; setItems(null); setNext(null); setDone(false); }
    setError(null); setMoreError(null); setBusy(false);
    if (path === null) { setItems([]); setNext(null); setDone(true); return; }
    apiPage<T>(pagedPath(path, null, limit)).then((r) => {
      if (generation.current !== mine) return;
      setItems(r.items); setNext(r.next); setDone(true);
    }).catch((e) => { if (generation.current === mine) setError(explain(e, lang)); });
    return () => { generation.current++; };
  }, [path, limit, tick, lang]);
  const loadMore = useCallback(() => {
    if (!next || busy || path === null) return;
    const mine = generation.current;
    setBusy(true); setMoreError(null);
    apiPage<T>(pagedPath(path, next, limit)).then((r) => {
      if (generation.current !== mine) return;
      setItems((cur) => [...(cur ?? []), ...r.items]); setNext(r.next); setBusy(false);
    }).catch((e) => { if (generation.current === mine) { setMoreError(explain(e, lang)); setBusy(false); } });
  }, [next, busy, path, limit, lang]);
  return { data: items, error, loading: !done && items === null && error === null, reload: () => setTick((n) => n + 1), hasMore: next !== null, loadMore, loadingMore: busy, moreError };
}
export type PagedList<T> = ReturnType<typeof usePagedList<T>>;
