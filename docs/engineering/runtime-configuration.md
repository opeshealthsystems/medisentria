# Runtime configuration (one build, every environment)

The web app reads `/config.json` once at start-up. It sits next to the built app files (the `public/config.json` in the source is the shipped default). Edit that one file on the web server to point the same build at test, staging or live. No rebuild.

| Key | Meaning | Allowed values | If missing or empty |
|---|---|---|---|
| `oidcIssuer` | The organisation's sign-in (OpenID Connect) address | `https://...`; `http://` only on this machine; no query, no credentials | The build-time `VITE_OIDC_ISSUER`, else no organisation sign-in is shown |
| `oidcClientId` | The public client id registered with that provider (no secret: sign-in uses PKCE). Leave empty to use the default `medisentria-web` (or `VITE_OIDC_CLIENT_ID` in development) | letters, digits and `. _ ~ : -`, up to 128 | `VITE_OIDC_CLIENT_ID`, else `medisentria-web` |
| `apiBase` | Where the server API lives | empty (same address as the app, behind one reverse proxy; the usual case) or an `https://` origin with no path | Same address as the app |

Rules the app enforces
- The file is public to every visitor. Never put a secret in it. Only the three keys above are read; anything else is ignored.
- The request for the file is abandoned after 4 seconds; the app then starts with the build-time values and defaults. A value that fails its check is ignored, reported in the browser console as `config.json: ...`, and the default is used. The app always starts.
- Precedence: `config.json`, then build-time `VITE_*` values (development), then the defaults.
- Serve `config.json` with `Content-Type: application/json` and `Cache-Control: no-store` so a change takes effect on the next page load. A catch-all page that returns HTML for unknown files is treated as "no file".
- If `apiBase` is a different origin from the app, the API server must allow that origin (CORS) and the sign-in redirect addresses registered with the provider must include `<app origin>/sign-in`. Most deployments avoid this by serving the API on the same address through a reverse proxy (leave `apiBase` empty).

Not configurable here (deliberately)
- The demo-data switch is a build-time flag and is absent from production builds.
- Anything secret (database, signing keys, provider secrets) belongs to the server and the platform's secret store, never to this file.

Tests: `src/runtimeConfig.test.ts` (rules, precedence, hostile values) and `e2e/runtime-config.spec.ts` (API redirected, provider switched, hostile or missing file harmless).
