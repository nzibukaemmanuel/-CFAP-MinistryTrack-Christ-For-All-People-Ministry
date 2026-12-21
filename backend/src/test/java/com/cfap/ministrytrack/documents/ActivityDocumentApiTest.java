package com.cfap.ministrytrack.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

class ActivityDocumentApiTest extends IntegrationTestBase {
    private MockHttpServletResponse call(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse();
    }

    private String json(String method, String path, String token, String body) throws Exception { return call(method, path, token, body).getContentAsString(); }

    private int upload(String activity, String token, String name, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/v1/activities/" + activity + "/documents").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                .header("Authorization", bearer(token))).andReturn().getResponse().getStatus();
    }

    @Test
    void documentsAreValidatedScopedDownloadableAndRemovedWithAReason() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU), member = token(createUser("MINISTRY_MEMBER")), otherLeader = token(createUser("MINISTRY_LEADER"));
        String mid = JsonPath.read(json("POST", "/api/v1/ministries", pastor, "{\"name\":\"D-" + UUID.randomUUID() + "\"}"), "$.data.id");
        json("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(json("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS);
        String id = JsonPath.read(json("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Docs\",\"startAt\":\""
                + start + "\",\"endAt\":\"" + start.plus(1, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");

        byte[] pdf = "%PDF-1.4 test document".getBytes();
        assertThat(upload(id, leader, "../../evil/plan.pdf", pdf)).isEqualTo(201);
        assertThat(upload(id, leader, "script.exe", pdf)).as("type not allowed").isEqualTo(415);
        assertThat(upload(id, leader, "fake.pdf", "MZ-not-a-pdf".getBytes())).as("content must match the extension").isEqualTo(415);
        assertThat(upload(id, otherLeader, "x.pdf", pdf)).as("other ministry cannot see the activity").isEqualTo(404);
        assertThat(upload(id, member, "x.pdf", pdf)).as("a draft is hidden from members").isEqualTo(404);

        String list = json("GET", "/api/v1/activities/" + id + "/documents", leader, null);
        assertThat((String) JsonPath.read(list, "$.data[0].fileName")).as("path segments are stripped").isEqualTo("plan.pdf");
        String docId = JsonPath.read(list, "$.data[0].id");

        MockHttpServletResponse dl = call("GET", "/api/v1/activities/" + id + "/documents/" + docId + "/download", leader, null);
        assertThat(dl.getStatus()).isEqualTo(200);
        assertThat(dl.getContentAsByteArray()).isEqualTo(pdf);
        assertThat(dl.getHeader("Content-Disposition")).contains("attachment");
        assertThat(call("GET", "/api/v1/activities/" + id + "/documents/" + docId + "/download", otherLeader, null).getStatus()).isEqualTo(404);

        assertThat(call("POST", "/api/v1/activities/" + id + "/documents/" + docId + "/remove", leader, "{\"reason\":\"\"}").getStatus()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/activities/" + id + "/documents/" + docId + "/remove", leader, "{\"reason\":\"Wrong file\"}").getStatus()).isEqualTo(200);
        assertThat((Integer) JsonPath.read(json("GET", "/api/v1/activities/" + id + "/documents", leader, null), "$.data.length()")).isZero();
        assertThat(call("GET", "/api/v1/activities/" + id + "/documents/" + docId + "/download", leader, null).getStatus()).isEqualTo(404);
    }
}
