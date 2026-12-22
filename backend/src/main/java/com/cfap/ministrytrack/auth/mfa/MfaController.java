package com.cfap.ministrytrack.auth.mfa;

import com.cfap.ministrytrack.auth.LoginRateLimiter;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A signed-in person manages their own two-step sign-in. */
@RestController
@RequestMapping("/api/v1/auth/mfa")
@Tag(name = "Two-step sign-in")
@PreAuthorize("isAuthenticated()")
public class MfaController {
    public record CodeForm(@NotBlank @Size(max = 32) String code) { }
    public record DisableForm(@NotBlank @Size(max = 128) String password, @NotBlank @Size(max = 32) String code) { }
    public record RecoveryCodes(List<String> codes) { }

    private final MfaService mfa;
    private final LoginRateLimiter limiter;

    public MfaController(MfaService mfa, LoginRateLimiter limiter) { this.mfa = mfa; this.limiter = limiter; }

    private static UUID me() { return SecurityUtils.currentUserId().orElseThrow(); }

    @GetMapping
    public ApiResponse<MfaService.Status> status() { return ApiResponse.ok(mfa.status(me())); }

    @PostMapping("/setup")
    public ApiResponse<MfaService.Setup> setup() { return ApiResponse.ok(mfa.beginSetup(me())); }

    @PostMapping("/confirm")
    public ApiResponse<RecoveryCodes> confirm(@Valid @RequestBody CodeForm body, HttpServletRequest req) {
        limiter.check(req.getRemoteAddr(), "mfa:" + me());
        return ApiResponse.ok(new RecoveryCodes(mfa.confirmSetup(me(), body.code())));
    }

    @PostMapping("/disable")
    public ApiResponse<MfaService.Status> disable(@Valid @RequestBody DisableForm body, HttpServletRequest req) {
        limiter.check(req.getRemoteAddr(), "mfa:" + me());
        mfa.disable(me(), body.password(), body.code());
        return ApiResponse.ok(mfa.status(me()));
    }

    @PostMapping("/recovery-codes")
    public ApiResponse<RecoveryCodes> recoveryCodes(@Valid @RequestBody CodeForm body, HttpServletRequest req) {
        limiter.check(req.getRemoteAddr(), "mfa:" + me());
        return ApiResponse.ok(new RecoveryCodes(mfa.regenerateRecoveryCodes(me(), body.code())));
    }
}
