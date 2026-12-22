package com.cfap.ministrytrack.outreach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class OutreachApiTest extends IntegrationTestBase {
    private record Ctx(String pastor, String leader, String admin, String member, String ministryId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }

    private Ctx ctx() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER"), memberU = createUser("MINISTRY_MEMBER");
        String pastor = token(pastorU), leader = token(leaderU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"O-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + memberU.getId() + "\",\"memberRole\":\"MEMBER\"}");
        return new Ctx(pastor, leader, token(createUser("SYSTEM_ADMIN")), token(memberU), mid);
    }

    private String body(String type, String indicator, Integer qty, String narrative, boolean confidential) {
        LocalDate end = LocalDate.now().minusDays(1);
        return "{\"type\":\"" + type + "\",\"indicator\":\"" + indicator + "\",\"periodStart\":\"" + end.minusDays(6) + "\",\"periodEnd\":\"" + end + "\""
                + (qty == null ? "" : ",\"quantity\":" + qty) + (narrative == null ? "" : ",\"narrative\":\"" + narrative + "\"") + ",\"confidential\":" + confidential + "}";
    }

    private String submit(Ctx c, String json) throws Exception { return send("POST", "/api/v1/ministries/" + c.ministryId + "/outreach", c.leader, json); }

    @Test
    void leaderRecordsAggregateIndicatorsAndTotalsExcludeVoidedRecords() throws Exception {
        Ctx c = ctx();
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/outreach/indicators", c.member, null), "$.data")).hasSizeGreaterThan(5);
        assertThat(code(submit(c, body("OUTREACH", "NOPE", 5, null, false)))).isEqualTo("UNKNOWN_INDICATOR");
        assertThat(code(submit(c, body("OUTREACH", "BAPTISMS", 5, null, false)))).isEqualTo("INDICATOR_TYPE_MISMATCH");
        assertThat(code(submit(c, body("OUTREACH", "PEOPLE_REACHED", null, null, false)))).isEqualTo("CONTENT_REQUIRED");
        assertThat(code(submit(c, body("OUTREACH", "PEOPLE_REACHED", -3, null, false)))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(submit(c, body("OUTREACH", "PEOPLE_REACHED", 5, null, true)))).isEqualTo("NARRATIVE_REQUIRED");
        String future = "{\"type\":\"OUTREACH\",\"indicator\":\"PEOPLE_REACHED\",\"periodStart\":\"" + LocalDate.now() + "\",\"periodEnd\":\"" + LocalDate.now().plusDays(3) + "\",\"quantity\":1}";
        assertThat(code(submit(c, future))).isEqualTo("PERIOD_IN_FUTURE");

        submit(c, body("OUTREACH", "PEOPLE_REACHED", 100, null, false));
        String second = submit(c, body("OUTREACH", "PEOPLE_REACHED", 50, null, false));
        submit(c, body("SPIRITUAL_DEVELOPMENT", "BAPTISMS", 4, null, false));
        String sum = send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach/summary", c.leader, null);
        assertThat(sum).contains("\"quantity\":150");
        String id = JsonPath.read(second, "$.data.id");
        send("POST", "/api/v1/outreach/" + id + "/void", c.leader, "{\"reason\":\"Entered twice\"}");
        assertThat(code(send("POST", "/api/v1/outreach/" + id + "/void", c.leader, "{\"reason\":\"again\"}"))).isEqualTo("ALREADY_VOIDED");
        assertThat(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach/summary", c.leader, null)).contains("\"quantity\":100").doesNotContain("\"quantity\":150");
        assertThat((Integer) JsonPath.read(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", c.leader, null), "$.data.totalItems")).isEqualTo(3);
        // church leadership sees ministry totals across ministries
        assertThat(send("GET", "/api/v1/outreach/summary", c.pastor, null)).contains(c.ministryId);
    }

    @Test
    void membersAndOtherLeadersHaveNoAccessButTheAdministratorDoes() throws Exception {
        Ctx c = ctx();
        submit(c, body("OUTREACH", "TESTIMONIES", 2, null, false));
        String other = token(createUser("MINISTRY_LEADER"));
        assertThat(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", c.admin, null)).contains("TESTIMONIES");
        for (String t : new String[] {c.member, other}) {
            assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", t, null))).isEqualTo("ACCESS_DENIED");
            assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach/summary", t, null))).isEqualTo("ACCESS_DENIED");
            assertThat(code(send("GET", "/api/v1/outreach/summary", t, null))).isEqualTo("ACCESS_DENIED");
        }
        // only the ministry's own leader submits; the pastor reviews but does not author
        assertThat(code(send("POST", "/api/v1/ministries/" + c.ministryId + "/outreach", other, body("OUTREACH", "TESTIMONIES", 1, null, false)))).isEqualTo("NOT_FOUND");
        assertThat(code(send("POST", "/api/v1/ministries/" + c.ministryId + "/outreach", c.pastor, body("OUTREACH", "TESTIMONIES", 1, null, false)))).isEqualTo("ACCESS_DENIED");
        assertThat(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", c.pastor, null)).contains("TESTIMONIES");
    }

    @Test
    void confidentialNarrativesStayHiddenFromEveryoneButTheirAuthorAndChurchLeadership() throws Exception {
        Ctx c = ctx();
        String made = submit(c, body("SPIRITUAL_DEVELOPMENT", "DISCIPLESHIP_GROUPS", 3, "Sensitive context", true));
        assertThat(made).contains("\"success\":true");
        assertThat(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", c.leader, null)).contains("Sensitive context");
        assertThat(send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", c.pastor, null)).contains("Sensitive context");
        // a successor leader who did not write it only sees that a narrative exists
        User newLeader = createUser("MINISTRY_LEADER");
        send("PUT", "/api/v1/ministries/" + c.ministryId + "/leader", c.pastor, "{\"leaderId\":\"" + newLeader.getId() + "\"}");
        String view = send("GET", "/api/v1/ministries/" + c.ministryId + "/outreach", token(newLeader), null);
        assertThat(view).doesNotContain("Sensitive context").contains("\"narrativeHidden\":true");
    }
}
