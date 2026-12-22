import { useCallback, useEffect, useRef, useState } from 'react';
import { api, apiPage, apiPageBody, ApiError, explain, pagedPath } from '../api';
import { useSession } from '../session';
async function fetchPage(path, cursor, limit, offsetPage, unwrap) {
    if (unwrap) {
        const r = await apiPageBody(pagedPath(path, cursor, limit));
        const u = unwrap(r.body);
        return { items: u.items, next: r.next, head: u.head };
    }
    if (offsetPage === undefined)
        return apiPage(pagedPath(path, cursor, limit));
    const n = cursor === null ? 0 : Number(cursor);
    const items = await api('GET', `${path}${path.includes('?') ? '&' : '?'}page=${n}`);
    const list = Array.isArray(items) ? items : [];
    return { items: list, next: list.length >= offsetPage ? String(n + 1) : null };
}
/** path null means the caller may not read this list: nothing is requested and the list is empty. */
export function usePagedList(path, limit, offsetPage, unwrap) {
    const { lang } = useSession();
    const [items, setItems] = useState(null);
    const [head, setHead] = useState(null);
    const [next, setNext] = useState(null);
    const [error, setError] = useState(null);
    const [moreError, setMoreError] = useState(null);
    const [busy, setBusy] = useState(false);
    const [done, setDone] = useState(false);
    const [denied, setDenied] = useState(false);
    const [refreshing, setRefreshing] = useState(false);
    const refreshingRef = useRef(false);
    const setRefresh = (v) => { refreshingRef.current = v; setRefreshing(v); };
    const [tick, setTick] = useState(0);
    const generation = useRef(0);
    const shown = useRef(path);
    useEffect(() => {
        const mine = ++generation.current;
        // A different list (a new filter) starts clean; a plain reload keeps what is shown until the fresh first page arrives.
        if (shown.current !== path) {
            shown.current = path;
            setItems(null);
            setNext(null);
            setDone(false);
        }
        setError(null);
        setMoreError(null);
        setBusy(false);
        setDenied(false);
        if (path === null) {
            setItems([]);
            setNext(null);
            setDone(true);
            setRefresh(false);
            return;
        }
        // While the first page is being fetched again (reload or a new filter) Show more is off: a page-three answer must never land on a refreshed page one.
        setRefresh(true);
        fetchPage(path, null, limit, offsetPage, unwrap).then((r) => {
            if (generation.current !== mine)
                return;
            setItems(r.items);
            if (r.head !== undefined)
                setHead(r.head);
            setNext(r.next);
            setDone(true);
            setRefresh(false);
        }).catch((e) => { if (generation.current === mine) {
            setError(explain(e, lang));
            setDenied(e instanceof ApiError && e.status === 403);
            setRefresh(false);
        } });
        return () => { generation.current++; };
    }, [path, limit, offsetPage, tick, lang]); // unwrap is a fixed function of the page, never a dependency
    const loadMore = useCallback(() => {
        if (!next || busy || refreshingRef.current || path === null)
            return;
        const mine = generation.current;
        setBusy(true);
        setMoreError(null);
        fetchPage(path, next, limit, offsetPage, unwrap).then((r) => {
            if (generation.current !== mine)
                return;
            setItems((cur) => [...(cur ?? []), ...r.items]);
            setNext(r.next);
            setBusy(false);
        }).catch((e) => { if (generation.current === mine) {
            setMoreError(explain(e, lang));
            setBusy(false);
        } });
    }, [next, busy, path, limit, offsetPage, lang]);
    return { data: items, head, error, loading: !done && items === null && error === null, reload: () => { refreshingRef.current = true; setTick((n) => n + 1); }, denied, hasMore: next !== null, loadMore, loadingMore: busy, refreshing, moreError };
}
