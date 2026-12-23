# Signed code-set releases

A code-set release (LOINC, ICD-10 and others) can carry a digital signature. It proves that the codes in use are exactly those that were approved, and who holds the key. **Off by default**: then everything works as before and the release page says "Not signed".

## Settings

Put them in `country-profile.env`, the file the application reads. An incomplete, contradictory or unusable value stops start-up.

| Setting | Values | Default | Effect |
|---|---|---|---|
| `APP_CODE_SETS_SIGNING_MODE` | `off`, `platform`, `external` | `off` | Who signs |
| `APP_CODE_SETS_SIGNING_PRIVATE_KEY_FILE` | Path in the container | none | Needed for `platform`. Refused for `external` and `off` |
| `APP_CODE_SETS_SIGNING_PUBLIC_KEY_FILE` | Path in the container | none | Needed for `platform` and `external`. Refused for `off` |

| Mode | What happens |
|---|---|
| `off` | No signature. Setting a key file in this mode stops start-up |
| `platform` | The server signs a release when it is published or brought back into use |
| `external` | The key is held by another body. A release cannot be published, or brought back into use, until a signature by that key was added |

Changing the mode changes no signature that already exists.

## Making the keys

P-256 keys, PEM files (private key in PKCS#8). Use a key made for this purpose only.

```
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out code-sets.pem
openssl pkey -in code-sets.pem -pubout -out code-sets.pub.pem
```

Put the files in the folder named by `SIGNING_KEYS_DIR` in `deploy/.env` (default `deploy/signing-keys`); the application sees it as `/run/signing`. It runs as user number 10001: `chown 10001` and `chmod 400` for the private key. In `external` mode only the public key comes to this server.

## Signing outside the platform

1. Import the release. On its page, choose "Download the file to sign".
2. Where the key is held: `openssl dgst -sha256 -sign code-sets.pem -out release.sig code-set-<number>.txt`
3. On the release page, a reviewer chooses `release.sig` and "Add signature". A signature by another key, or for another release, is refused.
4. Publish as usual.

The person who imported a release cannot sign, add a signature to, or publish it. Signing needs a recent two-step sign-in.

## What is signed

A small text file: the organisation, the release number, the code system, version, edition, licence and a SHA-256 digest of every code and mapping. The digest is computed again from the database before signing and at each check.

"Check the signature" gives one of five answers, and the answer is kept in the audit trail:

| Answer | Meaning |
|---|---|
| Valid | Signed with the key in use now, codes unchanged |
| Not signed | No signature |
| Does not match | Do not rely on it |
| Codes changed | The codes differ from those imported. Do not rely on the release |
| Earlier key | The signature matches a key that is not the one configured now |

To check without the platform: download the file, save the signature shown on the page with `base64 -d > release.sig`, then `openssl dgst -sha256 -verify code-sets.pub.pem -signature release.sig <file>`. Use a public key you got from its owner.

## Changing the key

Replace the files and restart. Releases signed before show "Earlier key". In `platform` mode choose "Sign this release"; in `external` mode add a new signature. Earlier signatures are kept.

## Limits

- Releases published while signing was off stay in use without a signature until someone signs them.
- In `platform` mode the key lies on the server. Whoever controls the server can sign. `external` avoids this.
- Hardware key storage is not connected directly. With `external` it can be used outside the platform.
