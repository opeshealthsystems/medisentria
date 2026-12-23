# Runtime configuration (one build, every environment)

The web app reads `/config.js` at start-up. It is a small script that sits next to the built app files (the `public/config.js` in the source is the shipped default) and sets one value on the page. `index.html` loads it before the app, so the settings are in place the instant the app starts: no extra request to wait for. Edit that one file on the web server to point the same build at test, staging or live. No rebuild.

| Key | Meaning | Allowed values | If missing or empty |
|---|---|---|---|
| `oidcIssuer` | The organisation's sign-in (OpenID Connect) address | `https://...`; `http://` only on this machine; no query, no credentials | The build-time `VITE_OIDC_ISSUER`, else no organisation sign-in is shown |
| `oidcClientId` | The public client id registered with that provider (no secret: sign-in uses PKCE). Leave empty to use the default `medisentria-web` (or `VITE_OIDC_CLIENT_ID` in development) | letters, digits and `. _ ~ : -`, up to 128 | `VITE_OIDC_CLIENT_ID`, else `medisentria-web` |
| `citizenOidcIssuer` | Citizens (`/my-health`) only: their own issuer | as `oidcIssuer` | `VITE_CITIZEN_OIDC_ISSUER`, else the staff issuer |
| `citizenOidcClientId` | Citizens only: their client id | as `oidcClientId` | `medisentria-citizen` when `citizenOidcIssuer` is set, else the staff client |
| `citizenOidcScope` | Citizens only: what the app asks for. Change it when the provider marks citizens by a role or group and does not know `citizen:self` | starts with `openid`; a staff permission is refused | `openid citizen:self` |
| `apiBase` | Where the server API lives | empty (same address as the app, behind one reverse proxy; the usual case) or an `https://` origin with no path | Same address as the app |

Rules the app enforces
- The file is public to every visitor. Never put a secret in it. Only the keys above are read; anything else is ignored.
- A missing, broken or hostile file never stops the app: a value that fails its check is ignored, reported in the browser console as `config.js: ...`, and the default is used. The app always starts.
- Precedence: `config.js`, then build-time `VITE_*` values (development), then the defaults.
- Serve `config.js` with `Content-Type: application/javascript` and `Cache-Control: no-store` so a change takes effect on the next page load. If the server answers a missing file with the app's HTML page, the browser logs one script error and the defaults apply.
- Format: keep it exactly one assignment, `window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "...", oidcClientId: "...", apiBase: "..." };`
- If `apiBase` is a different origin from the app, the API server must allow that origin (CORS) and the sign-in redirect addresses registered with the provider must include `<app origin>/sign-in`. Most deployments avoid this by serving the API on the same address through a reverse proxy (leave `apiBase` empty).

Not configurable here (deliberately)
- The demo-data switch is a build-time flag and is absent from production builds.
- Anything secret (database, signing keys, provider secrets) belongs to the server and the platform's secret store, never to this file.

Tests: `src/runtimeConfig.test.ts` (rules, precedence, hostile values) and `e2e/runtime-config.spec.ts` (API redirected, provider switched, hostile or missing file harmless).
