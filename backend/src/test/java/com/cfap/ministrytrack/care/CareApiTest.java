package com.cfap.ministrytrack.care;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class CareApiTest extends IntegrationTestBase {
    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        if (token != null) b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        var r = mvc.perform(b).andReturn().getResponse();
        return r.getStatus() + "|" + r.getContentAsString();
    }

    private static int status(String r) { return Integer.parseInt(r.substring(0, r.indexOf('|'))); }
    private static String body(String r) { return r.substring(r.indexOf('|') + 1); }

    @Test
    void careItemsHaveAnOwnerAndDueDateAreOnlyForThePastoralTeamAndKeepTheirHistory() throws Exception {
        User pastorUser = createUser("PASTOR"), adminUser = createUser("SYSTEM_ADMIN");
        String pastor = token(pastorUser), admin = token(adminUser), leader = token(createUser("MINISTRY_LEADER")), member = token(createUser("MINISTRY_MEMBER"));
        String name = "Visitor " + UUID.randomUUID();
        String form = "{\"kind\":\"VISITOR_FOLLOWUP\",\"personName\":\"" + name + "\",\"contact\":\"0788000000\",\"summary\":\"Came on Sunday\",\"ownerId\":\"%s\",\"dueOn\":\"%s\"}";

        // nobody outside the care team can read or write anything
        for (String t : new String[] {leader, member}) {
            assertThat(status(send("GET", "/api/v1/care", t, null))).isEqualTo(403);
            assertThat(status(send("POST", "/api/v1/care", t, form.formatted(pastorUser.getId(), LocalDate.now())))).isEqualTo(403);
        }
        assertThat(status(send("GET", "/api/v1/care", null, null))).isEqualTo(401);

        // the owner must be on the care team (a department leader is not)
        UUID leaderId = createUser("MINISTRY_LEADER").getId();
        assertThat(status(send("POST", "/api/v1/care", admin, form.formatted(leaderId, LocalDate.now())))).isEqualTo(422);
        assertThat(body(send("GET", "/api/v1/care/owners", admin, null))).contains(pastorUser.getId().toString()).doesNotContain(leaderId.toString());

        String created = send("POST", "/api/v1/care", admin, form.formatted(pastorUser.getId(), LocalDate.now().minusDays(2)));
        assertThat(status(created)).isEqualTo(201);
        String id = JsonPath.read(body(created), "$.data.id");
        assertThat((Boolean) JsonPath.read(body(created), "$.data.overdue")).isTrue();

        // the owner sees it under "mine" and "overdue"; the notification does not name the person
        assertThat(body(send("GET", "/api/v1/care?view=mine", pastor, null))).contains(name);
        assertThat(body(send("GET", "/api/v1/care?view=overdue", pastor, null))).contains(name);
        assertThat(body(send("GET", "/api/v1/care?view=mine", admin, null))).doesNotContain(name);
        String notes = body(send("GET", "/api/v1/notifications?size=50", pastor, null));
        assertThat(notes).contains("assigned to you").doesNotContain(name);

        // notes are added, and reassigning and moving the date are allowed while open
        assertThat(status(send("POST", "/api/v1/care/" + id + "/notes", pastor, "{\"note\":\"Called, will visit Friday\"}"))).isEqualTo(201);
        assertThat(status(send("POST", "/api/v1/care/" + id + "/notes", pastor, "{\"note\":\"\"}"))).isEqualTo(400);
        assertThat(status(send("PUT", "/api/v1/care/" + id, admin, form.formatted(adminUser.getId(), LocalDate.now().plusDays(3))))).isEqualTo(200);
        String detail = body(send("GET", "/api/v1/care/" + id, admin, null));
        assertThat(detail).contains("Called, will visit Friday");
        assertThat((Boolean) JsonPath.read(detail, "$.data.overdue")).isFalse();
        assertThat(body(send("GET", "/api/v1/care?view=mine", admin, null))).contains(name);

        // closing needs an outcome; a closed item is kept, cannot be edited, and can be reopened with the history intact
        assertThat(status(send("POST", "/api/v1/care/" + id + "/close", admin, "{\"status\":\"DONE\",\"outcome\":\"\"}"))).isEqualTo(400);
        assertThat(status(send("POST", "/api/v1/care/" + id + "/close", admin, "{\"status\":\"DONE\",\"outcome\":\"Visited, joining a department\"}"))).isEqualTo(200);
        assertThat(status(send("POST", "/api/v1/care/" + id + "/close", admin, "{\"status\":\"DONE\",\"outcome\":\"again\"}"))).isEqualTo(422);
        assertThat(status(send("PUT", "/api/v1/care/" + id, admin, form.formatted(adminUser.getId(), LocalDate.now())))).isEqualTo(422);
        assertThat(body(send("GET", "/api/v1/care?view=closed", admin, null))).contains(name);
        assertThat(body(send("GET", "/api/v1/care?view=open", admin, null))).doesNotContain(name);
        assertThat(status(send("POST", "/api/v1/care/" + id + "/reopen", admin, null))).isEqualTo(200);
        String again = body(send("GET", "/api/v1/care/" + id, admin, null));
        assertThat(again).contains("Called, will visit Friday").contains("Visited, joining a department");
        assertThat(status(send("GET", "/api/v1/care?view=nonsense", admin, null))).isEqualTo(400);
    }
}
