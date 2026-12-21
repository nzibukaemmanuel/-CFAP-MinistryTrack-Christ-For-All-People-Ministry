package com.cfap.ministrytrack.objectives;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

class ObjectiveApiTest extends IntegrationTestBase {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    private record Ctx(String pastor, String leader, String member, String outsider, String ministryId, String otherLeader, String otherMinistryId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); case "PATCH" -> patch(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private String ministry(String pastor, User leader, User... members) throws Exception {
        String id = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"O-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + id + "/leader", pastor, "{\"leaderId\":\"" + leader.getId() + "\"}");
        for (User m : members) send("POST", "/api/v1/ministries/" + id + "/members", pastor, "{\"userId\":\"" + m.getId() + "\",\"memberRole\":\"MEMBER\"}");
        return id;
    }

    private Ctx ctx() throws Exception {
        String pastor = token(createUser("PASTOR"));
        User l1 = createUser("MINISTRY_LEADER"), l2 = createUser("MINISTRY_LEADER"), member = createUser("MINISTRY_MEMBER");
        return new Ctx(pastor, token(l1), token(member), token(createUser("MINISTRY_MEMBER")), ministry(pastor, l1, member), token(l2), ministry(pastor, l2));
    }

    private String form(String scope, String ministryId, String parentId, String title) {
        return "{\"scope\":\"" + scope + "\"" + (ministryId == null ? "" : ",\"ministryId\":\"" + ministryId + "\"")
                + (parentId == null ? "" : ",\"parentId\":\"" + parentId + "\"") + ",\"title\":\"" + title
                + "\",\"startDate\":\"2030-01-01\",\"endDate\":\"2030-12-31\"}";
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }

    private String church(Ctx c, String title) throws Exception {
        return JsonPath.read(send("POST", "/api/v1/objectives", c.pastor, form("CHURCH", null, null, title)), "$.data.summary.id");
    }

    private String indicator(String token, String objectiveId, String json) throws Exception {
        return send("POST", "/api/v1/objectives/" + objectiveId + "/indicators", token, json);
    }

    private String measure(String token, String objectiveId, String indicatorId, String json) throws Exception {
        return send("POST", "/api/v1/objectives/" + objectiveId + "/indicators/" + indicatorId + "/measurements", token, json);
    }

    @Test
    void whoMayCreateWhichObjectives() throws Exception {
        Ctx c = ctx();
        assertThat(code(send("POST", "/api/v1/objectives", c.leader, form("CHURCH", null, null, "Nope")))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("POST", "/api/v1/objectives", c.member, form("MINISTRY", c.ministryId, null, "Nope")))).isEqualTo("ACCESS_DENIED");
        // a leader cannot create objectives for somebody else's ministry, and does not even see it
        assertThat(code(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.otherMinistryId, null, "Nope")))).isEqualTo("NOT_FOUND");
        assertThat(code(send("POST", "/api/v1/objectives", c.pastor, form("MINISTRY", c.ministryId, null, "Pastor cannot")))).isEqualTo("ACCESS_DENIED");
        String ok = send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, null, "Grow the choir"));
        assertThat((String) JsonPath.read(ok, "$.data.summary.status")).isEqualTo("ACTIVE");
        assertThat((Boolean) JsonPath.read(ok, "$.data.summary.canManage")).isTrue();
        assertThat(code(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", null, null, "No ministry")))).isEqualTo("MINISTRY_REQUIRED");
        assertThat(code(send("POST", "/api/v1/objectives", c.pastor, form("CHURCH", null, null, " ")))).isEqualTo("VALIDATION_FAILED");
        String backwards = form("CHURCH", null, null, "Bad").replace("2030-12-31", "2029-01-01");
        assertThat(code(send("POST", "/api/v1/objectives", c.pastor, backwards))).isEqualTo("INVALID_DATES");
    }

    @Test
    void churchObjectivesAreSharedButMinistryObjectivesArePrivateToTheMinistry() throws Exception {
        Ctx c = ctx();
        String church = church(c, "Disciple 1000 people");
        String mine = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, church, "Youth discipleship")), "$.data.summary.id");
        assertThat((String) JsonPath.read(send("GET", "/api/v1/objectives/" + church, c.outsider, null), "$.data.summary.title")).isEqualTo("Disciple 1000 people");
        assertThat((Boolean) JsonPath.read(send("GET", "/api/v1/objectives/" + church, c.outsider, null), "$.data.summary.canManage")).isFalse();
        assertThat((String) JsonPath.read(send("GET", "/api/v1/objectives/" + mine, c.member, null), "$.data.summary.parent.title")).isEqualTo("Disciple 1000 people");
        for (String t : new String[] {c.outsider, c.otherLeader}) assertThat(code(send("GET", "/api/v1/objectives/" + mine, t, null))).isEqualTo("NOT_FOUND");
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/objectives?ministryId=" + c.ministryId, c.outsider, null), "$.data.items")).isEmpty();
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/objectives/" + church, c.pastor, null), "$.data.children")).hasSize(1);
        // only church objectives can be parents
        assertThat(code(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, mine, "Grandchild")))).isEqualTo("INVALID_PARENT");
    }

    @Test
    void indicatorProgressIsComputedFromTheLatestMeasurementAndNeverInvented() throws Exception {
        Ctx c = ctx();
        String o = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, null, "Grow")), "$.data.summary.id");
        // validation
        assertThat(code(indicator(c.leader, o, "{\"name\":\"Members\",\"type\":\"COUNT\"}"))).isEqualTo("TARGET_REQUIRED");
        assertThat(code(indicator(c.leader, o, "{\"name\":\"Members\",\"type\":\"COUNT\",\"baseline\":10,\"target\":5}"))).isEqualTo("INVALID_TARGET");
        assertThat(code(indicator(c.member, o, "{\"name\":\"Members\",\"type\":\"COUNT\",\"target\":5}"))).isEqualTo("ACCESS_DENIED");
        String d = indicator(c.leader, o, "{\"name\":\"Members\",\"type\":\"COUNT\",\"baseline\":20,\"target\":60}");
        String id = JsonPath.read(d, "$.data.indicators[0].id");
        assertThat(d).doesNotContain("progressPercent"); // no measurement yet: no figure is invented
        assertThat(code(measure(c.leader, o, id, "{\"measuredOn\":\"2024-01-01\"}"))).isEqualTo("VALUE_REQUIRED");
        assertThat(code(measure(c.leader, o, id, "{\"measuredOn\":\"2999-01-01\",\"value\":30}"))).isEqualTo("VALIDATION_FAILED");
        String m1 = measure(c.leader, o, id, "{\"measuredOn\":\"2024-02-01\",\"value\":40}");
        assertThat((Double) JsonPath.read(m1, "$.data.indicators[0].progressPercent")).isEqualTo(50.0);
        assertThat((Double) JsonPath.read(m1, "$.data.summary.progressPercent")).isEqualTo(50.0);
        // beyond the target is capped at 100
        String m2 = measure(c.leader, o, id, "{\"measuredOn\":\"2024-03-01\",\"value\":90}");
        assertThat((Double) JsonPath.read(m2, "$.data.indicators[0].progressPercent")).isEqualTo(100.0);
        // a correction supersedes the wrong reading but keeps it in the history
        String wrong = JsonPath.read(m2, "$.data.indicators[0].latest.id");
        String m3 = measure(c.leader, o, id, "{\"measuredOn\":\"2024-03-01\",\"value\":50,\"supersedesId\":\"" + wrong + "\"}");
        assertThat((Double) JsonPath.read(m3, "$.data.indicators[0].progressPercent")).isEqualTo(75.0);
        assertThat((List<?>) JsonPath.read(m3, "$.data.indicators[0].measurements")).hasSize(3);
        assertThat((List<Boolean>) JsonPath.read(m3, "$.data.indicators[0].measurements[?(@.id=='" + wrong + "')].superseded")).containsExactly(true);
        assertThat(code(measure(c.leader, o, id, "{\"measuredOn\":\"2024-03-02\",\"value\":55,\"supersedesId\":\"" + wrong + "\"}"))).isEqualTo("ALREADY_CORRECTED");
    }

    @Test
    void lowerIsBetterAndQualitativeIndicators() throws Exception {
        Ctx c = ctx();
        String o = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, null, "Reduce dropouts")), "$.data.summary.id");
        String low = indicator(c.leader, o, "{\"name\":\"Dropouts\",\"type\":\"COUNT\",\"baseline\":40,\"target\":10,\"lowerIsBetter\":true}");
        String lowId = JsonPath.read(low, "$.data.indicators[0].id");
        assertThat((Double) JsonPath.read(measure(c.leader, o, lowId, "{\"measuredOn\":\"2024-02-01\",\"value\":25}"), "$.data.indicators[0].progressPercent")).isEqualTo(50.0);
        String q = indicator(c.leader, o, "{\"name\":\"Culture\",\"type\":\"QUALITATIVE\"}");
        String qid = JsonPath.read(q, "$.data.indicators[1].id");
        assertThat(code(measure(c.leader, o, qid, "{\"measuredOn\":\"2024-02-01\",\"value\":3}"))).isEqualTo("RATING_REQUIRED");
        String r = measure(c.leader, o, qid, "{\"measuredOn\":\"2024-02-01\",\"rating\":\"PARTIALLY_MET\"}");
        assertThat((Double) JsonPath.read(r, "$.data.indicators[1].progressPercent")).isEqualTo(50.0);
        // the objective averages the indicators that have data
        assertThat((Double) JsonPath.read(r, "$.data.summary.progressPercent")).isEqualTo(50.0);
        // deactivated indicators stop counting and cannot be measured, but keep their history
        String off = send("PUT", "/api/v1/objectives/" + o + "/indicators/" + lowId, c.leader, "{\"name\":\"Dropouts\",\"type\":\"COUNT\",\"baseline\":40,\"target\":10,\"lowerIsBetter\":true,\"active\":false}");
        assertThat((Integer) JsonPath.read(off, "$.data.summary.indicatorCount")).isEqualTo(1);
        assertThat(code(measure(c.leader, o, lowId, "{\"measuredOn\":\"2024-03-01\",\"value\":20}"))).isEqualTo("INDICATOR_INACTIVE");
        assertThat((List<?>) JsonPath.read(off, "$.data.indicators[0].measurements")).hasSize(1);
        assertThat(code(send("PUT", "/api/v1/objectives/" + o + "/indicators/" + lowId, c.leader, "{\"name\":\"Dropouts\",\"type\":\"AMOUNT\",\"target\":5}"))).isEqualTo("TYPE_FIXED");
    }

    @Test
    void statusLifecycleAndClosedObjectivesAreImmutable() throws Exception {
        Ctx c = ctx();
        String o = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, null, "Lifecycle")), "$.data.summary.id");
        assertThat(code(send("PATCH", "/api/v1/objectives/" + o + "/status", c.leader, "{\"status\":\"DRAFT\"}"))).isEqualTo("ILLEGAL_TRANSITION");
        assertThat(code(send("PATCH", "/api/v1/objectives/" + o + "/status", c.member, "{\"status\":\"CLOSED\"}"))).isEqualTo("ACCESS_DENIED");
        assertThat((String) JsonPath.read(send("PATCH", "/api/v1/objectives/" + o + "/status", c.leader, "{\"status\":\"ACHIEVED\"}"), "$.data.summary.status")).isEqualTo("ACHIEVED");
        send("PATCH", "/api/v1/objectives/" + o + "/status", c.leader, "{\"status\":\"CLOSED\"}");
        assertThat(code(send("PUT", "/api/v1/objectives/" + o, c.leader, form("MINISTRY", c.ministryId, null, "Edited")))).isEqualTo("OBJECTIVE_CLOSED");
        assertThat(code(indicator(c.leader, o, "{\"name\":\"X\",\"type\":\"COUNT\",\"target\":5}"))).isEqualTo("OBJECTIVE_CLOSED");
        assertThat(code(send("PATCH", "/api/v1/objectives/" + o + "/status", c.leader, "{\"status\":\"ACTIVE\"}"))).isEqualTo("OBJECTIVE_CLOSED");
    }

    @Test
    void activitiesLinkToChurchObjectivesAndTheirOwnMinistrysObjectivesOnly() throws Exception {
        Ctx c = ctx();
        String church = church(c, "Church wide");
        String mine = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, form("MINISTRY", c.ministryId, null, "Mine")), "$.data.summary.id");
        String theirs = JsonPath.read(send("POST", "/api/v1/objectives", c.otherLeader, form("MINISTRY", c.otherMinistryId, null, "Theirs")), "$.data.summary.id");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", c.leader, null), "$.data[0].id");
        String act = JsonPath.read(send("POST", "/api/v1/activities", c.leader, "{\"ministryId\":\"" + c.ministryId + "\",\"categoryId\":\"" + cat
                + "\",\"title\":\"Linked\",\"startAt\":\"2030-05-02T09:00:00Z\",\"endAt\":\"2030-05-02T10:00:00Z\"}"), "$.data.summary.id");
        String path = "/api/v1/activities/" + act + "/objectives";
        String ok = send("PUT", path, c.leader, "{\"objectiveIds\":[\"" + church + "\",\"" + mine + "\"]}");
        assertThat((List<?>) JsonPath.read(ok, "$.data.objectives")).hasSize(2);
        assertThat(code(send("PUT", path, c.leader, "{\"objectiveIds\":[\"" + theirs + "\"]}"))).isIn("OBJECTIVE_MISMATCH", "UNKNOWN_OBJECTIVE");
        assertThat(code(send("PUT", path, c.otherLeader, "{\"objectiveIds\":[]}"))).isEqualTo("NOT_FOUND");
        assertThat((List<?>) JsonPath.read(send("PUT", path, c.leader, "{\"objectiveIds\":[\"" + mine + "\"]}"), "$.data.objectives")).hasSize(1);
        assertThat((List<?>) JsonPath.read(send("PUT", path, c.leader, "{\"objectiveIds\":[]}"), "$.data.objectives")).isEmpty();
        // a measurement may cite an activity, but only one from the same ministry
        String ind = JsonPath.read(indicator(c.leader, mine, "{\"name\":\"Events\",\"type\":\"COUNT\",\"target\":4}"), "$.data.indicators[0].id");
        assertThat(code(measure(c.leader, mine, ind, "{\"measuredOn\":\"" + LocalDate.now() + "\",\"value\":1,\"activityId\":\"" + UUID.randomUUID() + "\"}"))).isEqualTo("UNKNOWN_ACTIVITY");
        String cited = measure(c.leader, mine, ind, "{\"measuredOn\":\"" + LocalDate.now() + "\",\"value\":1,\"activityId\":\"" + act + "\"}");
        assertThat((String) JsonPath.read(cited, "$.data.indicators[0].latest.activityId")).isEqualTo(act);
    }
}
