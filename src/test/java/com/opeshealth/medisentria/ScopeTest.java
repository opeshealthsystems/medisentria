package com.opeshealth.medisentria;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.junit.jupiter.api.Assertions.*;

class ScopeTest {
    @Test void missingFacilityIsDenied() {
        Jwt token = Jwt.withTokenValue("synthetic").header("alg","RS256").subject("synthetic-actor").claim("tenant_id",UUID.randomUUID().toString()).build();
        assertThrows(AccessDeniedException.class, () -> Scope.from(token));
    }
    @Test void validScopeIsReadFromToken() {
        UUID t=UUID.randomUUID(), f=UUID.randomUUID();
        Jwt token=Jwt.withTokenValue("synthetic").header("alg","RS256").subject("synthetic-actor").claim("tenant_id",t.toString()).claim("facility_id",f.toString()).build();
        assertEquals(new Scope(t,f,"synthetic-actor"),Scope.from(token));
    }
}
