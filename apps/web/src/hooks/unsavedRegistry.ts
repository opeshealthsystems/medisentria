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
export function settleSubmit(ok: boolean): void {
  if (ok) for (const f of submitting) f.current = false;
  submitting.clear();
}
