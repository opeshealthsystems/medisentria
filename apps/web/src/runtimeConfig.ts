/**
 * Settings that change between environments (test, staging, live) without rebuilding the app.
 * They are read once at start-up from /config.json, which sits next to the app files and can be edited by whoever deploys it.
 * Precedence: config.json, then the build-time VITE_* values (used in development), then the defaults below.
 * The file is public to every visitor: it must never hold a secret. Only the keys below are read; anything else is ignored.
 * A value that fails its check is ignored and reported, never used; the app still starts.
 */
export interface RuntimeConfig {
  /** The organisation's OpenID Connect issuer. Empty means no organisation sign-in is configured. */
  oidcIssuer: string;
  /** The public client id registered with that issuer (no secret: sign-in uses PKCE). */
  oidcClientId: string;
  /** Where the server API lives. Empty means the same address as the app (the usual case, behind one reverse proxy). Otherwise an https address with no trailing slash. */
  apiBase: string;
  /** Set only on a website that presents the platform: where "Try the demo" leads. Empty means the normal sign-in. */
  demoUrl: string;
}

export const DEFAULT_CONFIG: RuntimeConfig = { oidcIssuer: '', oidcClientId: 'medisentria-web', apiBase: '', demoUrl: '' };

const LOCAL = new Set(['localhost', '127.0.0.1', '[::1]']);
/** An https address, or http only on this machine; no query, fragment or credentials; no trailing slash. */
function cleanOrigin(value: string, allowPath: boolean): string | null {
  let u: URL;
  try { u = new URL(value); } catch { return null; }
  if (u.protocol !== 'https:' && !(u.protocol === 'http:' && LOCAL.has(u.hostname))) return null;
  if (u.username || u.password || u.search || u.hash) return null;
  if (!allowPath && u.pathname !== '/') return null;
  return (allowPath ? u.origin + u.pathname : u.origin).replace(/\/+$/, '');
}

const CLIENT_ID = /^[A-Za-z0-9._~:-]{1,128}$/;

export interface Resolved { config: RuntimeConfig; problems: string[] }

/** Pure: merges the file and the build-time values over the defaults and checks every value. */
export function resolveConfig(file: unknown, env: Record<string, unknown> = {}): Resolved {
  const problems: string[] = [];
  const f = file && typeof file === 'object' && !Array.isArray(file) ? (file as Record<string, unknown>) : {};
  const pick = (fileKey: string, envKey: string): unknown => (typeof f[fileKey] === 'string' && (f[fileKey] as string).trim() !== '' ? f[fileKey] : env[envKey]);
  const config: RuntimeConfig = { ...DEFAULT_CONFIG };

  const issuer = pick('oidcIssuer', 'VITE_OIDC_ISSUER');
  if (typeof issuer === 'string' && issuer.trim() !== '') {
    const ok = cleanOrigin(issuer.trim(), true);
    if (ok) config.oidcIssuer = ok; else problems.push('oidcIssuer must be an https address (http only on this machine) with no query or credentials');
  }
  const client = pick('oidcClientId', 'VITE_OIDC_CLIENT_ID');
  if (typeof client === 'string' && client.trim() !== '') {
    if (CLIENT_ID.test(client.trim())) config.oidcClientId = client.trim(); else problems.push('oidcClientId has characters that are not allowed');
  }
  const base = f.apiBase;
  if (typeof base === 'string' && base.trim() !== '') {
    const ok = cleanOrigin(base.trim(), false);
    if (ok) config.apiBase = ok; else problems.push('apiBase must be an https origin (http only on this machine) with no path, query or credentials');
  }
  const demo = f.demoUrl;
  if (typeof demo === 'string' && demo.trim() !== '') {
    const ok = cleanOrigin(demo.trim(), true);
    if (ok) config.demoUrl = ok; else problems.push('demoUrl must be an https address (http only on this machine) with no query or credentials');
  }
  return { config, problems };
}

let current: RuntimeConfig = DEFAULT_CONFIG;
let currentProblems: string[] = [];

/** The settings in force. Safe to call at any time; before start-up has loaded the file it returns the build-time values and defaults. */
export const getConfig = (): RuntimeConfig => current;
export const configProblems = (): readonly string[] => currentProblems;

/** The name config.js sets on the window. */
export const CONFIG_GLOBAL = '__MEDISENTRIA_CONFIG__';

/** Reads what config.js put on the window, once, at start-up. Never throws: a missing, broken or hostile file leaves the build-time values and defaults in force. */
export function initRuntimeConfig(scope: object = globalThis, env: Record<string, unknown> = import.meta.env as Record<string, unknown>): RuntimeConfig {
  let file: unknown = null;
  try { file = (scope as Record<string, unknown>)[CONFIG_GLOBAL]; } catch { /* no file */ }
  const { config, problems } = resolveConfig(file, env);
  current = config; currentProblems = problems;
  for (const p of problems) console.warn(`config.js: ${p}`);
  return config;
}

/** Test seam. */
export function setConfigForTests(c: Partial<RuntimeConfig>): void { current = { ...DEFAULT_CONFIG, ...c }; currentProblems = []; }
