package com.opeshealth.medisentria;

import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/** All request scope comes from the authenticated token, never the request body or headers. */
public record Scope(UUID tenantId, UUID facilityId, String actor) {
    public static Scope from(Jwt token) {
        if (token == null) throw new AccessDeniedException("Authenticated scope required");
        try {
            String subject = token.getSubject();
            if (!validActor(subject)) throw new IllegalArgumentException();
            return new Scope(requireUuid(token.getClaims().get("tenant_id")), requireUuid(token.getClaims().get("facility_id")), subject);
        } catch (RuntimeException ex) { throw new AccessDeniedException("Valid tenant and facility scope required"); }
    }
    // The authenticated subject is persisted in evidence and audit rows. Reject
    // values that cannot round-trip through PostgreSQL UTF-8 text.
    static boolean validActor(String subject) {
        return subject != null && !subject.isBlank() && subject.length() <= 255
                && subject.codePoints().noneMatch(c -> c == 0
                    || (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE));
    }
    private static UUID requireUuid(Object claim) {
        if (!(claim instanceof String value)) throw new IllegalArgumentException("UUID claim must be a string");
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value) || id.equals(new UUID(0L, 0L))) throw new IllegalArgumentException("Canonical non-nil UUID required");
        return id;
    }
}
