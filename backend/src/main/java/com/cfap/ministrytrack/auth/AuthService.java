package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.auth.AuthDtos.IssuedSession;
import com.cfap.ministrytrack.auth.AuthDtos.SessionResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserDto;
import com.cfap.ministrytrack.users.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final RefreshSessionRepository sessions;
    private final PasswordResetTokenRepository resets;
    private final LoginHistoryRepository history;
    private final TokenService tokens;
    private final PasswordEncoder encoder;
    private final LoginRateLimiter limiter;
    private final AuditService audit;
    private final MailService mail;
    private final AuthProperties props;
    private final String dummyHash;

    public AuthService(UserRepository users, RefreshSessionRepository sessions, PasswordResetTokenRepository resets,
                       LoginHistoryRepository history, TokenService tokens, PasswordEncoder encoder,
                       LoginRateLimiter limiter, AuditService audit, MailService mail, AuthProperties props) {
        this.users = users; this.sessions = sessions; this.resets = resets; this.history = history;
        this.tokens = tokens; this.encoder = encoder; this.limiter = limiter; this.audit = audit;
        this.mail = mail; this.props = props;
        this.dummyHash = encoder.encode("timing-equaliser-not-a-real-password");
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
    }

    private static ApiException invalidRefresh() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Your session has expired. Please sign in again.");
    }

    /** Failed-attempt counters must persist even though the request ends in an error, hence noRollbackFor. */
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedSession login(String rawEmail, String password, String ip, String ua) {
        String email = rawEmail.trim().toLowerCase();
        limiter.check(ip, email);
        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash); // equalise timing so unknown accounts are not distinguishable
            history.save(new LoginHistory(null, email, false, "UNKNOWN_USER", ip, ua));
            throw invalidCredentials();
        }
        if (user.isLocked()) {
            history.save(new LoginHistory(user.getId(), email, false, "ACCOUNT_LOCKED", ip, ua));
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "This account is temporarily locked after repeated failed sign-ins. Try again later.");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.registerFailedLogin(props.maxFailedLogins(), props.lockDuration());
            history.save(new LoginHistory(user.getId(), email, false, "BAD_PASSWORD", ip, ua));
            if (user.isLocked()) audit.record(user.getId(), email, "ACCOUNT_LOCKED", "User", user.getId(), "Too many failed sign-ins");
            throw invalidCredentials();
        }
        if (!user.isEnabled()) {
            history.save(new LoginHistory(user.getId(), email, false, "ACCOUNT_DISABLED", ip, ua));
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "This account has been deactivated. Contact an administrator.");
        }
        user.registerSuccessfulLogin();
        history.save(new LoginHistory(user.getId(), email, true, null, ip, ua));
        return newSession(user, UUID.randomUUID(), ip, ua);
    }

    /** Rotates the refresh token. Re-use of an already-rotated token revokes the whole session family. */
    @Transactional(noRollbackFor = ApiException.class)
    public IssuedSession refresh(String rawToken, String ip, String ua) {
        if (rawToken == null || rawToken.isBlank()) throw invalidRefresh();
        RefreshSession s = sessions.findByTokenHash(TokenService.hash(rawToken)).orElseThrow(AuthService::invalidRefresh);
        if (s.isRevoked()) {
            sessions.revokeFamily(s.getFamilyId());
            audit.record(s.getUserId(), null, "REFRESH_TOKEN_REUSE_DETECTED", "User", s.getUserId(), "Session family revoked");
            throw invalidRefresh();
        }
        if (s.getExpiresAt().isBefore(Instant.now())) throw invalidRefresh();
        User user = users.findById(s.getUserId()).orElseThrow(AuthService::invalidRefresh);
        if (!user.isEnabled()) {
            sessions.revokeFamily(s.getFamilyId());
            throw invalidRefresh();
        }
        s.revoke();
        sessions.save(s);
        return newSession(user, s.getFamilyId(), ip, ua);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        sessions.findByTokenHash(TokenService.hash(rawToken)).ifPresent(s -> sessions.revokeFamily(s.getFamilyId()));
    }

    /** Always behaves identically whether or not the account exists (no user enumeration). */
    @Transactional
    public void forgotPassword(String rawEmail, String ip) {
        String email = rawEmail.trim().toLowerCase();
        limiter.check(ip, email);
        users.findByEmail(email).filter(User::isEnabled).ifPresent(u -> {
            resets.invalidateAllForUser(u.getId());
            String raw = TokenService.newOpaqueToken();
            resets.save(new PasswordResetToken(u.getId(), TokenService.hash(raw), Instant.now().plus(props.resetTokenTtl())));
            audit.record(u.getId(), u.getEmail(), "PASSWORD_RESET_REQUESTED", "User", u.getId(), null);
            mail.sendPasswordReset(u.getEmail(), props.appBaseUrl() + "/reset-password?token=" + raw);
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordPolicy.require(newPassword);
        PasswordResetToken t = resets.findByTokenHash(TokenService.hash(rawToken))
                .filter(PasswordResetToken::isUsable)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN",
                        "This reset link is invalid or has expired. Request a new one."));
        User u = users.findById(t.getUserId()).orElseThrow();
        u.setPasswordHash(encoder.encode(newPassword));
        u.setMustChangePassword(false);
        u.clearLockout();
        t.markUsed();
        sessions.revokeAllForUser(u.getId());
        audit.record(u.getId(), u.getEmail(), "PASSWORD_RESET", "User", u.getId(), null);
    }

    /** Success revokes every existing session and starts a fresh one for the caller. */
    @Transactional
    public IssuedSession changePassword(UUID userId, String current, String newPassword, String ip, String ua) {
        User u = users.findById(userId).orElseThrow(AuthService::invalidRefresh);
        // 400 (not 401): a wrong current password must not look like an expired session to the client.
        if (!encoder.matches(current, u.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }
        PasswordPolicy.require(newPassword);
        if (encoder.matches(newPassword, u.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_REUSED", "Choose a password different from the current one");
        }
        u.setPasswordHash(encoder.encode(newPassword));
        u.setMustChangePassword(false);
        sessions.revokeAllForUser(u.getId());
        audit.record(u.getId(), u.getEmail(), "PASSWORD_CHANGED", "User", u.getId(), null);
        return newSession(u, UUID.randomUUID(), ip, ua);
    }

    private IssuedSession newSession(User user, UUID family, String ip, String ua) {
        String raw = TokenService.newOpaqueToken();
        sessions.save(new RefreshSession(user.getId(), TokenService.hash(raw), family,
                Instant.now().plus(props.refreshTokenTtl()), ua, ip));
        SessionResponse body = new SessionResponse(tokens.issueAccessToken(user), "Bearer",
                tokens.accessTtlSeconds(), UserDto.from(user));
        return new IssuedSession(body, raw);
    }
}
