/** Every mounted source of unsaved changes. A router supports only one blocker, so forms register here and one guard decides. */
export type Flag = { current: boolean };
export const sources = new Set<Flag>();
export const anyUnsaved = (): boolean => [...sources].some((s) => s.current);
/** Drops every pending change mark: used after a confirmed leave and when the session ends (nothing may block that redirect). */
export const clearUnsaved = (): void => { for (const s of sources) s.current = false; };
