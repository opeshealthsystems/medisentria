# Country profile: what an installation decides

Set once per installation as environment variables (prefix `MEDISENTRIA_`), read at start-up. An unusable value stops the application. With nothing set, the specified Cameroon profile applies. Changing a value needs a restart.

| Variable | Decides | Default |
|---|---|---|
| `COUNTRY_CODE` | Country (two letters) | CM |
| `COUNTRY_NAME_EN`, `COUNTRY_NAME_FR` | Name shown in the app | Cameroon, Cameroun |
| `TIMEZONE` | Local time for display (storage is always UTC) | Africa/Douala |
| `CURRENCY`, `CURRENCY_MINOR_UNITS` | Money | XAF, 0 |
| `DATA_CONTROLLER_NAME`, `DATA_CONTROLLER_CONTACT` | Who is legally responsible for the data; shown on the account page | not set |
| `DPO_CONTACT` | Data protection officer | not set |
| `PRIVACY_LAW_NAME`, `PRIVACY_AUTHORITY_NAME` | Applicable law and regulator | Law No. 2024/017 (Cameroon); not set |
| `HEALTH_AUTHORITY_NAME` | Public health recipient | not set |
| `BACKUP_REGIONS` | Allowed backup locations, comma separated | cm-yaounde-1,cm-douala-1 |
| `UNVERIFIED_FACILITY_NOTIFICATIONS` | `FLAG` or `BLOCK` disease notifications from an unverified or unlicensed facility | FLAG |

A country other than CM must set `COUNTRY_NAME_EN`, `COUNTRY_NAME_FR`, `TIMEZONE`, `CURRENCY` and `BACKUP_REGIONS`.

**Already configurable elsewhere:** thresholds and time limits (in-app settings, second-person approval), case rules, schedules and catalogues (in the app), sign-in provider and addresses (deployment), suspension policy (`configuration-policy.md`).

**Deliberately not configurable:** audit trail, separation between organisations, no self-approval, small-count protection floor.

**Still limited:** languages are English and French only; public website wording and sample content are written around Cameroon in places; privacy law, authority and health authority names are recorded and served at `/api/v1/public/profile` but no workflow yet acts on them; this change does not adapt the specification or any legal review to another country.
