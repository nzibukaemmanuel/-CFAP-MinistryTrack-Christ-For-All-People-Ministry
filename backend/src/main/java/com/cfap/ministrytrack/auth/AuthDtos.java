package com.cfap.ministrytrack.auth;

import com.cfap.ministrytrack.users.UserDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() { }

    public record LoginRequest(@NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(max = 128) String password) { }
    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 255) String email) { }
    public record ResetPasswordRequest(@NotBlank @Size(max = 200) String token, @NotBlank @Size(max = 128) String newPassword) { }
    public record ChangePasswordRequest(@NotBlank @Size(max = 128) String currentPassword, @NotBlank @Size(max = 128) String newPassword) { }
    public record UpdateProfileRequest(@NotBlank @Size(max = 100) String firstName, @NotBlank @Size(max = 100) String lastName,
                                       @Size(max = 40) String phone) { }

    /** Returned in the body; the refresh token travels only in an HttpOnly cookie. */
    public record SessionResponse(String accessToken, String tokenType, long expiresInSeconds, UserDto user,
                                  boolean mfaRequired, String mfaToken, boolean mfaSetupRequired) {
        /** Password accepted, but a code from the authenticator app is still needed: no session exists yet. */
        public static SessionResponse challenge(String mfaToken) { return new SessionResponse(null, null, 0, null, true, mfaToken, false); }
    }
    public record MfaVerifyRequest(@NotBlank @Size(max = 200) String mfaToken, @NotBlank @Size(max = 32) String code) { }

    /** Service-internal: carries the raw refresh token to the controller, which puts it in the cookie. */
    public record IssuedSession(SessionResponse session, String refreshToken) { }

    public record Message(String message) { }
}
