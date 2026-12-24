import * as Crypto from 'expo-crypto';
import * as SecureStore from 'expo-secure-store';
import * as SQLite from 'expo-sqlite';
import { hex, readTrouble, type CaseFields, type Trouble } from './logic';

/**
 * What the phone keeps. The database is encrypted (SQLCipher) with a random key that only the phone's own key store holds
 * (Android Keystore, iOS Keychain); the session is in that key store too. Nothing is ever written in the clear.
 */
export interface Draft { signalId: string; fields: CaseFields; savedAt: number; problem: Trouble | null }
export interface Session { token: string; expiresAt: number; person: string }

const KEY = 'medisentria.db', SESSION = 'medisentria.session', LANG = 'medisentria.lang', FILE = 'medisentria.file', LOST = 'medisentria.lost';
const HERE = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };
let opening: Promise<SQLite.SQLiteDatabase> | null = null;
/** Whose server data may be written now. Cleared first at sign-out, so an answer that arrives late is not written back. */
let active: string | null = null;
let line: Promise<unknown> = Promise.resolve();
/** Writes and removals of server data happen one after another. */
const inTurn = <T>(f: () => Promise<T>): Promise<T> => { const mine = line.then(f, f); line = mine.catch(() => undefined); return mine; };
/** Server data older than this is removed at the next start, even if the person never comes back. */
const KEEP_FOR = 7 * 86400000;

/** Whether this file is empty or new. An encrypted file whose key is gone answers "not a database"; any other fault is not proof of that. */
async function unused(file: string): Promise<boolean> {
  const probe = await SQLite.openDatabaseAsync(file);
  try { await probe.getFirstAsync('SELECT count(*) AS n FROM sqlite_master'); return true; } catch (e) { if (/not a database/i.test(String(e))) return false; throw e; } finally { await probe.closeAsync().catch(() => undefined); }
}

async function openDb(): Promise<SQLite.SQLiteDatabase> {
  let key = await SecureStore.getItemAsync(KEY, HERE);
  if (!key) {
    // Without its key an older file cannot be read (for example after the phone's lock was reset). It is left aside, never deleted
    // silently: a new file is started beside it and the person is told that unsent reports could not be recovered.
    let file = 'medisentria.db';
    for (let i = 2; !(await unused(file)); i += 1) { file = `medisentria-${i}.db`; await SecureStore.setItemAsync(LOST, 'yes'); }
    await SecureStore.setItemAsync(FILE, file);
    key = hex(await Crypto.getRandomBytesAsync(32));
    await SecureStore.setItemAsync(KEY, key, HERE);
  }
  const db = await SQLite.openDatabaseAsync(await SecureStore.getItemAsync(FILE) ?? 'medisentria.db');
  await db.execAsync(`PRAGMA key = "x'${key}'"`);
  // Refuse to store anything if this build lacks encryption, rather than silently keeping health data readable.
  const cipher = await db.getFirstAsync<{ cipher_version: string }>('PRAGMA cipher_version');
  if (!cipher?.cipher_version) { await db.closeAsync(); throw new Error('ENCRYPTION_MISSING'); }
  await db.execAsync(`PRAGMA journal_mode = WAL;
    CREATE TABLE IF NOT EXISTS draft (signal_id TEXT PRIMARY KEY, person TEXT NOT NULL, fields TEXT NOT NULL, saved_at INTEGER NOT NULL, problem TEXT);
    CREATE TABLE IF NOT EXISTS kept (person TEXT NOT NULL, name TEXT NOT NULL, body TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (person, name));`);
  await db.runAsync('DELETE FROM kept WHERE at < ?', Date.now() - KEEP_FOR);
  return db;
}
const db = () => (opening ??= openDb().catch((e) => { opening = null; throw e; }));

export const store = {
  async session(): Promise<Session | null> { const raw = await SecureStore.getItemAsync(SESSION, HERE), s = raw ? JSON.parse(raw) as Session : null; active = s?.person ?? null; return s; },
  async setSession(s: Session | null): Promise<void> { active = s?.person ?? null; if (s) await SecureStore.setItemAsync(SESSION, JSON.stringify(s), HERE); else await SecureStore.deleteItemAsync(SESSION, HERE); },
  async lang(): Promise<string | null> { return SecureStore.getItemAsync(LANG); },
  async setLang(l: string): Promise<void> { await SecureStore.setItemAsync(LANG, l); },

  /** True until the person has read that earlier unsent reports could not be recovered. */
  async lost(): Promise<boolean> { await db(); return (await SecureStore.getItemAsync(LOST)) !== null; },
  async lostRead(): Promise<void> { await SecureStore.deleteItemAsync(LOST); },

  async drafts(person: string): Promise<Draft[]> {
    const rows = await (await db()).getAllAsync<{ signal_id: string; fields: string; saved_at: number; problem: string | null }>('SELECT * FROM draft WHERE person = ? ORDER BY saved_at DESC', person);
    return rows.map((r) => ({ signalId: r.signal_id, fields: JSON.parse(r.fields) as CaseFields, savedAt: r.saved_at, problem: readTrouble(r.problem) }));
  },
  async saveDraft(person: string, d: Draft): Promise<void> { await (await db()).runAsync('INSERT OR REPLACE INTO draft (signal_id, person, fields, saved_at, problem) VALUES (?, ?, ?, ?, ?)', d.signalId, person, JSON.stringify(d.fields), d.savedAt, d.problem && JSON.stringify(d.problem)); },
  async dropDraft(signalId: string): Promise<void> { await (await db()).runAsync('DELETE FROM draft WHERE signal_id = ?', signalId); },

  /** The last answer from the server, so a list can still be read without a connection. */
  async keep(person: string, name: string, body: unknown): Promise<void> { await inTurn(async () => { if (active !== person) return; await (await db()).runAsync('INSERT OR REPLACE INTO kept (person, name, body, at) VALUES (?, ?, ?, ?)', person, name, JSON.stringify(body), Date.now()); }); },
  async kept<T>(person: string, name: string): Promise<{ body: T; at: number } | null> { const r = await (await db()).getFirstAsync<{ body: string; at: number }>('SELECT body, at FROM kept WHERE person = ? AND name = ?', person, name); return r ? { body: JSON.parse(r.body) as T, at: r.at } : null; },
  /** Signing out removes everything read from the server. Reports not yet sent stay, encrypted, for the same person. */
  async forget(person: string): Promise<void> { active = null; await inTurn(async () => { await (await db()).runAsync('DELETE FROM kept WHERE person = ?', person); }); },
};
