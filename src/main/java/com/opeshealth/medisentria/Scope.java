package com.opeshealth.medisentria;

import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/** All request scope comes from the authenticated token, never the request body or headers. */
record Scope(UUID tenantId, UUID facilityId, String actor) {
    static Scope from(Jwt token) {
        if (token == null) throw new AccessDeniedException("Authenticated scope required");
        try {
            String subject = token.getSubject();
            if (subject == null || subject.isBlank() || subject.length() > 255) throw new IllegalArgumentException();
            return new Scope(UUID.fromString(token.getClaimAsString("tenant_id")), UUID.fromString(token.getClaimAsString("facility_id")), subject);
        } catch (RuntimeException ex) { throw new AccessDeniedException("Valid tenant and facility scope required"); }
    }
}
