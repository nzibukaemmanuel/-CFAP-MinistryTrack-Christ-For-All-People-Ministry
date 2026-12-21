package com.cfap.ministrytrack.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class UserApiTest extends IntegrationTestBase {

    private String create(String adminToken, String email, String roles) throws Exception {
        return mvc.perform(post("/api/v1/users").header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"firstName\":\"Ada\",\"lastName\":\"Lovelace\",\"roles\":[" + roles + "]}"))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void onlyAdministratorsCanListUsers() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray());
        for (String role : new String[] {"PASTOR", "MINISTRY_LEADER", "ACTIVITY_COORDINATOR", "MINISTRY_MEMBER"}) {
            mvc.perform(get("/api/v1/users").header("Authorization", bearer(token(createUser(role)))))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        mvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCreatesUserWithTemporaryPasswordThatMustBeChanged() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        String email = "new-" + UUID.randomUUID() + "@Example.org";
        String body = create(admin, email, "\"MINISTRY_LEADER\"");
        String temp = JsonPath.read(body, "$.data.temporaryPassword");
        assertThat((String) JsonPath.read(body, "$.data.user.email")).isEqualTo(email.toLowerCase());
        assertThat((Boolean) JsonPath.read(body, "$.data.user.mustChangePassword")).isTrue();
        assertThat(body).doesNotContain("passwordHash");

        String login = login(email, temp).getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(login, "$.data.user.mustChangePassword")).isTrue();
        assertThat(JsonPath.<java.util.List<String>>read(login, "$.data.user.permissions")).contains("ACTIVITY_PLAN").doesNotContain("USER_MANAGE");
    }

    @Test
    void createRejectsDuplicateInvalidAndUnknownRoleInput() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        String email = "dup-" + UUID.randomUUID() + "@example.org";
        create(admin, email, "\"MINISTRY_MEMBER\"");
        assertThat((String) JsonPath.read(create(admin, email.toUpperCase(), "\"MINISTRY_MEMBER\""), "$.code")).isEqualTo("EMAIL_IN_USE");
        assertThat((String) JsonPath.read(create(admin, "x-" + UUID.randomUUID() + "@example.org", "\"NOPE\""), "$.code")).isEqualTo("UNKNOWN_ROLE");
        assertThat((String) JsonPath.read(create(admin, "not-an-email", "\"MINISTRY_MEMBER\""), "$.code")).isEqualTo("VALIDATION_FAILED");
        assertThat((String) JsonPath.read(create(admin, "y-" + UUID.randomUUID() + "@example.org", ""), "$.code")).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void deactivatingAUserBlocksSignInAndRevokesSessions() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        User target = createUser("MINISTRY_MEMBER");
        var cookie = login(target.getEmail(), PASSWORD).getResponse().getCookie("cfap_rt");
        mvc.perform(patch("/api/v1/users/" + target.getId() + "/status").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
        assertThat(login(target.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(403);
        mvc.perform(withRefresh(post("/api/v1/auth/refresh"), cookie)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/users/" + target.getId() + "/status").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isOk());
        assertThat(login(target.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void aDeactivatedUsersExistingAccessTokenStopsWorkingImmediately() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        User target = createUser("MINISTRY_MEMBER");
        String targetToken = token(target);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(targetToken))).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/users/" + target.getId() + "/status").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(targetToken))).andExpect(status().isUnauthorized());
    }

    @Test
    void administratorCannotDeactivateOrDemoteThemselves() throws Exception {
        User adminUser = createUser("SYSTEM_ADMIN");
        String admin = token(adminUser);
        mvc.perform(patch("/api/v1/users/" + adminUser.getId() + "/status").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CANNOT_DEACTIVATE_SELF"));
        mvc.perform(put("/api/v1/users/" + adminUser.getId() + "/roles").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"MINISTRY_MEMBER\"]}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void roleChangesTakeEffectAtNextSignInAndAreAudited() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        User target = createUser("MINISTRY_MEMBER");
        mvc.perform(put("/api/v1/users/" + target.getId() + "/roles").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"ACTIVITY_COORDINATOR\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roles[0]").value("ACTIVITY_COORDINATOR"));
        mvc.perform(get("/api/v1/audit-logs?action=USER_ROLES_CHANGED").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].entityId").value(target.getId().toString()));
    }

    @Test
    void auditLogsAreRestrictedToAuditViewers() throws Exception {
        mvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(token(createUser("PASTOR")))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(token(createUser("SYSTEM_ADMIN")))))
                .andExpect(status().isOk());
    }

    @Test
    void searchAndFilterUsers() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN"));
        String marker = "zq" + System.nanoTime();
        create(admin, marker + "@example.org", "\"PASTOR\"");
        mvc.perform(get("/api/v1/users?q=" + marker).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.totalItems").value(1));
        mvc.perform(get("/api/v1/users?q=" + marker + "&role=MINISTRY_MEMBER").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.data.totalItems").value(0));
    }

    @Test
    void usersCanUpdateOwnProfileButNotRoles() throws Exception {
        User u = createUser("MINISTRY_MEMBER");
        String t = token(u);
        mvc.perform(put("/api/v1/auth/me").header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"New\",\"lastName\":\"Name\",\"phone\":\"0788000000\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.firstName").value("New"));
        mvc.perform(put("/api/v1/users/" + u.getId() + "/roles").header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":[\"SYSTEM_ADMIN\"]}")).andExpect(status().isForbidden());
    }
}
