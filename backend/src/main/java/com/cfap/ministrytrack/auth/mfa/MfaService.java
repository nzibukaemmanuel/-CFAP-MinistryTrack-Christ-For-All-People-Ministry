package com.cfap.ministrytrack.auth.mfa;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.auth.RefreshSessionRepository;
import com.cfap.ministrytrack.auth.TokenService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.settings.SettingsService;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Two-step sign-in with an authenticator app. A person turns it on by scanning a QR code and proving one code, and is given
 * one-time recovery codes for a lost phone. Every change is audited; a code can be used only once.
 */
@Service
public class MfaService {
    public static final String REQUIRED_SETTING = "security.mfa_required";
    static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    static final int MAX_CHALLENGE_ATTEMPTS = 5;
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Status(boolean enabled, boolean requiredByPolicy, int recoveryCodesLeft) { }
    public record Setup(String secret, String otpauthUri, String qrImage) { }

    private final JdbcTemplate jdbc;
    private final MfaCrypto crypto;
    private final SettingsService settings;
    private final AuditService audit;
    private final PasswordEncoder encoder;
    private final RefreshSessionRepository sessions;

    public MfaService(JdbcTemplate jdbc, MfaCrypto crypto, SettingsService settings, AuditService audit, PasswordEncoder encoder, RefreshSessionRepository sessions) {
        this.jdbc = jdbc; this.crypto = crypto; this.settings = settings; this.audit = audit; this.encoder = encoder; this.sessions = sessions;
    }

    // ---- state -------------------------------------------------------------------------------------------------

    public boolean isEnabled(UUID userId) {
        Boolean b = jdbc.queryForObject("select mfa_enabled from users where id = ?", Boolean.class, userId);
        return Boolean.TRUE.equals(b);
    }

    public boolean requiredByPolicy() { return settings.flag(REQUIRED_SETTING, false); }

    /** True when the church requires two-step sign-in and this person has not set it up yet. */
    public boolean setupRequired(UUID userId) { return requiredByPolicy() && !isEnabled(userId); }

    public Status status(UUID userId) {
        Integer left = jdbc.queryForObject("select count(*) from mfa_recovery_codes where user_id = ? and used_at is null", Integer.class, userId);
        return new Status(isEnabled(userId), requiredByPolicy(), left == null ? 0 : left);
    }

    // ---- turning it on -----------------------------------------------------------------------------------------

