# Sign-in for citizens

The citizen app (`/my-health`) needs its own accounts. A sign-in is either staff or citizen, never both. The server decides from the signed token on every request:

| Sign-in | Staff addresses | Citizen addresses |
|---|---|---|
| Staff permissions only | as granted | refused |
| Marked as a citizen, no staff permission | refused | own record, after a health centre linked it |
| Both | refused | refused |
| With a separate issuer: a citizen from the staff issuer, or staff permissions from the citizens' issuer | refused | refused |
| Any other issuer, or a key of the other issuer | refused | refused |

"Staff permissions" are `foundation:read`, `foundation:write`, `surveillance:read` and `surveillance:write`. **Changed:** a citizen's token must no longer carry `foundation:read`.

## With the packaged sign-in service

In `/etc/medisentria/decisions.env`, then `deploy/install.sh install`:

| Decision | Values | Standard |
|---|---|---|
| `CITIZEN_SIGN_IN` | `off`, `package`, `external` | `off` |
| `CITIZEN_SELF_REGISTRATION` | `yes`: people open an account with a user name and a password. `no`: staff create it on the server | none, must be decided |
| `CITIZEN_SECOND_FACTOR` | `required`: password and one-time code. `none`: password only | none, must be decided |

Citizens' accounts live in a separate account register with its own issuer, so no citizen account can become a staff account. Both decisions can be changed later by running `install` again; people already signed in keep their access until it expires. The organisation and facility in a citizen's token are fixed by the installation, not by the person.

Self-registration is safe for records, because an account shows nothing until a health centre has checked the person and given a code. It can still attract unwanted accounts: the web server limits how fast one address can ask, and there is no picture test. There is no e-mail or text message to reset a password.

| To | Command |
|---|---|
| Create, list | `deploy/accounts.sh --citizens add --username paul`, `... list` |
| Forgotten password, new telephone | `deploy/accounts.sh --citizens new-password paul`, `... new-code paul` |
| Close, open | `deploy/accounts.sh --citizens disable paul`, `... enable paul` |

## With your own provider

Set `CITIZEN_SIGN_IN=external` and the `CITIZEN_EXTERNAL_...` lines. They become these settings of the application; half a pair stops the start.

| Setting | Meaning | If empty |
|---|---|---|
| `APP_AUTH_CITIZEN_CLAIM`, `APP_AUTH_CITIZEN_VALUE` | What marks a citizen. A permission (`scope`), a role or a group; a path such as `realm_access.roles` or an exact name such as `https://example.org/groups` | `scope` and `citizen:self` |
| `APP_AUTH_CITIZEN_ISSUER`, `APP_AUTH_CITIZEN_JWKS_URI` | A separate issuer for citizens and the address of its keys | the staff issuer |

The token must also have the audience `medisentria`, an expiry, and `tenant_id` and `facility_id`, as for staff. With one issuer for both, register a separate client for citizens that adds no staff permission. In the web app (`config.js`): `citizenOidcIssuer`, `citizenOidcClientId`, `citizenOidcScope` (see [runtime-configuration.md](../engineering/runtime-configuration.md)); the installer writes them. Register `<site>/sign-in` as return address and as address after signing out.

With a separate issuer the account number is stored as `citizen:<number>`, so that it can never equal a staff number. Changing the issuer later means that everybody needs a new code from a health centre.

## Checked and not checked

Automatic tests cover every row of the first table with invented keys, and the start-up refusals. `deploy/install-verify.sh` opens an account through the real pages of the packaged service. No national or commercial provider has been tried.
