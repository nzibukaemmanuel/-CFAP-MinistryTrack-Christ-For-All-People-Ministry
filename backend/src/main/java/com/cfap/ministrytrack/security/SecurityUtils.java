package com.cfap.ministrytrack.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Access to the authenticated caller, derived from the verified JWT. */
public final class SecurityUtils {
    private SecurityUtils() { }

    public static Optional<UUID> currentUserId() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof Jwt jwt) {
            try { return Optional.of(UUID.fromString(jwt.getSubject())); } catch (IllegalArgumentException ignored) { }
        }
        return Optional.empty();
    }

    public static Optional<String> currentEmail() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof Jwt jwt ? Optional.ofNullable(jwt.getClaimAsString("email")) : Optional.empty();
    }

    /** The church decided the System Administrator may do everything in the system (decision of 2026-12-22). */
    public static boolean isSystemAdmin() { return hasAuthority("ROLE_SYSTEM_ADMIN"); }

    public static boolean hasAuthority(String authority) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(authority));
    }
}
