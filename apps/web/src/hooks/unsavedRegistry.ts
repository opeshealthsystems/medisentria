/** Every mounted source of unsaved changes. A router supports only one blocker, so forms register here and one guard decides. */
export type Flag = { current: boolean };
export const sources = new Set<Flag>();
export const anyUnsaved = (): boolean => [...sources].some((s) => s.current);
/** Drops every pending change mark: used after a confirmed leave and when the session ends (nothing may block that redirect). */
export const clearUnsaved = (): void => { for (const s of sources) s.current = false; };
/** Forms whose submission is in flight. They stay dirty until the save succeeds; a failed save keeps the warning. */
export const submitting = new Set<Flag>();
export const markSubmitting = (f: Flag): void => { submitting.add(f); };
/** Called when an action settles: success clears the submitted forms, failure leaves them dirty. */
export function settleSubmit(ok: boolean, now: number = Date.now()): void {
  if (ok) { for (const f of submitting) f.current = false; successAt = now; }
  submitting.clear();
}
/**
 * A page may navigate on its own right after a successful save (for example to the new record). That navigation is the
 * result of the person's action, so it is not interrupted even if another form on the page still holds unsaved edits.
 */
let successAt = -Infinity;
const AFTER_SUCCESS_MS = 1500;
export const justSaved = (now: number = Date.now()): boolean => now - successAt < AFTER_SUCCESS_MS;
