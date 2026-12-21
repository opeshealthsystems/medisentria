import { describe, expect, it } from 'vitest';
import { DEFAULT_CONFIG, loadRuntimeConfig, resolveConfig, getConfig } from './runtimeConfig';

describe('resolveConfig', () => {
  it('uses the defaults when there is no file and no build-time value', () => {
    expect(resolveConfig(null, {})).toEqual({ config: DEFAULT_CONFIG, problems: [] });
  });
  it('the file wins over the build-time values, which win over the defaults', () => {
    const env = { VITE_OIDC_ISSUER: 'https://env.example.test', VITE_OIDC_CLIENT_ID: 'env-client' };
    expect(resolveConfig({}, env).config).toMatchObject({ oidcIssuer: 'https://env.example.test', oidcClientId: 'env-client' });
    expect(resolveConfig({ oidcIssuer: 'https://file.example.test/realm', oidcClientId: 'file-client' }, env).config).toMatchObject({ oidcIssuer: 'https://file.example.test/realm', oidcClientId: 'file-client' });
  });
  it('an empty file value falls back to the build-time value (the shipped file is empty)', () => {
    expect(resolveConfig({ oidcIssuer: '', oidcClientId: '' }, { VITE_OIDC_ISSUER: 'https://env.example.test' }).config.oidcIssuer).toBe('https://env.example.test');
  });
  it('accepts https, and http only on this machine; strips a trailing slash', () => {
    expect(resolveConfig({ oidcIssuer: 'https://idp.example.test/' }).config.oidcIssuer).toBe('https://idp.example.test');
    expect(resolveConfig({ oidcIssuer: 'http://localhost:9000' }).config.oidcIssuer).toBe('http://localhost:9000');
    expect(resolveConfig({ apiBase: 'https://api.example.test/' }).config.apiBase).toBe('https://api.example.test');
  });
  it.each([
    ['http on a public host', { oidcIssuer: 'http://idp.example.test' }],
    ['a script address', { oidcIssuer: 'javascript:alert(1)' }],
    ['credentials in the address', { oidcIssuer: 'https://user:pw@idp.example.test' }],
    ['a query string', { oidcIssuer: 'https://idp.example.test/?x=1' }],
    ['not an address', { oidcIssuer: 'idp' }],
    ['an apiBase with a path', { apiBase: 'https://api.example.test/v1' }],
    ['an apiBase over http on a public host', { apiBase: 'http://api.example.test' }],
    ['a client id with spaces or symbols', { oidcClientId: 'a b;c' }],
  ])('rejects %s, keeps the default and reports it', (_n, file) => {
    const { config, problems } = resolveConfig(file);
    expect(config).toEqual(DEFAULT_CONFIG);
    expect(problems).toHaveLength(1);
  });
  it('ignores unknown keys, wrong types and non-objects (nothing else can be injected)', () => {
    expect(resolveConfig({ evil: 'x', oidcIssuer: 5, apiBase: ['https://a.example.test'] }).config).toEqual(DEFAULT_CONFIG);
    for (const bad of ['text', 7, [], null, undefined]) expect(resolveConfig(bad).config).toEqual(DEFAULT_CONFIG);
  });
});

describe('loadRuntimeConfig', () => {
  const resp = (body: string, type = 'application/json', ok = true) => ({ ok, headers: { get: () => type }, json: async () => JSON.parse(body) }) as unknown as Response;
  it('reads the file and exposes it through getConfig', async () => {
    await loadRuntimeConfig((async () => resp('{"apiBase":"https://api.example.test"}')) as typeof fetch, {});
    expect(getConfig().apiBase).toBe('https://api.example.test');
  });
  it('never throws: a missing file, a network error or a non-JSON page (a catch-all HTML page) leaves the defaults', async () => {
    await loadRuntimeConfig((async () => resp('', 'application/json', false)) as typeof fetch, {});
    expect(getConfig()).toEqual(DEFAULT_CONFIG);
    await loadRuntimeConfig((async () => { throw new Error('offline'); }) as typeof fetch, {});
    expect(getConfig()).toEqual(DEFAULT_CONFIG);
    await loadRuntimeConfig((async () => resp('<html>', 'text/html')) as typeof fetch, {});
    expect(getConfig()).toEqual(DEFAULT_CONFIG);
  });
  it('a request that never answers does not block start-up: it is abandoned after the timeout and the defaults apply', async () => {
    const stalled = ((_url: string, init?: RequestInit) => new Promise((_res, rej) => { init?.signal?.addEventListener('abort', () => rej(new Error('aborted'))); })) as unknown as typeof fetch;
    const started = Date.now();
    await loadRuntimeConfig(stalled, { VITE_OIDC_ISSUER: 'https://env.example.test' }, 30);
    expect(Date.now() - started).toBeLessThan(2000);
    expect(getConfig().oidcIssuer).toBe('https://env.example.test');
  });
});