    /** Starts (or restarts) setup: a fresh secret is stored, still switched off until a code from it is proven. */
    @Transactional(noRollbackFor = ApiException.class)
    public Setup beginSetup(UUID userId) {
        if (isEnabled(userId)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MFA_ALREADY_ENABLED", "Two-step sign-in is already on. Turn it off first to set it up again.");
        String secret = Totp.newSecret();
        jdbc.update("update users set mfa_secret = ?, mfa_enabled = false where id = ?", crypto.encrypt(secret), userId);
        String email = jdbc.queryForObject("select email from users where id = ?", String.class, userId);
        String issuer = settings.branding().appName();
        String uri = "otpauth://totp/" + enc(issuer) + ":" + enc(email) + "?secret=" + secret + "&issuer=" + enc(issuer) + "&algorithm=SHA1&digits=6&period=30";
        return new Setup(secret, uri, qrSvg(uri));
    }

    /** Proves the person can produce codes, switches two-step on and returns the recovery codes (shown only this once). */
    @Transactional(noRollbackFor = ApiException.class)
    public List<String> confirmSetup(UUID userId, String code) {
        if (isEnabled(userId)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MFA_ALREADY_ENABLED", "Two-step sign-in is already on.");
        String stored = jdbc.query("select mfa_secret from users where id = ?", (rs, i) -> rs.getString(1), userId).stream().findFirst().orElse(null);
        if (stored == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MFA_SETUP_NOT_STARTED", "Start setup first.");
        if (!matchesTotp(userId, stored, code)) throw wrongCode();
        jdbc.update("update users set mfa_enabled = true, mfa_enrolled_at = ? where id = ?", Timestamp.from(Instant.now()), userId);
        List<String> codes = newRecoveryCodes(userId);
        audit.record("MFA_ENABLED", "User", userId, "Two-step sign-in turned on");
        return codes;
    }

    // ---- using it ----------------------------------------------------------------------------------------------

    /** A six-digit app code (each used once) or an unused recovery code. */
    @Transactional(noRollbackFor = ApiException.class)
    public boolean verify(UUID userId, String raw) {
        String code = raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase();
        if (code.matches("\\d{6}")) {
            String stored = jdbc.query("select mfa_secret from users where id = ? and mfa_enabled = true", (rs, i) -> rs.getString(1), userId).stream().findFirst().orElse(null);
            return stored != null && matchesTotp(userId, stored, code);
        }
        if (code.length() != 10) return false;
        return jdbc.update("update mfa_recovery_codes set used_at = ? where user_id = ? and code_hash = ? and used_at is null",
                Timestamp.from(Instant.now()), userId, TokenService.hash(code)) == 1;
    }

    /** Replay-safe: a time-step that has been accepted once is never accepted again. */
    private boolean matchesTotp(UUID userId, String storedSecret, String code) {
        String secret;
        try {
            secret = crypto.decrypt(storedSecret);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_SECRET_UNREADABLE", "Two-step sign-in cannot be checked for this account. Ask an administrator to reset it.");
        }
        long step = Totp.matchStep(secret, code, Instant.now());
        return step >= 0 && jdbc.update("update users set mfa_last_step = ? where id = ? and mfa_last_step < ?", step, userId, step) == 1;
    }

    // ---- turning it off / new codes ----------------------------------------------------------------------------

    @Transactional(noRollbackFor = ApiException.class)
    public void disable(UUID userId, String password, String code) {
        if (requiredByPolicy()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MFA_REQUIRED_BY_POLICY", "Two-step sign-in is required for everyone and cannot be turned off.");
        requireIdentity(userId, password, code);
        clear(userId);
        audit.record("MFA_DISABLED", "User", userId, "Two-step sign-in turned off by the account holder");
    }

    @Transactional(noRollbackFor = ApiException.class)
    public List<String> regenerateRecoveryCodes(UUID userId, String code) {
        if (!isEnabled(userId)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MFA_NOT_ENABLED", "Two-step sign-in is not on.");
        if (!verify(userId, code)) throw wrongCode();
        List<String> codes = newRecoveryCodes(userId);
        audit.record("MFA_RECOVERY_CODES_REGENERATED", "User", userId, null);
        return codes;
    }

    /** For someone who lost both phone and recovery codes. Never for your own account (a hijacked session must not be able to do it). */
    @Transactional(noRollbackFor = ApiException.class)
    public void adminReset(UUID actorId, UUID targetId) {
        if (actorId.equals(targetId)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USE_DISABLE_INSTEAD", "Turn off your own two-step sign-in from your Security page.");
        if (jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, targetId) == 0) throw new com.cfap.ministrytrack.common.exception.NotFoundException("User not found");
        clear(targetId);
        sessions.revokeAllForUser(targetId);
        audit.record("MFA_RESET", "User", targetId, "Reset by an administrator; the person must set it up again");
    }

    private void requireIdentity(UUID userId, String password, String code) {
        String hash = jdbc.queryForObject("select password_hash from users where id = ?", String.class, userId);
        if (password == null || !encoder.matches(password, hash)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        if (!verify(userId, code)) throw wrongCode();
    }

    private void clear(UUID userId) {
        jdbc.update("update users set mfa_enabled = false, mfa_secret = null, mfa_enrolled_at = null, mfa_last_step = 0 where id = ?", userId);
        jdbc.update("delete from mfa_recovery_codes where user_id = ?", userId);
        jdbc.update("delete from mfa_challenges where user_id = ?", userId);
    }

    // ---- the step between password and code --------------------------------------------------------------------

    /** The password was right but a code is still needed: returns a one-time token that proves nothing by itself. */
    @Transactional(noRollbackFor = ApiException.class)
    public String createChallenge(UUID userId) {
        jdbc.update("delete from mfa_challenges where expires_at < ?", Timestamp.from(Instant.now()));
        String raw = TokenService.newOpaqueToken();
        jdbc.update("insert into mfa_challenges (id, user_id, token_hash, expires_at) values (?, ?, ?, ?)", UUID.randomUUID(), userId, TokenService.hash(raw),
                Timestamp.from(Instant.now().plus(CHALLENGE_TTL)));
        return raw;
    }

    /** Looks up a live challenge and counts this attempt against it. */
    @Transactional(noRollbackFor = ApiException.class)
    public UUID useChallengeAttempt(String raw) {
        record Row(UUID id, UUID userId, int attempts, Instant expiresAt) { }
        List<Row> r = jdbc.query("select id, user_id, attempts, expires_at from mfa_challenges where token_hash = ?",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getTimestamp(4).toInstant()), TokenService.hash(raw == null ? "" : raw));
        if (r.isEmpty()) throw expired();
        Row row = r.get(0);
        if (row.expiresAt().isBefore(Instant.now()) || row.attempts() >= MAX_CHALLENGE_ATTEMPTS) {
            jdbc.update("delete from mfa_challenges where id = ?", row.id());
            throw expired();
        }
        jdbc.update("update mfa_challenges set attempts = attempts + 1 where id = ?", row.id());
        return row.userId();
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void finishChallenge(String raw) { jdbc.update("delete from mfa_challenges where token_hash = ?", TokenService.hash(raw)); }

    private static ApiException expired() { return new ApiException(HttpStatus.UNAUTHORIZED, "MFA_CHALLENGE_EXPIRED", "Your sign-in timed out. Please sign in again."); }
    /** A wrong code while signed in is a 400, not a 401: the browser must not read it as an expired session. */
    private static ApiException wrongCode() { return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MFA_CODE", "That code is not right. Check the code in your app and try again."); }
    public static ApiException badCode() { return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_MFA_CODE", "That code is not right. Check the code in your app and try again."); }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private List<String> newRecoveryCodes(UUID userId) {
        jdbc.update("delete from mfa_recovery_codes where user_id = ?", userId);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            StringBuilder c = new StringBuilder();
            for (int j = 0; j < 10; j++) c.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            jdbc.update("insert into mfa_recovery_codes (id, user_id, code_hash) values (?, ?, ?)", UUID.randomUUID(), userId, TokenService.hash(c.toString()));
            shown.add(c.substring(0, 5) + "-" + c.substring(5));
        }
        return shown;
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }

    /** The QR code as a self-contained SVG picture, so no image service is involved. */
    static String qrSvg(String text) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 2));
            StringBuilder svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + m.getWidth() + " " + m.getHeight()
                    + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"");
            for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) if (m.get(x, y)) svg.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
            svg.append("\"/></svg>");
            return "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.toString().getBytes(StandardCharsets.UTF_8));
        } catch (com.google.zxing.WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
