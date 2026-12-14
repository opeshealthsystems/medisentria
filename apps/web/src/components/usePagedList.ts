import { useCallback, useEffect, useRef, useState } from 'react';
import { api, apiPage, explain, pagedPath, type PageResult } from '../api';
import { useSession } from '../session';

/**
 * Loads a keyset-paged list (see server Keyset): the first page now, further pages on loadMore(). The result also fits
 * Async (data, error, loading, reload) so a page keeps one rendering path. Changing the path (a filter) starts again from the
 * first page; reload() re-reads the first page. A failed "load more" keeps the rows already shown and reports separately.
 */
/**
 * Lists that the server pages by number (?page=0,1,...) rather than by cursor, for example the programme registers: pass the server's page size
 * as offsetPage. Another page is offered while the last one came back full; an exactly full last page costs one extra, empty request.
 */
async function fetchPage<T>(path: string, cursor: string | null, limit: number | undefined, offsetPage: number | undefined): Promise<PageResult<T>> {
  if (offsetPage === undefined) return apiPage<T>(pagedPath(path, cursor, limit));
  const n = cursor === null ? 0 : Number(cursor);
  const items = await api<T[] | undefined>('GET', `${path}${path.includes('?') ? '&' : '?'}page=${n}`);
  const list = Array.isArray(items) ? items : [];
  return { items: list, next: list.length >= offsetPage ? String(n + 1) : null };
}

/** path null means the caller may not read this list: nothing is requested and the list is empty. */
export function usePagedList<T>(path: string | null, limit?: number, offsetPage?: number) {
  const { lang } = useSession();
  const [items, setItems] = useState<T[] | null>(null);
  const [next, setNext] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const refreshingRef = useRef(false);
  const setRefresh = (v: boolean) => { refreshingRef.current = v; setRefreshing(v); };
  const [tick, setTick] = useState(0);
  const generation = useRef(0);
  const shown = useRef<string | null>(path);
  useEffect(() => {
    const mine = ++generation.current;
    // A different list (a new filter) starts clean; a plain reload keeps what is shown until the fresh first page arrives.
    if (shown.current !== path) { shown.current = path; setItems(null); setNext(null); setDone(false); }
    setError(null); setMoreError(null); setBusy(false);
    if (path === null) { setItems([]); setNext(null); setDone(true); setRefresh(false); return; }
    // While the first page is being fetched again (reload or a new filter) Show more is off: a page-three answer must never land on a refreshed page one.
    setRefresh(true);
    fetchPage<T>(path, null, limit, offsetPage).then((r) => {
      if (generation.current !== mine) return;
      setItems(r.items); setNext(r.next); setDone(true); setRefresh(false);
    }).catch((e) => { if (generation.current === mine) { setError(explain(e, lang)); setRefresh(false); } });
    return () => { generation.current++; };
  }, [path, limit, offsetPage, tick, lang]);
  const loadMore = useCallback(() => {
    if (!next || busy || refreshingRef.current || path === null) return;
    const mine = generation.current;
    setBusy(true); setMoreError(null);
    fetchPage<T>(path, next, limit, offsetPage).then((r) => {
      if (generation.current !== mine) return;
      setItems((cur) => [...(cur ?? []), ...r.items]); setNext(r.next); setBusy(false);
    }).catch((e) => { if (generation.current === mine) { setMoreError(explain(e, lang)); setBusy(false); } });
  }, [next, busy, path, limit, offsetPage, lang]);
  return { data: items, error, loading: !done && items === null && error === null, reload: () => { refreshingRef.current = true; setTick((n) => n + 1); }, hasMore: next !== null, loadMore, loadingMore: busy, refreshing, moreError };
}
export type PagedList<T> = ReturnType<typeof usePagedList<T>>;
