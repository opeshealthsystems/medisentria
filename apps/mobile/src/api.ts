import * as Crypto from 'expo-crypto';
import { CLIENT, REACH, RETURN_TO } from './config';
import { base64url, codeFrom, formEncode } from './logic';

export interface Me { subject: string; roles: string[]; capabilities: string[] }
export interface Signal { signalId: string; evidenceRef: string; patientLink: string; codeSystem: string; codeVersion: string; conditionCode: string; eventTime: string; state: string; classification: string | null; ingestedBy: string; ingestedAt: string; notificationState: string | null; onsetDate: string | null }
export interface Notification { notificationId: string; signalId: string; recipientRef: string; deadline: string; state: string; overdue: boolean; receiptRef: string | null }
export interface Policy { policyId: string; codeSystem: string; codeVersion: string; diseaseCode: string; notifyWithinHours: number; effective: boolean }
export interface Report { signalsPendingClassification: number; quarantined: number; classified: number; notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }

/** status 0: the server could not be reached, so nothing is known to be wrong with what was sent. */
export class ApiError extends Error { status: number; reason: string; constructor(status: number, reason: string) { super(`${status} ${reason}`); this.status = status; this.reason = reason; } }

const WAIT = 20000;
const WEB = REACH === '';
interface Reply { ok: boolean; status: number; url: string; text: string; header: (name: string) => string | null }
/** The whole answer is read inside the time limit: a connection lost half-way is "not reached", never a fault of the phone. */
async function ask(url: string, init: RequestInit = {}): Promise<Reply> {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), WAIT);
  try { const r = await fetch(url, { ...init, signal: stop.signal }); return { ok: r.ok, status: r.status, url: r.url, text: await r.text(), header: (n) => r.headers.get(n) }; } catch { throw new ApiError(0, 'NETWORK'); } finally { clearTimeout(timer); }
}

/** An answer that is not JSON did not come from the platform (a hotel or airport sign-in page, for example). */
const parse = <T,>(text: string): T => { try { return JSON.parse(text) as T; } catch { throw new ApiError(0, 'NOT_JSON'); } };

const FORM = { 'Content-Type': 'application/x-www-form-urlencoded' };
/**
 * Signs in as one of the demonstration's invented people: authorization code with PKCE, exactly as the website does.
 * A national installation must open its identity provider in the phone's own browser instead; this app never asks for a password.
 */
export async function signIn(person: string): Promise<{ token: string; expiresAt: number }> {
  const random = async () => base64url(btoa(String.fromCharCode(...(await Crypto.getRandomBytesAsync(32)))));
  const verifier = await random(), state = await random();
  const challenge = base64url(await Crypto.digestStringAsync(Crypto.CryptoDigestAlgorithm.SHA256, verifier, { encoding: Crypto.CryptoEncoding.BASE64 }));
  const reply = await ask(`${REACH}/synthetic/authorize`, { method: 'POST', redirect: WEB ? 'follow' : 'manual', headers: FORM, body: formEncode({ user: person, redirect_uri: RETURN_TO, code_challenge: challenge, state }) });
  // The relay of the browser preview returns to its own address; on a phone this is the demonstration's address.
  // There the redirect is read, not followed, so the one-time code never reaches a page address or a cache.
  const landed = WEB ? reply.url.replace(/^https?:\/\/[^/]+/, RETURN_TO.replace(/\/sign-in$/, '')) : reply.header('location') ?? reply.url;
  const code = codeFrom(landed, RETURN_TO, state);
  if (!code) throw new ApiError(reply.status < 400 ? 400 : reply.status, 'SIGN_IN');
  const got = await ask(`${REACH}/synthetic/token`, { method: 'POST', headers: FORM, body: formEncode({ grant_type: 'authorization_code', code, client_id: CLIENT, redirect_uri: RETURN_TO, code_verifier: verifier }) });
  if (!got.ok) throw new ApiError(got.status, 'SIGN_IN');
  const body = parse<{ access_token?: unknown; expires_in?: unknown }>(got.text);
  if (typeof body.access_token !== 'string') throw new ApiError(400, 'SIGN_IN');
  return { token: body.access_token, expiresAt: Date.now() + (Number(body.expires_in) || 0) * 1000 };
}

export async function api<T>(token: string, method: 'GET' | 'POST', path: string, body?: unknown): Promise<{ data: T; next: string | null }> {
  const r = await ask(`${REACH}/api/v1${path}`, { method, headers: { Authorization: `Bearer ${token}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) }, body: body === undefined ? undefined : JSON.stringify(body) });
  if (!r.ok) {
    let reason = '';
    try { reason = String((JSON.parse(r.text) as { reason?: unknown }).reason ?? ''); } catch { /* the reply had no reason in it */ }
    throw new ApiError(r.status, reason);
  }
  return { data: parse<T>(r.text), next: r.header('X-Next-Cursor') };
}
