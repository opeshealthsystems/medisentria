// Environment settings for this deployment. Edit on the server; no rebuild. PUBLIC: never put a secret here.
// Empty values mean "use the default" (see docs/engineering/runtime-configuration.md).
window.__MEDISENTRIA_CONFIG__ = {
  oidcIssuer: "",
  oidcClientId: "",
  // Only when citizens sign in elsewhere, or with another client, than staff:
  citizenOidcIssuer: "",
  citizenOidcClientId: "",
  citizenOidcScope: "",
  apiBase: ""
};
