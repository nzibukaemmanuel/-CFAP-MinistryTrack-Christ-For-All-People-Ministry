package com.cfap.ministrytrack.ministries;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class MinistryApiTest extends IntegrationTestBase {

    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    private String createMinistry(String token, String name, String extra) throws Exception {
        return mvc.perform(post("/api/v1/ministries").header("Authorization", bearer(token)).contentType(JSON)
                .content("{\"name\":\"" + name + "\"" + extra + "}")).andReturn().getResponse().getContentAsString();
    }

    private String newMinistry(String pastorToken) throws Exception {
        return JsonPath.read(createMinistry(pastorToken, "Min-" + UUID.randomUUID(), ""), "$.data.id");
    }

    private void setLeader(String token, String ministryId, User leader) throws Exception {
        mvc.perform(put("/api/v1/ministries/" + ministryId + "/leader").header("Authorization", bearer(token)).contentType(JSON)
                .content("{\"leaderId\":\"" + leader.getId() + "\"}")).andExpect(status().isOk());
    }

    private void addMember(String token, String ministryId, User u, String role) throws Exception {
        mvc.perform(post("/api/v1/ministries/" + ministryId + "/members").header("Authorization", bearer(token)).contentType(JSON)
                .content("{\"userId\":\"" + u.getId() + "\",\"memberRole\":\"" + role + "\"}")).andExpect(status().isCreated());
    }

    @Test
    void pastorCreatesMinistryAndNamesAreUniqueIgnoringCase() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String name = "Choir-" + UUID.randomUUID();
        String body = createMinistry(pastor, name, ",\"purpose\":\"Lead worship\",\"establishedOn\":\"2020-01-05\"");
        assertThat((String) JsonPath.read(body, "$.data.status")).isEqualTo("ACTIVE");
        assertThat((String) JsonPath.read(body, "$.data.purpose")).isEqualTo("Lead worship");
        assertThat((String) JsonPath.read(createMinistry(pastor, name.toUpperCase(), ""), "$.code")).isEqualTo("MINISTRY_NAME_IN_USE");
        assertThat((String) JsonPath.read(createMinistry(pastor, "  ", ""), "$.code")).isEqualTo("VALIDATION_FAILED");
        assertThat((String) JsonPath.read(createMinistry(pastor, "Future-" + UUID.randomUUID(), ",\"establishedOn\":\"2999-01-01\""), "$.code")).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void onlyUsersWithMinistryManageCanCreateOrDeactivate() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        for (String role : new String[] {"MINISTRY_LEADER", "ACTIVITY_COORDINATOR", "MINISTRY_MEMBER"}) {
            String t = token(createUser(role));
            assertThat((String) JsonPath.read(createMinistry(t, "X-" + UUID.randomUUID(), ""), "$.code")).isEqualTo("ACCESS_DENIED");
            mvc.perform(patch("/api/v1/ministries/" + id + "/status").header("Authorization", bearer(t)).contentType(JSON)
                    .content("{\"active\":false}")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/ministries")).andExpect(status().isUnauthorized());
    }

    @Test
    void seededSampleMinistriesAreVisibleToChurchLeadershipAndAdmins() throws Exception {
        for (String role : new String[] {"PASTOR", "SYSTEM_ADMIN"}) {
            mvc.perform(get("/api/v1/ministries?size=100").header("Authorization", bearer(token(createUser(role)))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(12)));
        }
    }

    @Test
    void membersOnlySeeTheirOwnMinistriesAndOthersAreHidden() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String mine = newMinistry(pastor), other = newMinistry(pastor);
        User leader = createUser("MINISTRY_LEADER");
        setLeader(pastor, mine, leader);
        User member = createUser("MINISTRY_MEMBER");
        addMember(token(leader), mine, member, "MEMBER");

        String t = token(member);
        mvc.perform(get("/api/v1/ministries").header("Authorization", bearer(t)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalItems").value(1)).andExpect(jsonPath("$.data.items[0].id").value(mine));
        mvc.perform(get("/api/v1/ministries/" + other).header("Authorization", bearer(t))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/ministries/" + other + "/members").header("Authorization", bearer(t))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/ministries/" + mine).header("Authorization", bearer(t)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canManage").value(false)).andExpect(jsonPath("$.data.canManageMembers").value(false));
    }

    @Test
    void leaderAssignmentRequiresLeaderRoleAndReplacesThePreviousLeader() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        User notLeader = createUser("MINISTRY_MEMBER");
        mvc.perform(put("/api/v1/ministries/" + id + "/leader").header("Authorization", bearer(pastor)).contentType(JSON)
                .content("{\"leaderId\":\"" + notLeader.getId() + "\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LEADER_ROLE_REQUIRED"));

        User first = createUser("MINISTRY_LEADER"), second = createUser("MINISTRY_LEADER");
        setLeader(pastor, id, first);
        setLeader(pastor, id, second);
        mvc.perform(get("/api/v1/ministries/" + id).header("Authorization", bearer(pastor)))
                .andExpect(jsonPath("$.data.leader.id").value(second.getId().toString())).andExpect(jsonPath("$.data.memberCount").value(2));
        // the previous leader stays a plain member but loses management rights
        mvc.perform(post("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(token(first))).contentType(JSON)
                .content("{\"userId\":\"" + createUser("MINISTRY_MEMBER").getId() + "\"}")).andExpect(status().isForbidden());
    }

    @Test
    void leaderManagesOwnMinistryButNotOthers() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String mine = newMinistry(pastor), other = newMinistry(pastor);
        User leader = createUser("MINISTRY_LEADER");
        setLeader(pastor, mine, leader);
        String lt = token(leader);
        User m = createUser("MINISTRY_MEMBER");

        addMember(lt, mine, m, "COORDINATOR");
        mvc.perform(post("/api/v1/ministries/" + mine + "/members").header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"userId\":\"" + m.getId() + "\"}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));
        mvc.perform(post("/api/v1/ministries/" + other + "/members").header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"userId\":\"" + m.getId() + "\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/ministries/" + mine + "/members").header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"userId\":\"" + createUser("MINISTRY_MEMBER").getId() + "\",\"memberRole\":\"LEADER\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("USE_LEADER_ASSIGNMENT"));

        mvc.perform(patch("/api/v1/ministries/" + mine + "/profile").header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"description\":\"New description\",\"purpose\":\"New purpose\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.description").value("New description"));
        mvc.perform(patch("/api/v1/ministries/" + other + "/profile").header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"description\":\"hijack\"}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/ministries/" + mine).header("Authorization", bearer(lt)).contentType(JSON)
                .content("{\"name\":\"Renamed\"}")).andExpect(status().isForbidden());
    }

    @Test
    void plainMembersCannotManageMembersOrSeeContactDetails() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        User leader = createUser("MINISTRY_LEADER");
        setLeader(pastor, id, leader);
        User a = createUser("MINISTRY_MEMBER"), b = createUser("MINISTRY_MEMBER");
        addMember(token(leader), id, a, "MEMBER");
        addMember(token(leader), id, b, "MEMBER");

        String asMember = mvc.perform(get("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(token(a))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(asMember).doesNotContain(b.getEmail()).doesNotContain("\"email\"").doesNotContain("\"phone\"");
        mvc.perform(post("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(token(a))).contentType(JSON)
                .content("{\"userId\":\"" + createUser("MINISTRY_MEMBER").getId() + "\"}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/ministries/" + id + "/members/" + b.getId()).header("Authorization", bearer(token(a)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/ministries/" + id + "/member-candidates").header("Authorization", bearer(token(a)))).andExpect(status().isForbidden());

        String asLeader = mvc.perform(get("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(token(leader))))
                .andReturn().getResponse().getContentAsString();
        assertThat(asLeader).contains(b.getEmail());
    }

    @Test
    void removingAMemberKeepsHistoryAndRejoiningReactivatesIt() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        User leader = createUser("MINISTRY_LEADER");
        setLeader(pastor, id, leader);
        String lt = token(leader);
        User m = createUser("MINISTRY_MEMBER");
        addMember(lt, id, m, "MEMBER");

        mvc.perform(delete("/api/v1/ministries/" + id + "/members/" + leader.getId()).header("Authorization", bearer(lt)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CANNOT_REMOVE_LEADER"));
        mvc.perform(delete("/api/v1/ministries/" + id + "/members/" + m.getId()).header("Authorization", bearer(lt))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(lt)))
                .andExpect(jsonPath("$.data.totalItems").value(1));
        mvc.perform(get("/api/v1/ministries/" + id + "/members?includeFormer=true").header("Authorization", bearer(lt)))
                .andExpect(jsonPath("$.data.totalItems").value(2));
        // a former member no longer sees the ministry
        mvc.perform(get("/api/v1/ministries/" + id).header("Authorization", bearer(token(m)))).andExpect(status().isNotFound());
        addMember(lt, id, m, "COORDINATOR");
        mvc.perform(get("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(lt))).andExpect(jsonPath("$.data.totalItems").value(2));
    }

    @Test
    void deactivatedMinistryKeepsHistoryButRejectsNewMembers() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        User leader = createUser("MINISTRY_LEADER");
        setLeader(pastor, id, leader);
        mvc.perform(patch("/api/v1/ministries/" + id + "/status").header("Authorization", bearer(pastor)).contentType(JSON).content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("INACTIVE"));
        mvc.perform(post("/api/v1/ministries/" + id + "/members").header("Authorization", bearer(pastor)).contentType(JSON)
                .content("{\"userId\":\"" + createUser("MINISTRY_MEMBER").getId() + "\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("MINISTRY_INACTIVE"));
        mvc.perform(get("/api/v1/ministries/" + id).header("Authorization", bearer(token(leader)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberCount").value(1));
        mvc.perform(get("/api/v1/ministries?status=INACTIVE&q=" + "Min-").header("Authorization", bearer(pastor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].status").value("INACTIVE"));
        mvc.perform(get("/api/v1/ministries?status=BOGUS").header("Authorization", bearer(pastor)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_STATUS"));
    }

    private String fetch(String path, String token) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path).header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void candidatesExcludeCurrentMembersAndDeactivatedUsers() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        User member = createUser("MINISTRY_MEMBER"), free = createUser("MINISTRY_MEMBER"), off = createUser("MINISTRY_MEMBER");
        off.setEnabled(false);
        users.save(off);
        addMember(pastor, id, member, "MEMBER");
        // search by exact email: the shared test database holds many users and results are capped
        String base = "/api/v1/ministries/" + id + "/member-candidates?q=";
        assertThat(fetch(base + free.getEmail(), pastor)).contains(free.getEmail());
        assertThat(fetch(base + member.getEmail(), pastor)).doesNotContain(member.getEmail());
        assertThat(fetch(base + off.getEmail(), pastor)).doesNotContain(off.getEmail());
    }

    @Test
    void leaderCandidatesListOnlyActiveLeadersAndNeedManagePermission() throws Exception {
        User leader = createUser("MINISTRY_LEADER");
        User off = createUser("MINISTRY_LEADER");
        off.setEnabled(false);
        users.save(off);
        createUser("MINISTRY_MEMBER");
        String pastor = token(createUser("PASTOR"));
        assertThat(fetch("/api/v1/ministries/leader-candidates?q=" + leader.getEmail(), pastor)).contains(leader.getId().toString());
        assertThat(fetch("/api/v1/ministries/leader-candidates?q=" + off.getEmail(), pastor)).doesNotContain(off.getId().toString());
        mvc.perform(get("/api/v1/ministries/leader-candidates").header("Authorization", bearer(token(createUser("MINISTRY_LEADER"))))).andExpect(status().isForbidden());
    }

    @Test
    void ministryChangesAreAudited() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String id = newMinistry(pastor);
        String admin = token(createUser("SYSTEM_ADMIN"));
        mvc.perform(get("/api/v1/audit-logs?action=MINISTRY_CREATED&size=100").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[?(@.entityId=='" + id + "')]").isNotEmpty());
    }

    @Test
    void categoriesAreReadableByAllAndEditableOnlyWithSettingsPermission() throws Exception {
        mvc.perform(get("/api/v1/ministry-categories").header("Authorization", bearer(token(createUser("MINISTRY_MEMBER")))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(4)));
        String name = "Cat-" + UUID.randomUUID();
        mvc.perform(post("/api/v1/ministry-categories").header("Authorization", bearer(token(createUser("PASTOR")))).contentType(JSON)
                .content("{\"name\":\"" + name + "\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/ministry-categories").header("Authorization", bearer(token(createUser("SYSTEM_ADMIN")))).contentType(JSON)
                .content("{\"name\":\"" + name + "\"}")).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/ministry-categories").header("Authorization", bearer(token(createUser("SYSTEM_ADMIN")))).contentType(JSON)
                .content("{\"name\":\"" + name.toUpperCase() + "\"}")).andExpect(status().isConflict());
    }
}
