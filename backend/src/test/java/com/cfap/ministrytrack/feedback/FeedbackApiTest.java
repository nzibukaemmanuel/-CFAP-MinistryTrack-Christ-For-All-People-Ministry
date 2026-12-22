package com.cfap.ministrytrack.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

class FeedbackApiTest extends IntegrationTestBase {
    @Autowired JdbcTemplate jdbc;

    private MockHttpServletResponse call(String method, String path, String token, String body) throws Exception {
        var b = method.equals("POST") ? post(path) : get(path);
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse();
    }

    private String form(String subject, boolean anon) { return "{\"category\":\"SUGGESTION\",\"subject\":\"" + subject + "\",\"message\":\"Please add more chairs\",\"anonymous\":" + anon + "}"; }

    @Test
    void anyoneCanSendFeedbackOnlyViewersReadItAndAnonymousMessagesStoreNoSender() throws Exception {
        String member = token(createUser("MINISTRY_MEMBER")), pastor = token(createUser("PASTOR")), admin = token(createUser("SYSTEM_ADMIN")), leader = token(createUser("MINISTRY_LEADER"));
        String named = "Named-" + UUID.randomUUID(), anon = "Anon-" + UUID.randomUUID();
        assertThat(call("POST", "/api/v1/feedback", member, form(named, false)).getStatus()).isEqualTo(201);
        assertThat(call("POST", "/api/v1/feedback", leader, form(anon, true)).getStatus()).isEqualTo(201);
        assertThat(call("POST", "/api/v1/feedback", member, "{\"category\":\"NOPE\",\"subject\":\"x\",\"message\":\"y\"}").getStatus()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/feedback", member, "{\"category\":\"PRAISE\",\"subject\":\" \",\"message\":\"y\"}").getStatus()).isEqualTo(400);

        // the anonymous row has no sender in the database
        assertThat(jdbc.queryForObject("select count(*) from feedback_messages where subject = ? and user_id is null", Long.class, anon)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from feedback_messages where subject = ? and user_id is not null", Long.class, named)).isEqualTo(1L);

        // members and leaders cannot read the inbox; pastor and administrator can
        assertThat(call("GET", "/api/v1/feedback", member, null).getStatus()).isEqualTo(403);
        assertThat(call("GET", "/api/v1/feedback", leader, null).getStatus()).isEqualTo(403);
        for (String t : new String[] {pastor, admin}) {
            String list = call("GET", "/api/v1/feedback?size=100", t, null).getContentAsString();
            assertThat(list).contains(named).contains(anon);
            assertThat(JsonPath.<java.util.List<Object>>read(list, "$.data.items[?(@.subject=='" + anon + "')].from")).isEmpty();
        }
        String list = call("GET", "/api/v1/feedback?size=100", pastor, null).getContentAsString();
        String id = JsonPath.<java.util.List<String>>read(list, "$.data.items[?(@.subject=='" + named + "')].id").get(0);
        assertThat(call("POST", "/api/v1/feedback/" + id + "/review", member, null).getStatus()).isEqualTo(403);
        assertThat(call("POST", "/api/v1/feedback/" + id + "/review", pastor, null).getStatus()).isEqualTo(200);
        assertThat(call("GET", "/api/v1/feedback?status=NEW&size=100", pastor, null).getContentAsString()).doesNotContain(named);
    }
}
