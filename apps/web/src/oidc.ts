// Authorization-code sign-in with PKCE against the organisation's OpenID Connect provider (no client secret, nothing stored beyond this tab).
const ISSUER = import.meta.env.VITE_OIDC_ISSUER as string | undefined;
const CLIENT = (import.meta.env.VITE_OIDC_CLIENT_ID as string | undefined) ?? 'medisentria-web';
const KEY = 'medisentria.oidc';
/** The page the person was trying to reach; kept across the round trip to the identity provider and re-validated by safeReturnTo. */
export const RETURN_KEY = 'medisentria.returnTo';

export const oidcConfigured = (): boolean => Boolean(ISSUER);
const b64url = (bytes: ArrayBuffer | Uint8Array) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
const random = () => b64url(crypto.getRandomValues(new Uint8Array(32)));
const redirectUri = () => `${window.location.origin}/sign-in`;

async function discover(): Promise<{ authorization_endpoint: string; token_endpoint: string }> {
  const response = await fetch(`${ISSUER}/.well-known/openid-configuration`);
  if (!response.ok) throw new Error('discovery');
  return response.json();
}

export async function beginSignIn(): Promise<void> {
  const config = await discover();
  const verifier = random(); const state = random();
  sessionStorage.setItem(KEY, JSON.stringify({ verifier, state }));
  const challenge = b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  const q = new URLSearchParams({ response_type: 'code', client_id: CLIENT, redirect_uri: redirectUri(), scope: 'openid foundation:read foundation:write surveillance:read surveillance:write', state, code_challenge: challenge, code_challenge_method: 'S256' });
  window.location.assign(`${config.authorization_endpoint}?${q}`);
}

/** Completes the redirect: checks state, exchanges the one-time code and returns the access token. Throws on any mismatch. */
export async function completeSignIn(params: URLSearchParams): Promise<string> {
  const saved = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as { verifier: string; state: string } | null;
  sessionStorage.removeItem(KEY);
  const code = params.get('code');
  if (!saved || !code || params.get('state') !== saved.state) throw new Error('state');
  const config = await discover();
  const response = await fetch(config.token_endpoint, {
    method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'authorization_code', code, client_id: CLIENT, redirect_uri: redirectUri(), code_verifier: saved.verifier }),
  });
  if (!response.ok) throw new Error('token');
  const body = await response.json();
  if (typeof body.access_token !== 'string') throw new Error('token');
  return body.access_token;
}
