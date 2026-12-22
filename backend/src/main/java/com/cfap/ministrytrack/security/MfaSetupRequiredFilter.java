package com.cfap.ministrytrack.security;

import com.cfap.ministrytrack.common.api.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/** When two-step sign-in is required and not yet set up, the only usable endpoints are those needed to set it up. */
public class MfaSetupRequiredFilter extends OncePerRequestFilter {
    private static final Set<String> ALLOWED = Set.of("/api/v1/auth/change-password", "/api/v1/auth/me", "/api/v1/auth/logout", "/api/v1/auth/mfa", "/api/v1/auth/mfa/setup", "/api/v1/auth/mfa/confirm");
    private final JsonMapper json = JsonMapper.builder().build();

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof Jwt jwt && Boolean.TRUE.equals(jwt.getClaim("mfr")) && !ALLOWED.contains(req.getRequestURI())) {
            res.setStatus(403);
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            res.getWriter().write(json.writeValueAsString(ApiError.of(403, "MFA_SETUP_REQUIRED",
                    "Set up two-step sign-in before continuing", req.getRequestURI())));
            return;
        }
        chain.doFilter(req, res);
    }
}
