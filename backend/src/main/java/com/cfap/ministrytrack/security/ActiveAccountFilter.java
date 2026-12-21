package com.cfap.ministrytrack.security;

import com.cfap.ministrytrack.common.api.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * A valid access token is not enough: the account must still be enabled. This closes the window in which a
 * deactivated user's already-issued token (up to 15 minutes) would keep working.
 */
public class ActiveAccountFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();

    public ActiveAccountFilter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof Jwt jwt && !enabled(jwt.getSubject())) {
            SecurityContextHolder.clearContext();
            res.setStatus(401);
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            res.getWriter().write(json.writeValueAsString(ApiError.of(401, "UNAUTHENTICATED",
                    "This account is no longer active", req.getRequestURI())));
            return;
        }
        chain.doFilter(req, res);
    }

    private boolean enabled(String subject) {
        try {
            List<Boolean> r = jdbc.queryForList("SELECT enabled FROM users WHERE id = ?", Boolean.class, UUID.fromString(subject));
            return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
