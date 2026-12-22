export const DEFAULT_CONFIG = { oidcIssuer: '', oidcClientId: 'medisentria-web', apiBase: '' };
const LOCAL = new Set(['localhost', '127.0.0.1', '[::1]']);
/** An https address, or http only on this machine; no query, fragment or credentials; no trailing slash. */
function cleanOrigin(value, allowPath) {
    let u;
    try {
        u = new URL(value);
    }
    catch {
        return null;
    }
    if (u.protocol !== 'https:' && !(u.protocol === 'http:' && LOCAL.has(u.hostname)))
        return null;
    if (u.username || u.password || u.search || u.hash)
        return null;
    if (!allowPath && u.pathname !== '/')
        return null;
    return (allowPath ? u.origin + u.pathname : u.origin).replace(/\/+$/, '');
}
const CLIENT_ID = /^[A-Za-z0-9._~:-]{1,128}$/;
/** Pure: merges the file and the build-time values over the defaults and checks every value. */
export function resolveConfig(file, env = {}) {
    const problems = [];
    const f = file && typeof file === 'object' && !Array.isArray(file) ? file : {};
    const pick = (fileKey, envKey) => (typeof f[fileKey] === 'string' && f[fileKey].trim() !== '' ? f[fileKey] : env[envKey]);
    const config = { ...DEFAULT_CONFIG };
    const issuer = pick('oidcIssuer', 'VITE_OIDC_ISSUER');
    if (typeof issuer === 'string' && issuer.trim() !== '') {
        const ok = cleanOrigin(issuer.trim(), true);
        if (ok)
            config.oidcIssuer = ok;
        else
            problems.push('oidcIssuer must be an https address (http only on this machine) with no query or credentials');
    }
    const client = pick('oidcClientId', 'VITE_OIDC_CLIENT_ID');
    if (typeof client === 'string' && client.trim() !== '') {
        if (CLIENT_ID.test(client.trim()))
            config.oidcClientId = client.trim();
        else
            problems.push('oidcClientId has characters that are not allowed');
    }
    const base = f.apiBase;
    if (typeof base === 'string' && base.trim() !== '') {
        const ok = cleanOrigin(base.trim(), false);
        if (ok)
            config.apiBase = ok;
        else
            problems.push('apiBase must be an https origin (http only on this machine) with no path, query or credentials');
    }
    return { config, problems };
}
let current = DEFAULT_CONFIG;
let currentProblems = [];
/** The settings in force. Safe to call at any time; before start-up has loaded the file it returns the build-time values and defaults. */
export const getConfig = () => current;
export const configProblems = () => currentProblems;
/** The name config.js sets on the window. */
export const CONFIG_GLOBAL = '__MEDISENTRIA_CONFIG__';
/** Reads what config.js put on the window, once, at start-up. Never throws: a missing, broken or hostile file leaves the build-time values and defaults in force. */
export function initRuntimeConfig(scope = globalThis, env = import.meta.env) {
    let file = null;
    try {
        file = scope[CONFIG_GLOBAL];
    }
    catch { /* no file */ }
    const { config, problems } = resolveConfig(file, env);
    current = config;
    currentProblems = problems;
    for (const p of problems)
        console.warn(`config.js: ${p}`);
    return config;
}
/** Test seam. */
export function setConfigForTests(c) { current = { ...DEFAULT_CONFIG, ...c }; currentProblems = []; }
