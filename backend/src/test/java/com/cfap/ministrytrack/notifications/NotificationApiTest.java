package com.cfap.ministrytrack.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class NotificationApiTest extends IntegrationTestBase {
    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private int unread(String token) throws Exception { return JsonPath.read(send("GET", "/api/v1/notifications/unread-count", token, null), "$.data.count"); }

    @Test
    void workflowEventsNotifyTheRightPeopleAndEachUserOnlySeesTheirOwn() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        User memberU = createUser("MINISTRY_MEMBER");
        String pastor = token(pastorU), leader = token(leaderU), outsider = token(createUser("MINISTRY_MEMBER")), member = token(memberU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"N-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + memberU.getId() + "\",\"memberRole\":\"MEMBER\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Notify Me\",\"startAt\":\""
                + start + "\",\"endAt\":\"" + start.plus(1, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");

        int memberBefore = unread(member), pastorBefore = unread(pastor), leaderBefore = unread(leader), outsiderBefore = unread(outsider);
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        assertThat(unread(pastor)).isEqualTo(pastorBefore + 1);   // approvers are told
        assertThat(unread(leader)).isEqualTo(leaderBefore);       // never about your own action
        assertThat(unread(outsider)).isEqualTo(outsiderBefore);   // unrelated users are not

        send("POST", "/api/v1/activities/" + id + "/decision", pastor, "{\"decision\":\"APPROVED\"}");
        assertThat(unread(leader)).isEqualTo(leaderBefore + 1);
        assertThat(unread(member)).isEqualTo(memberBefore + 1);   // department members hear about the approved activity
        assertThat(unread(outsider)).isEqualTo(outsiderBefore);
        String list = send("GET", "/api/v1/notifications?unreadOnly=true", leader, null);
        assertThat((String) JsonPath.read(list, "$.data.items[0].title")).isEqualTo("Activity approved");
        String nid = JsonPath.read(list, "$.data.items[0].id");

        // someone else cannot mark it read; its owner can
        assertThat((String) JsonPath.read(send("POST", "/api/v1/notifications/" + nid + "/read", outsider, null), "$.code")).isEqualTo("NOT_FOUND");
        assertThat((Boolean) JsonPath.read(send("POST", "/api/v1/notifications/" + nid + "/read", leader, null), "$.data.read")).isTrue();
        assertThat(unread(leader)).isEqualTo(leaderBefore);
        assertThat((Integer) JsonPath.read(send("POST", "/api/v1/notifications/read-all", pastor, null), "$.data.updated")).isGreaterThanOrEqualTo(1);
        assertThat(unread(pastor)).isZero();
        assertThat(send("GET", "/api/v1/notifications", outsider, null)).doesNotContain("Notify Me");
        mvc.perform(get("/api/v1/notifications")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    }
}
