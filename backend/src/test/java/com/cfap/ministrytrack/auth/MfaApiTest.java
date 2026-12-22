package com.cfap.ministrytrack.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.auth.mfa.Totp;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

class MfaApiTest extends IntegrationTestBase {
    @Autowired JdbcTemplate jdbc;

    private MockHttpServletResponse call(String method, String path, String token, String body) throws Exception {
        var b = "POST".equals(method) ? post(path) : "PUT".equals(method) ? put(path) : get(path);
        if (token != null) b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse();
    }

    private static String code(String c) { return "{\"code\":\"" + c + "\"}"; }
    private static long now() { return Totp.stepAt(Instant.now()); }

    /** Turns two-step on for the user and returns {secret, recoveryCodes...}. The confirm code is from the previous step, leaving later steps free to use. */
    private record Enrolled(String secret, List<String> recovery) { }

    private Enrolled enrol(String token) throws Exception {
        String secret = JsonPath.read(call("POST", "/api/v1/auth/mfa/setup", token, null).getContentAsString(), "$.data.secret");
        MockHttpServletResponse r = call("POST", "/api/v1/auth/mfa/confirm", token, code(Totp.code(secret, now() - 1)));
        assertThat(r.getStatus()).isEqualTo(200);
        return new Enrolled(secret, JsonPath.read(r.getContentAsString(), "$.data.codes"));
    }

