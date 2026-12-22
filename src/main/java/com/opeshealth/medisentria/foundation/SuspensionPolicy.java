package com.opeshealth.medisentria.foundation;

import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Deployment policy for suspended tenants (docs/release/configuration-policy.md). Read once at start-up. Defaults are the safe ones and any unknown or malformed value stops
 * start-up. That suspension is enforced at all is not configurable.
 */
@Component
public class SuspensionPolicy {
    public enum Mode { BLOCK_ALL, BLOCK_ALL_EXCEPT_REPORTING, BLOCK_WRITES }
    public record Rules(Mode mode, Set<ReportingAction> allowed, boolean requireContinuityReference, UUID platformRegister) {}

    static final String MODE = "app.suspension.mode";
    static final String ACTIONS = "app.suspension.allowed-reporting-actions";
    static final String CONTINUITY = "app.suspension.require-continuity-reference";
    static final String REGISTER = "app.suspension.platform-register-tenant-id";

    private Rules rules;

    @Autowired
    public SuspensionPolicy(Environment env) { this(env.getProperty(MODE), env.getProperty(ACTIONS), env.getProperty(CONTINUITY), env.getProperty(REGISTER)); }

    /** {@code null} means the key is not set. */
    SuspensionPolicy(String mode, String actions, String continuity, String register) {
        rules = parse(mode, actions, continuity, register);
        var log = LoggerFactory.getLogger(SuspensionPolicy.class);
        log.info("Tenant suspension policy: mode={} allowed-reporting-actions={} require-continuity-reference={} platform-register-tenant-id={}",
            rules.mode(), rules.allowed(), rules.requireContinuityReference(), rules.platformRegister() == null ? "NOT CONFIGURED" : rules.platformRegister());
        if (rules.platformRegister() == null)
            log.warn("No platform register configured ({}): suspend, reactivate and offboard are refused and no tenant is blocked, including tenants suspended under an earlier configuration.", REGISTER);
    }

    public Rules rules() { return rules; }

    static Rules parse(String mode, String actions, String continuity, String register) {
        Mode m = Mode.BLOCK_ALL_EXCEPT_REPORTING;
        if (mode != null) {
            try { m = Mode.valueOf(mode.trim()); } catch (IllegalArgumentException e) { throw bad(MODE, mode, "one of " + Arrays.toString(Mode.values())); }
        }
        Set<ReportingAction> allowed = EnumSet.allOf(ReportingAction.class);
        if (actions != null) {
            allowed = EnumSet.noneOf(ReportingAction.class);
            if (!actions.isBlank() && !actions.trim().equals("NONE")) {
                for (String a : actions.split(",", -1)) {
                    try { allowed.add(ReportingAction.valueOf(a.trim())); } catch (IllegalArgumentException e) { throw bad(ACTIONS, a, "NONE or a comma list from " + Arrays.toString(ReportingAction.values())); }
                }
            }
        }
        boolean required = true;
        if (continuity != null) {
            if (!continuity.trim().equals("true") && !continuity.trim().equals("false")) throw bad(CONTINUITY, continuity, "true or false");
            required = continuity.trim().equals("true");
        }
        UUID id = null;
        if (register != null && !register.isBlank()) {
            String v = register.trim();
            try { id = UUID.fromString(v); } catch (IllegalArgumentException e) { throw bad(REGISTER, register, "a tenant UUID or empty"); }
            if (!id.toString().equalsIgnoreCase(v) || id.equals(new UUID(0, 0))) throw bad(REGISTER, register, "a canonical non-nil tenant UUID or empty");
        }
        return new Rules(m, Collections.unmodifiableSet(allowed), required, id);
    }

    private static IllegalStateException bad(String key, String value, String expected) {
        return new IllegalStateException("Invalid " + key + " '" + value + "': expected " + expected + ". Start-up stopped; the suspension policy is never guessed.");
    }
}
