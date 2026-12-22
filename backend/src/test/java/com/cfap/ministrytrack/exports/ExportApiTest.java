package com.cfap.ministrytrack.exports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

class ExportApiTest extends IntegrationTestBase {
    private MockHttpServletResponse call(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse();
    }

    private String json(String method, String path, String token, String body) throws Exception { return call(method, path, token, body).getContentAsString(); }

    @Test
    void exportsRespectPermissionsAndMinistryScopeAndAreAudited() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU), admin = token(createUser("SYSTEM_ADMIN")), member = token(createUser("MINISTRY_MEMBER"));
        String otherLeader = token(createUser("MINISTRY_LEADER"));
        String name = "X-" + UUID.randomUUID();
        String mid = JsonPath.read(json("POST", "/api/v1/ministries", pastor, "{\"name\":\"" + name + "\"}"), "$.data.id");
        json("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");

        // ordinary members have no export permission; the administrator has everything
        assertThat(call("GET", "/api/v1/exports/activities", admin, null).getStatus()).isEqualTo(200);
        for (String t : new String[] {member}) assertThat(call("GET", "/api/v1/exports/activities", t, null).getStatus()).isEqualTo(403);
        // reports and objectives export through the same permission gate
        for (String d : new String[] {"reports", "objectives"}) {
            assertThat(call("GET", "/api/v1/exports/" + d + "?format=csv", pastor, null).getStatus()).isEqualTo(200);
            assertThat(call("GET", "/api/v1/exports/" + d + "?format=csv", admin, null).getStatus()).isEqualTo(200);
        }
        // leaders export their own ministry's finance as CSV, with download headers
        MockHttpServletResponse r = call("GET", "/api/v1/exports/finance?format=csv&ministryId=" + mid, leader, null);
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader("Content-Disposition")).contains("attachment").contains(".csv");
        assertThat(r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("TOTAL").contains("Activity,Status,Approved");
        // ...but not another ministry's
        assertThat(call("GET", "/api/v1/exports/finance?format=csv&ministryId=" + mid, otherLeader, null).getStatus()).isEqualTo(403);
        // formats and datasets are validated
        assertThat(call("GET", "/api/v1/exports/finance?format=exe&ministryId=" + mid, leader, null).getStatus()).isEqualTo(400);
        assertThat(call("GET", "/api/v1/exports/finance?format=csv", leader, null).getStatus()).isEqualTo(400);
        assertThat(call("GET", "/api/v1/exports/secrets", leader, null).getStatus()).isEqualTo(404);
        // binary formats
        MockHttpServletResponse x = call("GET", "/api/v1/exports/participation?format=xlsx&ministryId=" + mid, pastor, null);
        assertThat(x.getContentType()).contains("spreadsheetml");
        assertThat(x.getContentAsByteArray()[0]).isEqualTo((byte) 'P'); // zip container
        assertThat(new String(call("GET", "/api/v1/exports/activities?format=pdf&ministryId=" + mid, pastor, null).getContentAsByteArray(), 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
        // the export was recorded in the audit log
        String audit = json("GET", "/api/v1/audit-logs?size=50", token(createUser("SYSTEM_ADMIN")), null);
        assertThat(audit).contains("DATA_EXPORTED");
    }
}
