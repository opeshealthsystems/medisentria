import { useEffect, useRef } from 'react';
import { useBlocker } from 'react-router-dom';
import { useSession } from '../session';
import { anyUnsaved, clearUnsaved, justSaved, sources } from './unsavedRegistry';
/** Whether leaving should be confirmed: only with unsaved changes and a destination that is a different page or view. */
export function shouldBlock(dirty, from, to) {
    return dirty && (from.pathname !== to.pathname || from.search !== to.search);
}
/**
 * Marks the calling component as holding unsaved changes while `dirty` is true. Pass a ref when the flag must change
 * synchronously (for example cleared in a submit handler just before navigating away). The warning itself is shown by
 * UnsavedChangesGuard, mounted once in the shell.
 */
export function useUnsavedChanges(dirty) {
    const own = useRef({ current: false });
    const flag = typeof dirty === 'boolean' ? own.current : dirty;
    if (typeof dirty === 'boolean')
        own.current.current = dirty;
    useEffect(() => {
        sources.add(flag);
        return () => { sources.delete(flag); };
    }, [flag]);
}
/** In-app navigation asks a translated confirmation; closing or reloading the tab uses the browser's own prompt. */
export function UnsavedChangesGuard() {
    const { t } = useSession();
    const blocker = useBlocker(({ currentLocation, nextLocation }) => !justSaved() && shouldBlock(anyUnsaved(), currentLocation, nextLocation));
    useEffect(() => {
        if (blocker.state !== 'blocked')
            return;
        if (window.confirm(t('unsavedConfirm'))) {
            clearUnsaved();
            blocker.proceed();
        }
        else
            blocker.reset();
    }, [blocker, t]);
    useEffect(() => {
        const onUnload = (e) => { if (anyUnsaved()) {
            e.preventDefault();
            e.returnValue = '';
        } };
        window.addEventListener('beforeunload', onUnload);
        return () => window.removeEventListener('beforeunload', onUnload);
    }, []);
    return null;
}
