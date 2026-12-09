package com.opeshealth.medisentria.foundation;

import com.opeshealth.medisentria.Scope;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Authenticated caller. Every field comes from the issuer-signed token, never from the request body or headers.
 * Roles are NOT taken from the token: authorisation comes from approved access grants (CORE-07).
 */
public record Principal(Scope scope, String jti, Instant issuedAt, Instant authTime, Set<String> amr, String deviceId) {
    static final long STEP_UP_WINDOW_SECONDS = 900;

    public static Principal from(Jwt jwt) {
        Scope scope = Scope.from(jwt);
        Object amrClaim = jwt.getClaims().get("amr");
        Set<String> amr = amrClaim instanceof Collection<?> values
            ? values.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet()) : Set.of();
        Object authTime = jwt.getClaims().get("auth_time");
        Instant auth = null;
        if (authTime instanceof Instant instant) auth = instant;
        else if (authTime instanceof Number number) auth = Instant.ofEpochSecond(number.longValue());
        Object device = jwt.getClaims().get("device_id");
        String deviceId = device instanceof String text && text.length() <= 100 && text.matches("[A-Za-z0-9_.:-]+") ? text : null;
        String jti = jwt.getId() != null && jwt.getId().length() <= 200 ? jwt.getId() : null;
        return new Principal(scope, jti, jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt(), auth, amr, deviceId);
    }

    public String actor() { return scope.actor(); }

    /** Step-up: the issuer asserted multi-factor authentication recently. */
    public boolean hasStepUp(Instant now) {
        return amr.contains("mfa") && authTime != null
            && !authTime.isBefore(now.minusSeconds(STEP_UP_WINDOW_SECONDS)) && !authTime.isAfter(now.plusSeconds(60));
    }
}
