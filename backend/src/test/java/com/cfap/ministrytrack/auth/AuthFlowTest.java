package com.cfap.ministrytrack.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class AuthFlowTest extends IntegrationTestBase {

    @Autowired PasswordResetTokenRepository resetTokens;

    private static String json(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) sb.append(i > 0 ? "," : "").append('"').append(kv[i]).append("\":\"").append(kv[i + 1]).append('"');
        return sb.append('}').toString();
    }

    @Test
    void loginReturnsAccessTokenAndHttpOnlyStrictRefreshCookie() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        MvcResult r = login(u.getEmail(), PASSWORD);
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        String body = r.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.data.accessToken")).isNotBlank();
        assertThat(body).doesNotContain("passwordHash").doesNotContain("refreshToken");
        String setCookie = r.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).contains("cfap_rt=").contains("HttpOnly").contains("SameSite=Strict").contains("Path=/api/v1/auth");
    }

    @Test
    void wrongPasswordAndUnknownAccountGiveTheSameGenericError() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        String a = login(u.getEmail(), "WrongPassw0rd!").getResponse().getContentAsString();
        String b = login("nobody-" + System.nanoTime() + "@example.org", "WrongPassw0rd!").getResponse().getContentAsString();
        assertThat((String) JsonPath.read(a, "$.code")).isEqualTo("INVALID_CREDENTIALS");
        assertThat((String) JsonPath.read(b, "$.code")).isEqualTo("INVALID_CREDENTIALS");
        assertThat((String) JsonPath.read(a, "$.message")).isEqualTo(JsonPath.read(b, "$.message"));
    }

    @Test
    void accountLocksAfterRepeatedFailuresEvenForCorrectPassword() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        for (int i = 0; i < 5; i++) assertThat(login(u.getEmail(), "WrongPassw0rd!").getResponse().getStatus()).isEqualTo(401);
        MvcResult r = login(u.getEmail(), PASSWORD);
        assertThat(r.getResponse().getStatus()).isEqualTo(423);
        assertThat((String) JsonPath.read(r.getResponse().getContentAsString(), "$.code")).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test
    void rateLimiterThrottlesRapidAttempts() throws Exception {
        String email = "rl-" + System.nanoTime() + "@example.org";
        int last = 0;
        for (int i = 0; i < 12; i++) last = login(email, "WrongPassw0rd!").getResponse().getStatus();
        assertThat(last).isEqualTo(429);
    }

    @Test
    void deactivatedUserCannotSignIn() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        u.setEnabled(false);
        users.save(u);
        MvcResult r = login(u.getEmail(), PASSWORD);
        assertThat(r.getResponse().getStatus()).isEqualTo(403);
        assertThat((String) JsonPath.read(r.getResponse().getContentAsString(), "$.code")).isEqualTo("ACCOUNT_DISABLED");
    }

    @Test
    void refreshRotatesTokenAndReuseOfOldTokenRevokesTheFamily() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        Cookie first = login(u.getEmail(), PASSWORD).getResponse().getCookie("cfap_rt");

        MvcResult second = mvc.perform(withRefresh(post("/api/v1/auth/refresh"), first)).andExpect(status().isOk()).andReturn();
        Cookie rotated = second.getResponse().getCookie("cfap_rt");
        assertThat(rotated.getValue()).isNotEqualTo(first.getValue());

        // replaying the already-used token is treated as theft
        mvc.perform(withRefresh(post("/api/v1/auth/refresh"), first)).andExpect(status().isUnauthorized());
        // ...which also kills the legitimately rotated token
        mvc.perform(withRefresh(post("/api/v1/auth/refresh"), rotated)).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRequiresCsrfHeaderAndCookie() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        Cookie c = login(u.getEmail(), PASSWORD).getResponse().getCookie("cfap_rt");
        mvc.perform(post("/api/v1/auth/refresh").cookie(c)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_HEADER_MISSING"));
        mvc.perform(post("/api/v1/auth/refresh").header("X-CFAP-CSRF", "1")).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheSession() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        Cookie c = login(u.getEmail(), PASSWORD).getResponse().getCookie("cfap_rt");
        mvc.perform(withRefresh(post("/api/v1/auth/logout"), c)).andExpect(status().isNoContent());
        mvc.perform(withRefresh(post("/api/v1/auth/refresh"), c)).andExpect(status().isUnauthorized());
    }

    @Test
    void forgotPasswordDoesNotRevealWhetherAccountExists() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        String known = mvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content(json("email", u.getEmail()))).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String unknown = mvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content(json("email", "ghost@example.org"))).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(known, "$.data.message")).isEqualTo(JsonPath.read(unknown, "$.data.message"));
        assertThat(resetTokens.count()).isPositive();
    }

    @Test
    void resetPasswordWorksOnceAndInvalidatesSessions() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        Cookie session = login(u.getEmail(), PASSWORD).getResponse().getCookie("cfap_rt");
        String raw = TokenService.newOpaqueToken();
        resetTokens.save(new PasswordResetToken(u.getId(), TokenService.hash(raw), Instant.now().plusSeconds(600)));

        String payload = json("token", raw, "newPassword", "NewStr0ngPass99");
        mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk());
        assertThat(login(u.getEmail(), "NewStr0ngPass99").getResponse().getStatus()).isEqualTo(200);
        assertThat(login(u.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
        mvc.perform(withRefresh(post("/api/v1/auth/refresh"), session)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));
    }

    @Test
    void expiredResetTokenAndWeakPasswordAreRejected() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        String expired = TokenService.newOpaqueToken();
        resetTokens.save(new PasswordResetToken(u.getId(), TokenService.hash(expired), Instant.now().minusSeconds(5)));
        mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(json("token", expired, "newPassword", "NewStr0ngPass99"))).andExpect(status().isBadRequest());
        String valid = TokenService.newOpaqueToken();
        resetTokens.save(new PasswordResetToken(u.getId(), TokenService.hash(valid), Instant.now().plusSeconds(600)));
        mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(json("token", valid, "newPassword", "weak"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
    }

    @Test
    void changePasswordValidatesCurrentPasswordAndPolicyThenRotatesSessions() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        String t = token(u);
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content(json("currentPassword", "WrongPassw0rd!", "newPassword", "Another1Strong")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content(json("currentPassword", PASSWORD, "newPassword", "short")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content(json("currentPassword", PASSWORD, "newPassword", "Another1Strong")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.accessToken").exists());
        assertThat(login(u.getEmail(), "Another1Strong").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void userWhoMustChangePasswordCanOnlyUseChangePasswordEndpoints() throws Exception {
        User u = createUser("SYSTEM_ADMIN", true);
        String t = token(u);
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(t))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(t))).andExpect(status().isOk());
        String fresh = JsonPath.read(mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(t))
                .contentType(MediaType.APPLICATION_JSON).content(json("currentPassword", PASSWORD, "newPassword", "Another1Strong")))
                .andReturn().getResponse().getContentAsString(), "$.data.accessToken");
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(fresh))).andExpect(status().isOk());
    }

    @Test
    void tamperedAndMissingTokensAreRejected() throws Exception {
        User u = createUser("SYSTEM_ADMIN");
        String t = token(u);
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(t + "x"))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void successfulLoginIsRecordedInHistory() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        login(u.getEmail(), "WrongPassw0rd!");
        String t = token(u);
        mvc.perform(get("/api/v1/auth/me/login-history").header("Authorization", bearer(t))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalItems").value(2));
    }
}
