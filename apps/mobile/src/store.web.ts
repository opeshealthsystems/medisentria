import type { CaseFields, Trouble } from './logic';

/** Browser preview for development only: everything lives in memory and is gone on reload. Phones use store.ts (encrypted). */
export interface Draft { signalId: string; fields: CaseFields; savedAt: number; problem: Trouble | null }
export interface Session { token: string; expiresAt: number; person: string }

let session: Session | null = null, lang: string | null = null;
const drafts = new Map<string, Draft & { person: string }>();
const kept = new Map<string, { body: unknown; at: number }>();

export const store = {
  async session(): Promise<Session | null> { return session; },
  async setSession(s: Session | null): Promise<void> { session = s; },
  async lang(): Promise<string | null> { return lang; },
  async setLang(l: string): Promise<void> { lang = l; },
  async lost(): Promise<boolean> { return false; },
  async lostRead(): Promise<void> { /* nothing is kept in the preview */ },
  async drafts(person: string): Promise<Draft[]> { return [...drafts.values()].filter((d) => d.person === person).sort((a, b) => b.savedAt - a.savedAt); },
  async saveDraft(person: string, d: Draft): Promise<void> { drafts.set(d.signalId, { ...d, person }); },
  async dropDraft(signalId: string): Promise<void> { drafts.delete(signalId); },
  async keep(person: string, name: string, body: unknown): Promise<void> { kept.set(`${person} ${name}`, { body, at: Date.now() }); },
  async kept<T>(person: string, name: string): Promise<{ body: T; at: number } | null> { return (kept.get(`${person} ${name}`) as { body: T; at: number } | undefined) ?? null; },
  async forget(person: string): Promise<void> { for (const k of kept.keys()) if (k.startsWith(`${person} `)) kept.delete(k); },
};
