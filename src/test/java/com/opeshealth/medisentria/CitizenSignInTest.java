package com.opeshealth.medisentria;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Which sign-in is staff, which is a citizen, and which is neither. */
class CitizenSignInTest {
    private static final String STAFF = "https://staff.example.org", OTHER = "https://people.example.org", KEYS = "https://people.example.org/keys";
    private static Set<String> rights(CitizenSignIn c, String issuer, Map<String, Object> claims) {
        Jwt t = Jwt.withTokenValue("x").header("alg", "RS256").claim("iss", issuer).expiresAt(Instant.now().plusSeconds(60)).claims(m -> m.putAll(claims)).build();
        return c.authorities(t).stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
    @Test void withoutConfigurationThePermissionMarksACitizenAndBothTogetherAreRefused() {
        var c = new CitizenSignIn(STAFF, "", "", "", "");
        assertEquals(Set.of("CITIZEN"), rights(c, STAFF, Map.of("scope", "openid citizen:self")));
        assertEquals(Set.of("SCOPE_foundation:read", "SCOPE_surveillance:read"), rights(c, STAFF, Map.of("scope", "openid foundation:read surveillance:read other")));
        for (String staff : CitizenSignIn.STAFF_SCOPES) assertEquals(Set.of(), rights(c, STAFF, Map.of("scope", "citizen:self " + staff)), staff);
        assertEquals(Set.of(), rights(c, STAFF, Map.of()));
        assertEquals(Set.of(), rights(c, STAFF, Map.of("scope", "CITIZEN xcitizen:self")));
    }
    @Test void aRoleOrGroupMarksACitizenWhereverTheProviderPutsIt() {
        var role = new CitizenSignIn(STAFF, "realm_access.roles", "citizen", "", "");
        assertEquals(Set.of("CITIZEN"), rights(role, STAFF, Map.of("realm_access", Map.of("roles", List.of("offline", "citizen")))));
        assertEquals(Set.of(), rights(role, STAFF, Map.of("realm_access", Map.of("roles", List.of("citizen")), "scope", "surveillance:read")));
        assertEquals(Set.of(), rights(role, STAFF, Map.of("realm_access", Map.of("roles", List.of("citizens")))));
        assertEquals(Set.of(), rights(role, STAFF, Map.of("scope", "citizen:self"))); // the standard mark no longer counts
        var address = new CitizenSignIn(STAFF, "https://example.org/groups", "My citizens", "", "");
        assertEquals(Set.of("CITIZEN"), rights(address, STAFF, Map.of("https://example.org/groups", List.of("My citizens"))));
        assertEquals(Set.of("CITIZEN"), rights(address, STAFF, Map.of("https://example.org/groups", "My citizens")));
        assertEquals(Set.of(), rights(address, STAFF, Map.of("https://example.org/groups", Map.of("My citizens", true))));
    }
    @Test void aSeparateIssuerGivesOnlyCitizensAndTheStaffIssuerOnlyStaff() {
        var c = new CitizenSignIn(STAFF, "", "", OTHER, KEYS);
        assertEquals(Set.of("CITIZEN"), rights(c, OTHER, Map.of("scope", "citizen:self")));
        assertEquals(Set.of(), rights(c, STAFF, Map.of("scope", "citizen:self")));
        assertEquals(Set.of(), rights(c, OTHER, Map.of("scope", "surveillance:read surveillance:write")));
        assertEquals(Set.of(), rights(c, OTHER, Map.of("scope", "surveillance:read citizen:self")));
        assertEquals(Set.of("SCOPE_surveillance:read"), rights(c, STAFF, Map.of("scope", "surveillance:read")));
    }
    @Test void halfAConfigurationStopsStartUp() {
        for (String[] x : new String[][] {{"roles", "", "", ""}, {"", "citizen", "", ""}, {"", "", OTHER, ""}, {"", "", "", KEYS}, {"", "", STAFF, KEYS}, {"", "", "not an address", KEYS}, {"", "", OTHER, "keys"}, {"scope", "surveillance:read", "", ""}, {"scope", "two words", "", ""}, {"sub", "x", "", ""}})
            assertThrows(IllegalStateException.class, () -> new CitizenSignIn(STAFF, x[0], x[1], x[2], x[3]), String.join("|", x));
    }
}
