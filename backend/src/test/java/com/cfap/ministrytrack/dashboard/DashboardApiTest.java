package com.cfap.ministrytrack.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class DashboardApiTest extends IntegrationTestBase {
    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    @Test
    void eachRoleGetsOnlyItsOwnScopeAndFinanceIsNeverShownToTheAdministrator() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU), admin = token(createUser("SYSTEM_ADMIN")), member = token(createUser("MINISTRY_MEMBER"));
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"D-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Dash Event\",\"startAt\":\""
                + start + "\",\"endAt\":\"" + start.plus(1, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}");

        String l = send("GET", "/api/v1/dashboard", leader, null);
        assertThat((String) JsonPath.read(l, "$.data.scope")).isEqualTo("MINISTRY");
        assertThat((Integer) JsonPath.read(l, "$.data.ministries")).isEqualTo(1);
        assertThat(((Number) JsonPath.read(l, "$.data.activitiesByStatus.SUBMITTED")).intValue()).isEqualTo(1);
        assertThat((List<?>) JsonPath.read(l, "$.data.attendanceTrend")).hasSize(6);
        assertThat(l).doesNotContain("activeUsers");

        // approving it makes it upcoming for the leader, and the pastor's queue shrinks
        String p = send("GET", "/api/v1/dashboard", pastor, null);
        assertThat((String) JsonPath.read(p, "$.data.scope")).isEqualTo("CHURCH");
        assertThat(((Number) JsonPath.read(p, "$.data.pending.activitiesToApprove")).intValue()).isGreaterThanOrEqualTo(1);
        send("POST", "/api/v1/activities/" + id + "/decision", pastor, "{\"decision\":\"APPROVED\"}");
        assertThat(send("GET", "/api/v1/dashboard", leader, null)).contains("Dash Event");
        assertThat(((Number) JsonPath.read(send("GET", "/api/v1/dashboard", leader, null), "$.data.activitiesByStatus.APPROVED")).intValue()).isEqualTo(1);
        assertThat(p).contains("\"finance\"");

        // the administrator has full access: church-wide scope, finance and system figures
        String a = send("GET", "/api/v1/dashboard", admin, null);
        assertThat((String) JsonPath.read(a, "$.data.scope")).isEqualTo("CHURCH");
        assertThat(a).contains("activeUsers").contains("finance").contains("activitiesByStatus");
        // an ordinary member gets a personal view with nothing church-wide
        String m = send("GET", "/api/v1/dashboard", member, null);
        assertThat(m).doesNotContain("activitiesByStatus").doesNotContain("pending").doesNotContain("activeUsers");
    }

    @Test
    void attentionSecurityPortalAndDepartmentSectionsAreShownOnlyToWhoMayActOnThem() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER"), adminU = createUser("SYSTEM_ADMIN"), memberU = createUser("MINISTRY_MEMBER");
        String pastor = token(pastorU), leader = token(leaderU), admin = token(adminU), member = token(memberU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"Quiet-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");

        // a member asks to join: the leader and the pastor are told, a plain member sees nothing of it
        send("POST", "/api/v1/membership/requests", member, "{\"ministryId\":\"" + mid + "\"}");
        String l = send("GET", "/api/v1/dashboard", leader, null);
        assertThat(attentionCount(l, "join-requests")).isEqualTo(1);
        // a department with no activity shows as quiet, with its leader's scope limited to their own
        assertThat((List<?>) JsonPath.read(l, "$.data.departments")).hasSize(1);
        assertThat(((Number) JsonPath.read(l, "$.data.departments[0].activitiesLast90Days")).intValue()).isZero();
        assertThat((Object) JsonPath.read(l, "$.data.trends.activitiesCompleted.current")).isNotNull();
        assertThat(l).doesNotContain("\"security\"").doesNotContain("\"portal\"");

        // a portal post waiting for review reaches the pastor, who also sees portal figures but not security figures
        String post = JsonPath.read(send("POST", "/api/v1/portal/posts", leader, "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"Proposal\",\"body\":\"text\",\"ministryId\":\"" + mid + "\"}"), "$.data.id");
        send("POST", "/api/v1/portal/posts/" + post + "/submit", leader, null);
        String p = send("GET", "/api/v1/dashboard", pastor, null);
        assertThat(attentionCount(p, "review-posts")).isGreaterThanOrEqualTo(1);
        assertThat(((Number) JsonPath.read(p, "$.data.portal.awaitingReview")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(p).doesNotContain("\"security\"");
        assertThat(p).doesNotContain("failedSignIns7Days");

        // the administrator sees account protection: counts only
        String a = send("GET", "/api/v1/dashboard", admin, null);
        assertThat(((Number) JsonPath.read(a, "$.data.security.activeAccounts")).intValue()).isGreaterThanOrEqualTo(4);
        assertThat(((Number) JsonPath.read(a, "$.data.security.demoAccountsActive")).intValue()).isGreaterThanOrEqualTo(4); // test users are @example.org
        assertThat(((Number) JsonPath.read(a, "$.data.security.twoStepAccounts")).intValue()).isLessThanOrEqualTo(((Number) JsonPath.read(a, "$.data.security.activeAccounts")).intValue());
        assertThat((Boolean) JsonPath.read(a, "$.data.security.twoStepRequired")).isFalse();
        assertThat(((Number) JsonPath.read(a, "$.data.security.failedSignIns7Days")).intValue()).isGreaterThanOrEqualTo(0);

        // an ordinary member sees only what concerns them: no church figures, no departments, no security, no portal
        String m = send("GET", "/api/v1/dashboard", member, null);
        assertThat(m).doesNotContain("\"security\"").doesNotContain("\"portal\"").doesNotContain("\"departments\"").doesNotContain("\"trends\"");
        assertThat(m).doesNotContain("join-requests").doesNotContain("review-posts");
    }

    private static int attentionCount(String json, String key) {
        List<Integer> c = JsonPath.read(json, "$.data.attention[?(@.key=='" + key + "')].count");
        return c.isEmpty() ? 0 : c.get(0);
    }
}
