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
    @Test void malformedAuthenticatedSubjectIsDeniedBeforePersistence() {
        UUID t=UUID.randomUUID(), f=UUID.randomUUID();
        for(String subject:java.util.List.of("", " ", "A"+(char)0+"B",
                "A"+(char)0xD800+"B", "A"+(char)0xDC00+"B",
                "A"+(char)0xDC00+(char)0xD800, "A".repeat(256))) {
            Jwt token=Jwt.withTokenValue("synthetic").header("alg","RS256")
                .subject(subject).claim("tenant_id",t.toString()).claim("facility_id",f.toString()).build();
            assertThrows(AccessDeniedException.class,()->Scope.from(token));
        }
        String subject=Character.toString(0x1F600).repeat(127)+"A";
        Jwt valid=Jwt.withTokenValue("synthetic").header("alg","RS256")
            .subject(subject).claim("tenant_id",t.toString()).claim("facility_id",f.toString()).build();
        assertEquals(new Scope(t,f,subject),Scope.from(valid));
    }
}
