import { describe, expect, it } from 'vitest';
import { CONFIG_GLOBAL, DEFAULT_CONFIG, getConfig, initRuntimeConfig, resolveConfig } from './runtimeConfig';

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
  it('accepts a demonstration address with a path', () => {
    expect(resolveConfig({ demoUrl: 'https://www.example.test/demo' }).config.demoUrl).toBe('https://www.example.test/demo');
  });
  it.each([
    ['http on a public host', { oidcIssuer: 'http://idp.example.test' }],
    ['a script address', { oidcIssuer: 'javascript:alert(1)' }],
    ['credentials in the address', { oidcIssuer: 'https://user:pw@idp.example.test' }],
    ['a query string', { oidcIssuer: 'https://idp.example.test/?x=1' }],
    ['not an address', { oidcIssuer: 'idp' }],
    ['an apiBase with a path', { apiBase: 'https://api.example.test/v1' }],
    ['an apiBase over http on a public host', { apiBase: 'http://api.example.test' }],
    ['a demoUrl that is a script', { demoUrl: 'javascript:alert(1)' }],
    ['a demoUrl over http on a public host', { demoUrl: 'http://demo.example.test' }],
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

describe('initRuntimeConfig (reads what /config.js put on the window)', () => {
  it('reads the settings object and exposes it through getConfig', () => {
    initRuntimeConfig({ [CONFIG_GLOBAL]: { apiBase: 'https://api.example.test' } }, {});
    expect(getConfig().apiBase).toBe('https://api.example.test');
  });
  it('never throws: no file, a non-object or a hostile value leaves the build-time values and defaults', () => {
    initRuntimeConfig({}, { VITE_OIDC_ISSUER: 'https://env.example.test' });
    expect(getConfig().oidcIssuer).toBe('https://env.example.test');
    for (const bad of ['text', 7, null, [], () => 1]) { initRuntimeConfig({ [CONFIG_GLOBAL]: bad }, {}); expect(getConfig()).toEqual(DEFAULT_CONFIG); }
    initRuntimeConfig({ get [CONFIG_GLOBAL](): unknown { throw new Error('boom'); } }, {});
    expect(getConfig()).toEqual(DEFAULT_CONFIG);
    initRuntimeConfig({ [CONFIG_GLOBAL]: { oidcIssuer: 'javascript:alert(1)', apiBase: 'http://evil.example.test' } }, {});
    expect(getConfig()).toEqual(DEFAULT_CONFIG);
  });
});
