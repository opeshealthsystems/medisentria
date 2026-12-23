package com.opeshealth.medisentria;

import com.nimbusds.jwt.JWTParser;
import java.net.URI;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * How a citizen's sign-in is told apart from a staff sign-in (docs/release/citizen-sign-in.md). The operator names the claim and value that mark a citizen and, optionally, a separate issuer for citizens.
 * A sign-in is either staff or citizen, never both: one that matches both, or comes from the wrong issuer for its kind, gets no right at all. Half a configuration stops start-up.
 */
@Component
class CitizenSignIn {
    static final String CITIZEN = "CITIZEN";
    /** Put before the account number of a citizen from a separate issuer, so that it can never equal the account number of a member of staff. */
    static final String SUBJECT_PREFIX = "citizen:";
    static final Set<String> STAFF_SCOPES = Set.of("foundation:read", "foundation:write", "surveillance:read", "surveillance:write");

    private final String claim, value, issuer, jwks;

    @Autowired
    CitizenSignIn(@Value("${app.auth.issuer}") String staffIssuer, @Value("${app.auth.citizen-claim:}") String claim, @Value("${app.auth.citizen-value:}") String value,
            @Value("${app.auth.citizen-issuer:}") String issuer, @Value("${app.auth.citizen-jwks-uri:}") String jwks) {
        claim = claim.trim(); value = value.trim(); issuer = issuer.trim(); jwks = jwks.trim();
        if (claim.isEmpty() != value.isEmpty()) throw new IllegalStateException("APP_AUTH_CITIZEN_CLAIM and APP_AUTH_CITIZEN_VALUE must be set together");
        if (issuer.isEmpty() != jwks.isEmpty()) throw new IllegalStateException("APP_AUTH_CITIZEN_ISSUER and APP_AUTH_CITIZEN_JWKS_URI must be set together");
        this.claim = claim.isEmpty() ? "scope" : claim; this.value = value.isEmpty() ? "citizen:self" : value; this.issuer = issuer; this.jwks = jwks;
        if (this.claim.length() > 200 || this.value.length() > 200 || this.value.chars().anyMatch(Character::isWhitespace) && spaceSeparated(this.claim)) throw new IllegalStateException("APP_AUTH_CITIZEN_CLAIM or APP_AUTH_CITIZEN_VALUE is not usable");
        if (Set.of("iss", "aud", "sub", "exp", "nbf", "iat", "jti", "tenant_id", "facility_id").contains(this.claim)) throw new IllegalStateException("APP_AUTH_CITIZEN_CLAIM must be a permission, role or group claim");
        if (spaceSeparated(this.claim) && STAFF_SCOPES.contains(this.value)) throw new IllegalStateException("APP_AUTH_CITIZEN_VALUE is a staff permission");
        if (separate()) {
            if (issuer.equals(staffIssuer.trim())) throw new IllegalStateException("APP_AUTH_CITIZEN_ISSUER must differ from APP_AUTH_ISSUER; leave it empty when both use the same one");
            web("APP_AUTH_CITIZEN_ISSUER", issuer); web("APP_AUTH_CITIZEN_JWKS_URI", jwks);
        }
    }
    /** Plain http is possible because the packaged sign-in service is read inside the private container network. */
    private static void web(String name, String v) {
        try { URI u = URI.create(v); if (u.getHost() != null && Set.of("http", "https").contains(u.getScheme())) return; } catch (IllegalArgumentException ignored) { /* reported below */ }
        throw new IllegalStateException(name + " must be a web address");
    }

    boolean separate() { return !issuer.isEmpty(); }
    String issuer() { return issuer; }
    String jwks() { return jwks; }

    /** Each issuer's tokens are checked only against that issuer's own keys. Anybody else's are refused. */
    static JwtDecoder route(String staffIssuer, JwtDecoder staff, String citizenIssuer, JwtDecoder citizens) {
        return token -> {
            String from;
            try { from = JWTParser.parse(token).getJWTClaimsSet().getIssuer(); } catch (java.text.ParseException | RuntimeException ex) { throw new BadJwtException("Malformed token"); }
            if (staffIssuer.equals(from)) return staff.decode(token);
            if (citizenIssuer.equals(from)) return citizens.decode(token);
            throw new BadJwtException("Unknown issuer");
        };
    }

    Converter<Jwt, AbstractAuthenticationToken> converter() { return token -> new JwtAuthenticationToken(token, authorities(token)); }

    Collection<GrantedAuthority> authorities(Jwt token) {
        Set<String> scopes = new LinkedHashSet<>(values(token.getClaims(), "scope")); scopes.addAll(values(token.getClaims(), "scp"));
        scopes.retainAll(STAFF_SCOPES);
        boolean citizen = marked(token.getClaims()), fromCitizens = separate() && issuer.equals(String.valueOf(token.getClaims().get("iss")));
        if (citizen && !scopes.isEmpty()) return List.of();
        if (citizen) return !separate() || fromCitizens ? List.of(new SimpleGrantedAuthority(CITIZEN)) : List.of();
        return fromCitizens ? List.of() : scopes.stream().<GrantedAuthority>map(s -> new SimpleGrantedAuthority("SCOPE_" + s)).toList();
    }

    private boolean marked(Map<String, Object> claims) { return values(claims, claim).contains(value); }
    private static boolean spaceSeparated(String claim) { return claim.equals("scope") || claim.equals("scp"); }

    /** A claim by its exact name (names may contain dots, as in a web address), otherwise by its path, such as realm_access.roles. */
    private static Collection<String> values(Map<String, Object> claims, String name) {
        Object found = claims.get(name);
        if (found == null && name.indexOf('.') > 0) {
            found = claims;
            for (String part : name.split("\\.")) found = found instanceof Map<?, ?> m ? m.get(part) : null;
        }
        if (found instanceof Collection<?> all) return all.stream().filter(String.class::isInstance).map(String.class::cast).toList();
        if (found instanceof String text) return spaceSeparated(name) ? List.of(text.trim().split("\\s+")) : List.of(text);
        return List.of();
    }
}
