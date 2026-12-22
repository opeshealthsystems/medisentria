package com.opeshealth.medisentria.bootstrap;

import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Creates the first two administrators of a tenant that has no access grants at all. The running application cannot do this by design.
 * Two administrators, because access asked for by one must be approved by another. Run once, by a named operator with a named witness,
 * using the migration database account. Never part of the application artifact. See docs/release/first-administrator.md.
 */
public final class FirstAdminBootstrap {
    static final String PURPOSE = "foundation_administration";
    static final int DAYS = 30;

    public record Request(UUID tenant, String firstAdmin, String secondAdmin, String operator, String witness, String approvalRef) {
        public Request {
            Objects.requireNonNull(tenant, "tenant");
            if (tenant.equals(new UUID(0, 0))) throw new IllegalArgumentException("tenant must not be the nil UUID");
            for (String s : new String[] { firstAdmin, secondAdmin, operator, witness })
                if (s == null || !Check.OPAQUE.matcher(s).matches()) throw new IllegalArgumentException("Account IDs may use letters, digits and _ . : - only");
            if (approvalRef == null || !Check.REF.matcher(approvalRef).matches() || approvalRef.length() > 200) throw new IllegalArgumentException("Invalid approval reference");
            if (firstAdmin.equals(secondAdmin)) throw new IllegalArgumentException("The two administrators must be different people");
            if (operator.equals(witness)) throw new IllegalArgumentException("The witness must not be the operator");
            if (witness.equals(firstAdmin) || witness.equals(secondAdmin)) throw new IllegalArgumentException("Nobody may approve their own access: the witness cannot be one of the administrators");
        }
    }

    private FirstAdminBootstrap() {}

    public static void main(String[] args) throws SQLException {
        String url = required("APP_DB_URL"), user = required("APP_MIGRATION_DB_USER"), password = required("APP_MIGRATION_DB_PASSWORD");
        if (!url.startsWith("jdbc:postgresql:") || "medisentria_runtime".equals(user)) throw new IllegalArgumentException("Dedicated PostgreSQL migration account required");
        Request request = new Request(UUID.fromString(required("BOOTSTRAP_TENANT_ID")), required("BOOTSTRAP_ADMIN"), required("BOOTSTRAP_SECOND_ADMIN"),
            required("BOOTSTRAP_OPERATOR"), required("BOOTSTRAP_WITNESS"), required("BOOTSTRAP_APPROVAL_REF"));
        try (Connection c = DriverManager.getConnection(url, user, password)) { run(c, request); }
        System.out.println("Two administrators created for tenant " + request.tenant() + ". Their access ends in " + DAYS + " days: they must request and approve lasting access in the application.");
    }

    /** All or nothing, in one transaction. Refuses a tenant that already has any access grant, so it cannot be used to add or restore access. */
    public static void run(Connection c, Request r) throws SQLException {
        boolean auto = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            query(c, "select set_config('medisentria.tenant_id', ?, true)", r.tenant().toString());
            // The same lock the application takes to append audit entries, so two runs, or a run and the application, cannot interleave.
            query(c, "select pg_advisory_xact_lock(hashtextextended(?,0))", r.tenant().toString());
            try (PreparedStatement s = c.prepareStatement("select 1 from access_grant where tenant_id=? limit 1")) {
                s.setObject(1, r.tenant());
                try (ResultSet rs = s.executeQuery()) { if (rs.next()) throw new IllegalStateException("This tenant already has access grants: nothing was changed"); }
            }
            for (String admin : new String[] { r.firstAdmin(), r.secondAdmin() }) {
                for (String role : new String[] { "security_admin", "tenant_admin" }) {
                    UUID grant = UUID.randomUUID();
                    update(c, "insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (?,?,?,?,'tenant',?,now(),now()+make_interval(days => ?),?)",
                        r.tenant(), grant, admin, role, PURPOSE, DAYS, r.operator());
                    update(c, "insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (?,?,'APPROVED',?,?)", r.tenant(), grant, r.witness(), r.approvalRef());
                }
                audit(c, r, admin);
            }
            c.commit();
        } catch (SQLException | RuntimeException ex) {
            c.rollback();
            throw ex;
        } finally {
            c.setAutoCommit(auto);
        }
    }

    /** One entry per administrator in the tenant's tamper-evident chain, with the same hash the application computes and verifies. */
    private static void audit(Connection c, Request r, String admin) throws SQLException {
        long seq = 1;
        String prev = AuditService.GENESIS;
        try (PreparedStatement s = c.prepareStatement("select seq,hash from audit_event where tenant_id=? order by seq desc limit 1")) {
            s.setObject(1, r.tenant());
            try (ResultSet rs = s.executeQuery()) { if (rs.next()) { seq = rs.getLong(1) + 1; prev = rs.getString(2); } }
        }
        Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String correlation = UUID.randomUUID().toString(), action = "FIRST_ADMIN_BOOTSTRAP", type = "access_subject", reason = "WITNESSED_BOOTSTRAP";
        String hash = AuditService.hash(prev, r.tenant().toString(), seq, r.operator(), action, type, admin, "ALLOW", PURPOSE, reason, correlation, at);
        update(c, "insert into audit_event(tenant_id,seq,event_id,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash) values (?,?,?,?,?,?,?,?,'ALLOW',?,?,?,?,?)",
            r.tenant(), seq, UUID.randomUUID(), r.operator(), action, type, admin, PURPOSE, reason, correlation, Timestamp.from(at), prev, hash);
    }

    private static void query(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement s = bind(c, sql, args)) { s.executeQuery().close(); }
    }
    private static void update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement s = bind(c, sql, args)) { s.executeUpdate(); }
    }
    private static PreparedStatement bind(Connection c, String sql, Object... args) throws SQLException {
        PreparedStatement s = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
        return s;
    }
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing required environment variable: " + name);
        return value;
    }
}
