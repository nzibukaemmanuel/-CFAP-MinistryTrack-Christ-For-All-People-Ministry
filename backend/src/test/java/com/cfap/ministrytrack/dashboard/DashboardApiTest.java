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

        // the administrator sees system figures only: no activity analytics, no finance
        String a = send("GET", "/api/v1/dashboard", admin, null);
        assertThat((String) JsonPath.read(a, "$.data.scope")).isEqualTo("PERSONAL");
        assertThat(a).contains("activeUsers").doesNotContain("finance\":{").doesNotContain("activitiesByStatus");
        // an ordinary member gets a personal view with nothing church-wide
        String m = send("GET", "/api/v1/dashboard", member, null);
        assertThat(m).doesNotContain("activitiesByStatus").doesNotContain("pending").doesNotContain("activeUsers");
    }
}
