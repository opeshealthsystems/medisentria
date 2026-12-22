package com.opeshealth.medisentria.foundation;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Whether a suspended or offboarded tenant may do something. Looked up on every call, never cached. A query failure propagates, so the request is refused.
 * Checked twice: {@link SuspensionFilter} covers every HTTP request; {@link Gate} repeats it inside the business transaction and covers in-process callers.
 * A write already past both checks can still commit just after a suspension is recorded.
 */
@Component
public class TenantSuspension {
    public static final String REASON = "TENANT_SUSPENDED";
    /** state is SUSPENDED or OFFBOARDED (anything but ACTIVE blocks). */
    record Block(String state, String continuityRef) {}

    private final JdbcTemplate db;
    private final AuditService audit;
    private final SuspensionPolicy policy;
    private final TransactionTemplate tx;

    public TenantSuspension(JdbcTemplate db, AuditService audit, SuspensionPolicy policy, PlatformTransactionManager transactions) {
        this.db = db; this.audit = audit; this.policy = policy; this.tx = new TransactionTemplate(transactions);
    }

    /** Only the configured platform register may suspend, reactivate or offboard. Returns the refusal reason, or null. */
    public String registerProblem(UUID register) {
        UUID platform = policy.rules().platformRegister();
        if (platform == null) return "PLATFORM_REGISTER_NOT_CONFIGURED";
        return platform.equals(register) ? null : "NOT_PLATFORM_REGISTER";
    }

    /** The caller's own tenant's block, or empty. Must run in a transaction bound to the caller's scope. The platform register itself is never blocked. */
    private Optional<Block> block(Principal p) {
        UUID register = policy.rules().platformRegister(), tenant = p.scope().tenantId();
        if (register == null || register.equals(tenant)) return Optional.empty();
        return db.query("select state,continuity_ref from tenant_access_state where tenant_id=? and register_tenant_id=? order by seq desc limit 1",
                (rs, i) -> new Block(rs.getString(1), rs.getString(2)), tenant, register)
            .stream().filter(b -> !"ACTIVE".equals(b.state())).findFirst();
    }

    /** Whether the policy lets this blocked tenant do a catalogue action (or, under BLOCK_WRITES, a read). Offboarded tenants get nothing in any mode. */
    private boolean permitted(Block b, ReportingAction action, boolean read) {
        var rules = policy.rules();
        if (!"SUSPENDED".equals(b.state())) return false;
        return switch (rules.mode()) {
            case BLOCK_ALL -> false;
            case BLOCK_WRITES -> read;
            case BLOCK_ALL_EXCEPT_REPORTING -> action != null && rules.allowed().contains(action)
                && (!rules.requireContinuityReference() || b.continuityRef() != null);
        };
    }

    /** For {@link Gate}: REASON when the tenant is blocked for this action. A null action (capability display) is never a reporting action. */
    String problem(Principal p, String gateAction, Set<String> purposes) {
        Block b = block(p).orElse(null);
        if (b == null) return null;
        ReportingAction action = Arrays.stream(ReportingAction.values())
            .filter(a -> a.gateAction().equals(gateAction) && purposes.equals(Set.of(ReportingAction.PURPOSE))).findFirst().orElse(null);
        boolean read = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes web
            ? isRead(web.getRequest().getMethod()) : TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        return permitted(b, action, read) ? null : REASON;
    }

    /** Whether the caller's tenant is blocked from everything that is not an exception. Must be in a bound transaction. */
    public boolean blocked(Principal p) { return block(p).isPresent(); }

    private static boolean isRead(String method) { return method.equals("GET") || method.equals("HEAD"); }

    /** Audit reason carries the mode in force, for example TENANT_SUSPENDED:BLOCK_ALL. */
    String auditReason(String reason) { return reason + ":" + policy.rules().mode(); }

    /**
     * The HTTP decision: true to continue. A refusal and an exception are both audited, in the affected tenant, before anything else happens; if that audit cannot be
     * written the request fails.
     */
    public boolean admit(Principal p, String method, String path) {
        Block b = tx.execute(s -> { DatabaseScope.bind(db, p.scope()); return block(p).orElse(null); });
        if (b == null) return true;
        ReportingAction action = Arrays.stream(ReportingAction.values()).filter(a -> a.matches(method, path)).findFirst().orElse(null);
        String name = action == null ? "OTHER" : action.name(), ref = method + ":" + path;
        if (!permitted(b, action, isRead(method))) {
            audit.recordDenial(p, "SUSPENDED_TENANT_" + name, "request", ref, "tenant_lifecycle", auditReason(REASON));
            return false;
        }
        audit.recordException(p, "SUSPENDED_TENANT_" + name, "request", ref, "tenant_lifecycle", "SUSPENSION_EXCEPTION:" + policy.rules().mode());
        return true;
    }
}
