package com.cfap.ministrytrack.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class JoinRequestApiTest extends IntegrationTestBase {
    private String send(String method, String path, String token, String body) throws Exception {
        var b = "POST".equals(method) ? post(path) : "PUT".equals(method) ? org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(path) : get(path);
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        var r = mvc.perform(b).andReturn().getResponse();
        return r.getStatus() + "|" + r.getContentAsString();
    }

    private static int status(String r) { return Integer.parseInt(r.substring(0, r.indexOf('|'))); }
    private static String body(String r) { return r.substring(r.indexOf('|') + 1); }

    @Test
    void aMemberAsksToJoinAndTheLeaderDecides() throws Exception {
        User leaderU = createUser("MINISTRY_LEADER"), personU = createUser("MINISTRY_MEMBER");
        String pastor = token(createUser("PASTOR")), leader = token(leaderU), person = token(personU), other = token(createUser("MINISTRY_LEADER")), stranger = token(createUser("MINISTRY_MEMBER"));
        String name = "Join-" + UUID.randomUUID();
        String mid = JsonPath.read(body(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"" + name + "\"}")), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");

        // everyone can browse the departments; the status shows only for that person
        assertThat(body(send("GET", "/api/v1/membership/departments", person, null))).contains(name);
        String made = body(send("POST", "/api/v1/membership/requests", person, "{\"ministryId\":\"" + mid + "\",\"message\":\"I sing\"}"));
        String rid = JsonPath.read(made, "$.data.id");
        assertThat(status(send("POST", "/api/v1/membership/requests", person, "{\"ministryId\":\"" + mid + "\"}"))).isEqualTo(409);
        assertThat(JsonPath.<java.util.List<String>>read(body(send("GET", "/api/v1/membership/departments", person, null)), "$.data[?(@.id=='" + mid + "')].myStatus")).containsExactly("PENDING");
        assertThat(JsonPath.<java.util.List<String>>read(body(send("GET", "/api/v1/membership/departments", stranger, null)), "$.data[?(@.id=='" + mid + "')].myStatus")).isEmpty();

        // only that department's leader (or an administrator) sees and decides it; the leader is told
        assertThat(body(send("GET", "/api/v1/membership/requests/incoming", leader, null))).contains(name).contains("I sing");
        assertThat(body(send("GET", "/api/v1/membership/requests/incoming", other, null))).doesNotContain(name);
        assertThat(body(send("GET", "/api/v1/membership/requests/incoming", person, null))).doesNotContain(name);
        assertThat(status(send("POST", "/api/v1/membership/requests/" + rid + "/decision", other, "{\"decision\":\"APPROVE\"}"))).isEqualTo(404);
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=5", leader, null))).contains("Request to join " + name);

        // declining needs a reason, then the person can ask again
        assertThat(status(send("POST", "/api/v1/membership/requests/" + rid + "/decision", leader, "{\"decision\":\"DECLINE\"}"))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/membership/requests/" + rid + "/decision", leader, "{\"decision\":\"DECLINE\",\"note\":\"Auditions are in March\"}"))).isEqualTo(200);
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=5", person, null))).contains("declined");
        assertThat(body(send("GET", "/api/v1/membership/requests/mine", person, null))).contains("DECLINED").contains("Auditions are in March");
        String again = body(send("POST", "/api/v1/membership/requests", person, "{\"ministryId\":\"" + mid + "\"}"));
        String rid2 = JsonPath.read(again, "$.data.id");

        // withdrawing is the person's own right; a stranger cannot
        assertThat(status(send("POST", "/api/v1/membership/requests/" + rid2 + "/cancel", stranger, null))).isEqualTo(404);
        assertThat(status(send("POST", "/api/v1/membership/requests/" + rid2 + "/cancel", person, null))).isEqualTo(200);
        String third = body(send("POST", "/api/v1/membership/requests", person, "{\"ministryId\":\"" + mid + "\"}"));

        // approval adds the person as a member and tells them
        assertThat(status(send("POST", "/api/v1/membership/requests/" + (String) JsonPath.read(third, "$.data.id") + "/decision", leader, "{\"decision\":\"APPROVE\"}"))).isEqualTo(200);
        assertThat(JsonPath.<java.util.List<String>>read(body(send("GET", "/api/v1/membership/departments", person, null)), "$.data[?(@.id=='" + mid + "')].myStatus")).containsExactly("MEMBER");
        assertThat(body(send("GET", "/api/v1/ministries/" + mid + "/members", leader, null))).contains(personU.getEmail());
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=10", person, null))).contains("Welcome to " + name);
        assertThat(status(send("POST", "/api/v1/membership/requests", person, "{\"ministryId\":\"" + mid + "\"}"))).isEqualTo(409);
    }
}
