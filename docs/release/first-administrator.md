# First administrators of a new tenant

The application cannot create the first access grant: the runtime database account is not allowed to. This one-off tool does, under two named people.

**Who:** an operator (runs it) and a witness (watches, and is recorded as approver). Neither approves their own access: the witness cannot be one of the administrators.

**What it does, all or nothing:**
- creates two administrators, each with the security administrator and tenant administrator roles, for 30 days;
- writes one entry per administrator in the tenant's tamper-evident audit trail;
- refuses a tenant that already has any access grant, so it cannot add or restore access later.

Two administrators are needed because access one person asks for must be approved by another.

**Run** (after `migrateSchema`, with the migration database account, never the runtime account):

```
export APP_DB_URL=... APP_MIGRATION_DB_USER=... APP_MIGRATION_DB_PASSWORD=...
export BOOTSTRAP_TENANT_ID=<tenant UUID from the identity provider>
export BOOTSTRAP_ADMIN=<account ID> BOOTSTRAP_SECOND_ADMIN=<account ID>
export BOOTSTRAP_OPERATOR=<account ID> BOOTSTRAP_WITNESS=<account ID>
export BOOTSTRAP_APPROVAL_REF=<decision reference>
./gradlew --no-daemon bootstrapFirstAdmin
```

**Then, within 30 days:** the two administrators request and approve each other's lasting access, and everyone else's, in the application.

**Limits:** the tool cannot verify who is at the keyboard; the operator and witness names are what you type, so keep your own signed record. It has been tested on a disposable database only, never on real hosting.
