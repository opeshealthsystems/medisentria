package com.opeshealth.medisentria.foundation;

import com.opeshealth.medisentria.Scope;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Synthetic fixtures only. Grants for the first administrators are seeded through the privileged test connection
 * (TEST_MIGRATION_DB_*), exactly as tenant provisioning (CORE-02, deferred) would, because the runtime login cannot
 * create the first grant by design.
 */
@SpringBootTest
public abstract class FoundationTestBase {
    @Autowired protected JdbcTemplate db;
    @Value("${APP_DB_URL}") String url;
    @Value("${TEST_MIGRATION_DB_USER}") String adminUser;
    @Value("${TEST_MIGRATION_DB_PASSWORD}") String adminPassword;

    @Autowired protected SuspensionPolicy suspensionPolicy;

    /** Stands in for the deployment setting app.suspension.platform-register-tenant-id (random synthetic tenants per test). */
    protected void designatePlatformRegister(UUID register) {
        var r = suspensionPolicy.rules();
        SuspensionPolicyTestAccess.set(suspensionPolicy, new SuspensionPolicy.Rules(r.mode(), r.allowed(), r.requireContinuityReference(), register));
    }

    protected static final UUID FACILITY = UUID.randomUUID();

    protected static Principal principal(UUID tenant, String subject) { return principal(tenant, subject, true); }
    protected static Principal principal(UUID tenant, String subject, boolean mfa) {
        Instant now = Instant.now();
        return new Principal(new Scope(tenant, FACILITY, subject), "jti-" + UUID.randomUUID(), now.minusSeconds(5), mfa ? now : null,
            mfa ? Set.of("pwd", "mfa") : Set.of("pwd"), null);
    }
    protected static String subject(String prefix) { return prefix + "-" + UUID.randomUUID().toString().substring(0, 8); }

    protected Connection admin() throws SQLException { return DriverManager.getConnection(url, adminUser, adminPassword); }

    protected void adminSql(String sql, Object... args) {
        try (Connection c = admin(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
            s.execute();
        } catch (SQLException ex) { throw new IllegalStateException(ex); }
    }
    protected long adminCount(String sql, Object... args) {
        try (Connection c = admin(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
            var rs = s.executeQuery(); rs.next(); return rs.getLong(1);
        } catch (SQLException ex) { throw new IllegalStateException(ex); }
    }

    /** Seed an approved, currently valid grant (privileged fixture; bypasses the service on purpose). */
    protected void grant(UUID tenant, String subject, String role, String purpose) { grant(tenant, subject, role, purpose, "tenant"); }
    protected void grant(UUID tenant, String subject, String role, String purpose, String scope) {
        UUID id = UUID.randomUUID();
        adminSql("insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (?,?,?,?,?,?,now()-interval '1 hour',now()+interval '30 days','fixture')",
            tenant, id, subject, role, scope, purpose);
        adminSql("insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture:approval')", tenant, id);
    }
    protected long denials(UUID tenant, String reason) {
        return adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code=?", tenant, reason);
    }
}
