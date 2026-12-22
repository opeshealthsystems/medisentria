package com.opeshealth.medisentria.foundation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Refuses a suspended tenant's requests before any controller runs, so an endpoint cannot bypass suspension by forgetting a check. Part of the security chain only. */
public class SuspensionFilter extends OncePerRequestFilter {
    private final TenantSuspension suspension;
    public SuspensionFilter(TenantSuspension suspension) { this.suspension = suspension; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
            boolean admitted;
            try {
                admitted = suspension.admit(Principal.from(token.getToken()), request.getMethod(), request.getRequestURI().substring(request.getContextPath().length()));
            } catch (RuntimeException ex) {
                LoggerFactory.getLogger(SuspensionFilter.class).error("Tenant status check failed; request refused", ex);
                write(response, 503, "{\"error\":\"UNAVAILABLE\",\"reason\":\"TENANT_STATUS_UNAVAILABLE\"}");
                return;
            }
            if (!admitted) { write(response, 403, "{\"error\":\"FORBIDDEN\",\"reason\":\"" + TenantSuspension.REASON + "\"}"); return; }
        }
        chain.doFilter(request, response);
    }

    private static void write(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(body);
    }
}
