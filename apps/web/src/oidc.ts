// Authorization-code sign-in with PKCE against the organisation's OpenID Connect provider (no client secret, nothing stored beyond this tab).
import { getConfig } from './runtimeConfig';
// Issuer and client id come from runtimeConfig (/config.js, then the build-time VITE_* values), so one build serves every environment. Citizens may have their own issuer and client.
const issuerOf = (citizen = false): string | undefined => (citizen && getConfig().citizenOidcIssuer) || getConfig().oidcIssuer || undefined;
const clientOf = (citizen = false): string => { const c = getConfig(); return citizen ? c.citizenOidcClientId || (c.citizenOidcIssuer ? 'medisentria-citizen' : c.oidcClientId) : c.oidcClientId; };
const KEY = 'medisentria.oidc';
/** The page the person was trying to reach; kept across the round trip to the identity provider and re-validated by safeReturnTo. */
export const RETURN_KEY = 'medisentria.returnTo';

export const oidcIssuer = issuerOf;
export const oidcConfigured = (citizen = false): boolean => Boolean(issuerOf(citizen));

const DOOR = 'medisentria.door';
/** Which door this session came through. Only a hint for the pages: the server decides from the token itself. */
export const isCitizenSession = (): boolean => sessionStorage.getItem(DOOR) === 'citizen';
export const setCitizenSession = (citizen: boolean): void => { if (citizen) sessionStorage.setItem(DOOR, 'citizen'); else sessionStorage.removeItem(DOOR); };
/** True when the identity provider is on this machine (the labelled synthetic test provider): the sign-in page then says it is a test environment. */
export const isLocalTestIssuer = (issuer: string | undefined = issuerOf()): boolean => {
  if (!issuer) return false;
  try { const h = new URL(issuer).hostname; return h === 'localhost' || h === '127.0.0.1' || h === '[::1]'; } catch { return false; }
};
/**
 * Pasting a raw access token is a developer and automated-test convenience only: allowed in development builds, or in a
 * build made with VITE_ALLOW_TOKEN_SIGNIN=true (the browser test suites set it). Production builds without an identity provider show no sign-in form.
 */
export const tokenPasteAllowed = (env: { DEV?: boolean; VITE_ALLOW_TOKEN_SIGNIN?: string } = import.meta.env): boolean =>
  Boolean(env.DEV) || env.VITE_ALLOW_TOKEN_SIGNIN === 'true';
const b64url = (bytes: ArrayBuffer | Uint8Array) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
const random = () => b64url(crypto.getRandomValues(new Uint8Array(32)));
const redirectUri = () => `${window.location.origin}/sign-in`;

async function discover(citizen: boolean): Promise<{ authorization_endpoint: string; token_endpoint: string; end_session_endpoint?: string }> {
  const response = await fetch(`${issuerOf(citizen)}/.well-known/openid-configuration`);
  if (!response.ok) throw new Error('discovery');
  return response.json();
}

/**
 * Starts the redirect to the identity provider. With reauth, the provider is asked to verify the person again now
 * (standard max_age=0 and prompt=login), which is how a recent two-step sign-in is obtained for a sensitive action.
 */
export async function beginSignIn(opts: { reauth?: boolean; citizen?: boolean } = {}): Promise<void> {
  const citizen = opts.citizen ?? false, config = await discover(citizen);
  const verifier = random(); const state = random();
  sessionStorage.setItem(KEY, JSON.stringify({ verifier, state, citizen }));
  const challenge = b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  const q = new URLSearchParams({ response_type: 'code', client_id: clientOf(citizen), redirect_uri: redirectUri(), scope: citizen ? getConfig().citizenOidcScope : 'openid foundation:read foundation:write surveillance:read surveillance:write', state, code_challenge: challenge, code_challenge_method: 'S256' });
  if (opts.reauth) { q.set('max_age', '0'); q.set('prompt', 'login'); }
  window.location.assign(`${config.authorization_endpoint}?${q}`);
}

/** Completes the redirect: checks state, exchanges the one-time code and returns the access token. Throws on any mismatch. */
export async function completeSignIn(params: URLSearchParams): Promise<string> {
  const saved = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as { verifier: string; state: string; citizen?: boolean } | null;
  sessionStorage.removeItem(KEY);
  const code = params.get('code');
  if (!saved || !code || params.get('state') !== saved.state) throw new Error('state');
  const citizen = saved.citizen === true, config = await discover(citizen);
  const response = await fetch(config.token_endpoint, {
    method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'authorization_code', code, client_id: clientOf(citizen), redirect_uri: redirectUri(), code_verifier: saved.verifier }),
  });
  if (!response.ok) throw new Error('token');
  const body = await response.json();
  if (typeof body.access_token !== 'string') throw new Error('token');
  setCitizenSession(citizen);
  return body.access_token;
}

/** Builds the identity provider's sign-out URL, or null when the provider publishes no end_session_endpoint. */
export function endSessionUrl(endpoint: string | undefined, origin: string, client: string = clientOf()): string | null {
  if (!endpoint) return null;
  let url: URL;
  try { url = new URL(endpoint); } catch { return null; }
  if (url.protocol !== 'https:' && url.hostname !== 'localhost' && url.hostname !== '127.0.0.1') return null;
  url.searchParams.set('client_id', client);
  url.searchParams.set('post_logout_redirect_uri', `${origin}/sign-in`);
  return url.toString();
}

/** Ends the session at the organisation's identity provider when it supports RP-initiated logout; otherwise does nothing. */
export async function endProviderSession(citizen = false): Promise<void> {
  const config = await discover(citizen);
  const target = endSessionUrl(config.end_session_endpoint, window.location.origin, clientOf(citizen));
  if (target) window.location.assign(target);
}
