package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.auth.AuthDtos.*;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.UserDto;
import com.cfap.ministrytrack.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {
    static final String COOKIE = "cfap_rt";
    /** Custom header that browsers will not attach cross-site without a CORS preflight: CSRF defence for cookie endpoints. */
    static final String CSRF_HEADER = "X-CFAP-CSRF";
    private static final String COOKIE_PATH = "/api/v1/auth";

    private final AuthService auth;
    private final UserService users;
    private final AuthProperties props;
    private final LoginHistoryRepository history;

    public AuthController(AuthService auth, UserService users, AuthProperties props, LoginHistoryRepository history) {
        this.auth = auth; this.users = users; this.props = props; this.history = history;
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in. Returns an access token; sets the refresh token as an HttpOnly cookie.")
    public ApiResponse<SessionResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest req, HttpServletResponse res) {
        IssuedSession s = auth.login(body.email(), body.password(), req.getRemoteAddr(), req.getHeader(HttpHeaders.USER_AGENT));
        if (s.refreshToken() != null) setCookie(res, s.refreshToken()); // no cookie until the second step is done
        return ApiResponse.ok(s.session());
    }

    @PostMapping("/mfa/verify")
    @Operation(summary = "Second sign-in step: the challenge from login plus an authenticator-app code or a recovery code.")
    public ApiResponse<SessionResponse> verifyMfa(@Valid @RequestBody MfaVerifyRequest body, HttpServletRequest req, HttpServletResponse res) {
        IssuedSession s = auth.verifyMfa(body.mfaToken(), body.code(), req.getRemoteAddr(), req.getHeader(HttpHeaders.USER_AGENT));
        setCookie(res, s.refreshToken());
        return ApiResponse.ok(s.session());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate the refresh cookie and get a new access token. Requires the X-CFAP-CSRF header.")
    public ApiResponse<SessionResponse> refresh(@CookieValue(name = COOKIE, required = false) String token,
                                                HttpServletRequest req, HttpServletResponse res) {
        requireCsrfHeader(req);
        IssuedSession s = auth.refresh(token, req.getRemoteAddr(), req.getHeader(HttpHeaders.USER_AGENT));
        setCookie(res, s.refreshToken());
        return ApiResponse.ok(s.session());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name = COOKIE, required = false) String token, HttpServletRequest req, HttpServletResponse res) {
        requireCsrfHeader(req);
        auth.logout(token);
        res.addHeader(HttpHeaders.SET_COOKIE, cookie("", 0).toString());
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Message> forgot(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest req) {
        auth.forgotPassword(body.email(), req.getRemoteAddr());
        return ApiResponse.ok(new Message("If an account exists for that email, a reset link has been sent."));
    }

    @PostMapping("/reset-password")
    public ApiResponse<Message> reset(@Valid @RequestBody ResetPasswordRequest body) {
        auth.resetPassword(body.token(), body.newPassword());
        return ApiResponse.ok(new Message("Password updated. You can now sign in."));
    }

    @PostMapping("/change-password")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SessionResponse> changePassword(@Valid @RequestBody ChangePasswordRequest body,
                                                       HttpServletRequest req, HttpServletResponse res) {
        UUID id = SecurityUtils.currentUserId().orElseThrow();
        IssuedSession s = auth.changePassword(id, body.currentPassword(), body.newPassword(),
                req.getRemoteAddr(), req.getHeader(HttpHeaders.USER_AGENT));
        setCookie(res, s.refreshToken());
        return ApiResponse.ok(s.session());
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<UserDto> me() {
        return ApiResponse.ok(users.get(SecurityUtils.currentUserId().orElseThrow()));
    }

    @PutMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<UserDto> updateMe(@Valid @RequestBody UpdateProfileRequest body) {
        return ApiResponse.ok(users.updateProfile(SecurityUtils.currentUserId().orElseThrow(),
                body.firstName(), body.lastName(), body.phone()));
    }

    public record LoginEvent(Instant occurredAt, boolean success, String failureReason, String ipAddress, String userAgent) { }

    @GetMapping("/me/login-history")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<LoginEvent>> myLoginHistory(@RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size) {
        var p = history.findByUserIdOrderByOccurredAtDesc(SecurityUtils.currentUserId().orElseThrow(),
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(PageResponse.of(p, h -> new LoginEvent(h.getOccurredAt(), h.isSuccess(),
                h.getFailureReason(), h.getIpAddress(), h.getUserAgent())));
    }

    private void requireCsrfHeader(HttpServletRequest req) {
        String v = req.getHeader(CSRF_HEADER);
        if (v == null || v.isBlank()) throw new ApiException(HttpStatus.FORBIDDEN, "CSRF_HEADER_MISSING", "Missing required header");
    }

    private void setCookie(HttpServletResponse res, String raw) {
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(raw, props.refreshTokenTtl().toSeconds()).toString());
    }

    private ResponseCookie cookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(props.cookieSecure()).sameSite("Strict")
                .path(COOKIE_PATH).maxAge(maxAgeSeconds).build();
    }
}
