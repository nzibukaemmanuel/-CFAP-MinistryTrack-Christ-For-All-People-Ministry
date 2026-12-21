package com.cfap.ministrytrack.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** All values are environment-driven; see application*.yml. */
@ConfigurationProperties(prefix = "cfap.auth")
public record AuthProperties(String jwtSecret, Duration accessTokenTtl, Duration refreshTokenTtl,
                             boolean cookieSecure, int maxFailedLogins, Duration lockDuration,
                             Duration resetTokenTtl, String appBaseUrl, boolean logMailLinks,
                             boolean mailEnabled, String mailFrom,
                             String bootstrapAdminEmail, String bootstrapAdminPassword) {
    public AuthProperties {
        if (accessTokenTtl == null) accessTokenTtl = Duration.ofMinutes(15);
        if (refreshTokenTtl == null) refreshTokenTtl = Duration.ofDays(7);
        if (maxFailedLogins <= 0) maxFailedLogins = 5;
        if (lockDuration == null) lockDuration = Duration.ofMinutes(15);
        if (resetTokenTtl == null) resetTokenTtl = Duration.ofMinutes(30);
        if (appBaseUrl == null || appBaseUrl.isBlank()) appBaseUrl = "http://localhost:4200";
    }
}