    private String challenge(User u) throws Exception {
        MockHttpServletResponse r = login(u.getEmail(), PASSWORD).getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(r.getContentAsString(), "$.data.mfaRequired")).isTrue();
        assertThat(r.getContentAsString()).doesNotContain("accessToken\":\"");
        assertThat(r.getHeader("Set-Cookie")).as("no refresh cookie before the second step").isNull();
        return JsonPath.read(r.getContentAsString(), "$.data.mfaToken");
    }

    private MockHttpServletResponse verify(String challenge, String c) throws Exception {
        return call("POST", "/api/v1/auth/mfa/verify", null, "{\"mfaToken\":\"" + challenge + "\",\"code\":\"" + c + "\"}");
    }

    @Test
    void settingUpShowsAQrAndTheSecretIsOnlyStoredEncrypted() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        String token = token(u);
        assertThat((Boolean) JsonPath.read(call("GET", "/api/v1/auth/mfa", token, null).getContentAsString(), "$.data.enabled")).isFalse();
        String setup = call("POST", "/api/v1/auth/mfa/setup", token, null).getContentAsString();
        String secret = JsonPath.read(setup, "$.data.secret");
        assertThat((String) JsonPath.read(setup, "$.data.otpauthUri")).startsWith("otpauth://totp/").contains("secret=" + secret);
        assertThat((String) JsonPath.read(setup, "$.data.qrImage")).startsWith("data:image/svg+xml;base64,");
        assertThat(jdbc.queryForObject("select mfa_secret from users where id = ?", String.class, u.getId())).isNotEqualTo(secret).doesNotContain(secret);
        // a wrong code does not switch it on, and nothing is asked at sign-in yet
        assertThat(call("POST", "/api/v1/auth/mfa/confirm", token, code("000000")).getStatus()).isEqualTo(400);
        assertThat(JsonPath.<Boolean>read(login(u.getEmail(), PASSWORD).getResponse().getContentAsString(), "$.data.mfaRequired")).isFalse();
        // unauthenticated callers can do nothing here
        assertThat(call("POST", "/api/v1/auth/mfa/setup", null, null).getStatus()).isEqualTo(401);
    }

    @Test
    void signInNeedsTheCodeAndEachCodeWorksOnlyOnce() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        Enrolled e = enrol(token(u));
        assertThat(e.recovery()).hasSize(10);

        // the right password alone gives no session; a wrong code gives none either
        String ch = challenge(u);
        assertThat(verify(ch, "123456").getStatus()).isEqualTo(401);
        String good = Totp.code(e.secret(), now());
        MockHttpServletResponse ok = verify(ch, good);
        assertThat(ok.getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(ok.getContentAsString(), "$.data.accessToken")).isNotBlank();
        assertThat(ok.getHeader("Set-Cookie")).contains("cfap_rt=");
        // the challenge is spent, and the same code cannot be used again (replay)
        assertThat(verify(ch, good).getStatus()).isEqualTo(401);
        assertThat(verify(challenge(u), good).getStatus()).isEqualTo(401);
        // a code that was already accepted during setup (an earlier step) is refused too
        assertThat(verify(challenge(u), Totp.code(e.secret(), now() - 1)).getStatus()).isEqualTo(401);
        // an unknown challenge is refused
        assertThat(verify("not-a-real-challenge", Totp.code(e.secret(), now() + 1)).getStatus()).isEqualTo(401);
    }

    @Test
    void aChallengeAllowsOnlyAFewWrongGuesses() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        Enrolled e = enrol(token(u));
        String ch = challenge(u);
        for (int i = 0; i < 5; i++) assertThat(verify(ch, "11111" + i).getStatus()).isEqualTo(401);
        // even the right code no longer works on this challenge: sign in again
        MockHttpServletResponse late = verify(ch, Totp.code(e.secret(), now()));
        assertThat(late.getStatus()).isEqualTo(401);
        assertThat((String) JsonPath.read(late.getContentAsString(), "$.code")).isEqualTo("MFA_CHALLENGE_EXPIRED");
    }

    @Test
    void aRecoveryCodeSignsYouInOnceAndNewCodesReplaceTheOldOnes() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        String t = token(u);
        Enrolled e = enrol(t);
        String rc = e.recovery().get(0);
        assertThat(verify(challenge(u), rc.toLowerCase()).getStatus()).isEqualTo(200); // case and the dash do not matter
        assertThat(verify(challenge(u), rc).getStatus()).isEqualTo(401);                // used once
        assertThat((Integer) JsonPath.read(call("GET", "/api/v1/auth/mfa", t, null).getContentAsString(), "$.data.recoveryCodesLeft")).isEqualTo(9);
        // new codes need a valid code and replace all the old ones
        assertThat(call("POST", "/api/v1/auth/mfa/recovery-codes", t, code("000000")).getStatus()).isEqualTo(400);
        MockHttpServletResponse fresh = call("POST", "/api/v1/auth/mfa/recovery-codes", t, code(e.recovery().get(1)));
        assertThat(fresh.getStatus()).isEqualTo(200);
        List<String> next = JsonPath.read(fresh.getContentAsString(), "$.data.codes");
        assertThat(next).hasSize(10).doesNotContainAnyElementsOf(e.recovery());
        assertThat(verify(challenge(u), e.recovery().get(2)).getStatus()).isEqualTo(401);
        assertThat(verify(challenge(u), next.get(0)).getStatus()).isEqualTo(200);
    }

    @Test
    void turningItOffNeedsThePasswordAndACode() throws Exception {
        User u = createUser("MINISTRY_LEADER");
        String t = token(u);
        Enrolled e = enrol(t);
        String rc = e.recovery().get(0);
        assertThat(call("POST", "/api/v1/auth/mfa/disable", t, "{\"password\":\"wrong-password\",\"code\":\"" + rc + "\"}").getStatus()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/auth/mfa/disable", t, "{\"password\":\"" + PASSWORD + "\",\"code\":\"000000\"}").getStatus()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/auth/mfa/disable", t, "{\"password\":\"" + PASSWORD + "\",\"code\":\"" + rc + "\"}").getStatus()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(login(u.getEmail(), PASSWORD).getResponse().getContentAsString(), "$.data.mfaRequired")).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from mfa_recovery_codes where user_id = ?", Integer.class, u.getId())).isZero();
        assertThat(jdbc.queryForObject("select mfa_secret from users where id = ?", String.class, u.getId())).isNull();
    }

    @Test
    void anAdministratorCanResetSomeoneElsesButNotTheirOwn() throws Exception {
        User admin = createUser("SYSTEM_ADMIN"), member = createUser("MINISTRY_MEMBER");
        String adminToken = token(admin);
        enrol(token(member));
        challenge(member); // two-step is on
        assertThat(call("POST", "/api/v1/users/" + admin.getId() + "/mfa/reset", adminToken, null).getStatus()).isEqualTo(422);
        assertThat(call("POST", "/api/v1/users/" + member.getId() + "/mfa/reset", token(createUser("MINISTRY_MEMBER")), null).getStatus()).isEqualTo(403);
        assertThat(call("POST", "/api/v1/users/" + member.getId() + "/mfa/reset", adminToken, null).getStatus()).isEqualTo(204);
        assertThat(JsonPath.<Boolean>read(login(member.getEmail(), PASSWORD).getResponse().getContentAsString(), "$.data.mfaRequired")).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where action = 'MFA_RESET' and entity_id = ?", Integer.class, member.getId().toString())).isEqualTo(1);
    }

    private String settingsBody(String mfaRequired) {
        return "{\"appName\":\"CFAP MinistryTrack\",\"churchName\":\"Christ For All People Ministry\",\"churchAbbreviation\":\"CFAP\",\"primaryColor\":\"#1D3461\","
                + "\"accentColor\":\"#B8892F\",\"currency\":\"RWF\",\"mfaRequired\":" + mfaRequired + "}";
    }

    @Test
    void requiringItForEveryoneForcesSetupBeforeAnythingElse() throws Exception {
        User admin = createUser("SYSTEM_ADMIN"), other = createUser("MINISTRY_LEADER");
        String adminToken = token(admin);
        try {
            // an administrator who has not set it up cannot lock themselves out
            MockHttpServletResponse refused = call("PUT", "/api/v1/settings", adminToken, settingsBody("true"));
            assertThat(refused.getStatus()).isEqualTo(422);
            assertThat((String) JsonPath.read(refused.getContentAsString(), "$.code")).isEqualTo("ENROLL_FIRST");
            Enrolled mine = enrol(adminToken);
            assertThat(call("PUT", "/api/v1/settings", adminToken, settingsBody("true")).getStatus()).isEqualTo(200);

            // someone without it can sign in but can only reach the setup endpoints
            MockHttpServletResponse in = login(other.getEmail(), PASSWORD).getResponse();
            assertThat((Boolean) JsonPath.read(in.getContentAsString(), "$.data.mfaSetupRequired")).isTrue();
            String otherToken = JsonPath.read(in.getContentAsString(), "$.data.accessToken");
            MockHttpServletResponse blocked = call("GET", "/api/v1/ministries", otherToken, null);
            assertThat(blocked.getStatus()).isEqualTo(403);
            assertThat((String) JsonPath.read(blocked.getContentAsString(), "$.code")).isEqualTo("MFA_SETUP_REQUIRED");
            assertThat(call("GET", "/api/v1/auth/me", otherToken, null).getStatus()).isEqualTo(200);
            Enrolled theirs = enrol(otherToken);
            // the token they already hold stays restricted until the next sign-in, which now asks for the code
            assertThat(verify(challenge(other), Totp.code(theirs.secret(), now())).getStatus()).isEqualTo(200);
            // while it is required, nobody can turn their own off
            assertThat(call("POST", "/api/v1/auth/mfa/disable", adminToken, "{\"password\":\"" + PASSWORD + "\",\"code\":\"" + mine.recovery().get(0) + "\"}").getStatus()).isEqualTo(422);
        } finally {
            jdbc.update("update system_settings set setting_value = 'false' where setting_key = 'security.mfa_required'");
        }
    }
}
