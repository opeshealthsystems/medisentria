package com.opeshealth.medisentria;

import com.opeshealth.medisentria.foundation.SuspensionFilter;
import com.opeshealth.medisentria.foundation.TenantSuspension;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
class SecurityConfiguration {
    @Bean JwtDecoder jwtDecoder(@Value("${app.auth.issuer}") String issuer, @Value("${app.auth.jwks-uri}") String jwksUri, CitizenSignIn citizens) {
        NimbusJwtDecoder staff = decoder(issuer, jwksUri);
        if (!citizens.separate()) return staff;
        NimbusJwtDecoder own = decoder(citizens.issuer(), citizens.jwks());
        own.setClaimSetConverter(MappedJwtClaimSetConverter.withDefaults(java.util.Map.of("sub", v -> v == null ? null : CitizenSignIn.SUBJECT_PREFIX + v)));
        return CitizenSignIn.route(issuer, staff, citizens.issuer(), own);
    }
    private static NimbusJwtDecoder decoder(String issuer, String jwksUri) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<Jwt>(JwtValidators.createDefaultWithIssuer(issuer), token -> {
            try {
                Scope.from(token);
                if (token.getExpiresAt() != null && token.getAudience() != null && token.getAudience().contains("medisentria")) return OAuth2TokenValidatorResult.success();
            } catch (RuntimeException ignored) { /* fail closed */ }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Required application scope missing", null));
        }));
        return decoder;
    }
    @Bean SecurityFilterChain api(HttpSecurity http, TenantSuspension suspension, CitizenSignIn citizens) throws Exception {
        // Stateless bearer-only API; no cookie authentication.
        return http.csrf(c -> c.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers(HttpMethod.GET, "/actuator/health", "/api/v1/public/profile", "/api/v1/public/certificate-trust", "/api/v1/public/certificate-status/*").permitAll()
                // Foundation modules (Increment 1) use their own token scopes; per-operation grants are enforced in the service layer.
                .requestMatchers(HttpMethod.GET, "/api/v1/foundation/**").hasAuthority("SCOPE_foundation:read")
                .requestMatchers(HttpMethod.POST, "/api/v1/foundation/**").hasAuthority("SCOPE_foundation:write")
                // A sign-in is staff or citizen, never both (CitizenSignIn): a citizen cannot reach any staff address, and staff cannot use the citizen addresses.
                .requestMatchers("/api/v1/my-health", "/api/v1/my-health/**").hasAuthority(CitizenSignIn.CITIZEN)
                .requestMatchers(HttpMethod.GET, "/api/v1/**").hasAuthority("SCOPE_surveillance:read")
                .requestMatchers(HttpMethod.POST, "/api/v1/**").hasAuthority("SCOPE_surveillance:write")
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(citizens.converter())))
            // Every authenticated, authorised request passes the tenant status check before reaching a controller.
            .addFilterAfter(new SuspensionFilter(suspension), AuthorizationFilter.class).build();
    }
}
