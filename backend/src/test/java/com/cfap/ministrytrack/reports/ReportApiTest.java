package com.cfap.ministrytrack.reports;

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

class ReportApiTest extends IntegrationTestBase {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    private record Ctx(String pastor, String leader, String coord, String otherCoord, String member, String admin, String ministryId, String activityId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }
    private String status(String body) { return JsonPath.read(body, "$.data.summary.status"); }

    /** A ministry with a leader, an assigned coordinator, and one COMPLETED activity (unless {@code complete} is false). */
    private Ctx ctx(boolean complete) throws Exception {
        User leaderU = createUser("MINISTRY_LEADER"), coordU = createUser("ACTIVITY_COORDINATOR"), memberU = createUser("MINISTRY_MEMBER");
        String pastor = token(createUser("PASTOR")), leader = token(leaderU), coord = token(coordU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"R-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        for (User u : new User[] {coordU, memberU}) send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + u.getId() + "\",\"memberRole\":\"MEMBER\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);
        String aid = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Outreach\",\"location\":\"Market\","
                + "\"expectedOutcomes\":\"Reach 100\",\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        String base = "/api/v1/activities/" + aid;
        send("POST", base + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        send("POST", base + "/decision", pastor, "{\"decision\":\"APPROVED\"}");
        send("POST", base + "/assignments", leader, "{\"userId\":\"" + coordU.getId() + "\",\"role\":\"COORDINATOR\"}");
        if (complete) {
            send("POST", base + "/transitions", coord, "{\"action\":\"START\"}");
            send("POST", base + "/transitions", coord, "{\"action\":\"COMPLETE\",\"reason\":\"Done\"}");
        }
        return new Ctx(pastor, leader, coord, token(createUser("ACTIVITY_COORDINATOR")), token(memberU), token(createUser("SYSTEM_ADMIN")), mid, aid);
    }

    private String create(Ctx c) throws Exception { return send("POST", "/api/v1/activities/" + c.activityId + "/reports", c.coord, null); }

    private static final String FULL = "{\"executedOn\":\"2024-05-01\",\"attendeeCount\":87,\"achievements\":\"Reached 87 people\",\"actualOutcomes\":\"87 contacts\","
            + "\"challenges\":\"Rain\",\"lessonsLearned\":\"Book a tent\",\"recommendations\":\"Repeat\",\"actualExpenditure\":1500.50}";

    private String submitted(Ctx c) throws Exception {
        String id = JsonPath.read(create(c), "$.data.summary.id");
        send("PUT", "/api/v1/reports/" + id, c.coord, FULL);
        send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null);
        return id;
    }

    private int attach(String method, String path, String token, byte[] bytes, String name) throws Exception {
        if (method.equals("GET")) return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path).header("Authorization", bearer(token))).andReturn().getResponse().getStatus();
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(path)
                .file(new org.springframework.mock.web.MockMultipartFile("file", name, "application/octet-stream", bytes)).header("Authorization", bearer(token))).andReturn().getResponse().getStatus();
    }

    @Test
    void attachmentsAreAddedByTheAuthorWhileEditableAndViewableByReviewers() throws Exception {
        Ctx c = ctx(true);
        String id = JsonPath.read(create(c), "$.data.summary.id");
        String base = "/api/v1/reports/" + id + "/attachments";
        byte[] png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4};
        assertThat(attach("POST", base, c.coord, png, "photo.png")).isEqualTo(201);
        assertThat(attach("POST", base, c.coord, "x".getBytes(), "photo.exe")).isEqualTo(415);
        assertThat(attach("POST", base, c.otherCoord, png, "p.png")).as("another coordinator cannot even see a draft").isEqualTo(404);
        String list = send("GET", base, c.coord, null);
        assertThat((String) JsonPath.read(list, "$.data[0].kind")).isEqualTo("PHOTO");
        String aid = JsonPath.read(list, "$.data[0].id");
        send("PUT", "/api/v1/reports/" + id, c.coord, FULL);
        send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null);
        // locked once submitted; the leader can view and download but not change
        assertThat(attach("POST", base, c.coord, png, "late.png")).isEqualTo(422);
        assertThat(attach("GET", base + "/" + aid + "/download", c.leader, null, null)).isEqualTo(200);
        assertThat(attach("POST", base, c.leader, png, "l.png")).isEqualTo(403);
        assertThat(attach("GET", base + "/" + aid + "/download", c.admin, null, null)).isEqualTo(404);
        assertThat(code(send("POST", base + "/" + aid + "/remove", c.coord, "{\"reason\":\"oops\"}"))).isEqualTo("REPORT_LOCKED");
    }

    @Test
    void fullChainFromDraftThroughMinistryAndChurchReviewToApproval() throws Exception {
        Ctx c = ctx(true);
        String made = create(c);
        String id = JsonPath.read(made, "$.data.summary.id");
        assertThat(status(made)).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(made, "$.data.location")).isEqualTo("Market");              // prefilled from the activity
        assertThat((String) JsonPath.read(made, "$.data.expectedOutcomes")).isEqualTo("Reach 100");
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null))).isEqualTo("REPORT_INCOMPLETE");
        assertThat((Integer) JsonPath.read(send("PUT", "/api/v1/reports/" + id, c.coord, FULL), "$.data.attendeeCount")).isEqualTo(87);
        assertThat(status(send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null))).isEqualTo("SUBMITTED");
        // order matters: the church cannot skip the ministry review, and the ministry cannot approve
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.pastor, "{\"decision\":\"APPROVED\"}"))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"APPROVED\"}"))).isEqualTo("INVALID_DECISION");
        assertThat(status(send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"UNDER_REVIEW\",\"comments\":\"Looks good\"}"))).isEqualTo("UNDER_REVIEW");
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"APPROVED\"}"))).isEqualTo("ACCESS_DENIED");
        String approved = send("POST", "/api/v1/reports/" + id + "/review", c.pastor, "{\"decision\":\"APPROVED\"}");
        assertThat(status(approved)).isEqualTo("APPROVED");
        assertThat((List<?>) JsonPath.read(approved, "$.data.reviews")).hasSize(2);
        // approved reports are immutable; a correction is a new version
        assertThat(code(send("PUT", "/api/v1/reports/" + id, c.coord, FULL))).isEqualTo("REPORT_LOCKED");
        assertThat((Boolean) JsonPath.read(approved, "$.data.can.newVersion")).isFalse(); // reviewers cannot start a correction
        assertThat((Boolean) JsonPath.read(send("GET", "/api/v1/reports/" + id, c.coord, null), "$.data.can.newVersion")).isTrue();
        String v2 = create(c);
        assertThat((Integer) JsonPath.read(v2, "$.data.summary.versionNo")).isEqualTo(2);
        assertThat(status(v2)).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(v2, "$.data.achievements")).isEqualTo("Reached 87 people");
        assertThat(code(create(c))).isEqualTo("REPORT_IN_PROGRESS");
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/reports/" + id, c.leader, null), "$.data.versions")).hasSize(1); // v2 is a private draft
        assertThat(status(send("GET", "/api/v1/reports/" + id, c.coord, null))).isEqualTo("APPROVED");
    }

    @Test
    void returningForRevisionNeedsCommentsAndAllowsResubmission() throws Exception {
        Ctx c = ctx(true);
        String id = submitted(c);
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"RETURNED_FOR_REVISION\"}"))).isEqualTo("COMMENTS_REQUIRED");
        String r = send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"RETURNED_FOR_REVISION\",\"comments\":\"Add the budget\"}");
        assertThat(status(r)).isEqualTo("RETURNED_FOR_REVISION");
        assertThat((Boolean) JsonPath.read(r, "$.data.can.edit")).isFalse(); // leader is not the author
        assertThat(code(send("PUT", "/api/v1/reports/" + id, c.leader, FULL))).isEqualTo("ACCESS_DENIED");
        assertThat(status(send("GET", "/api/v1/reports/" + id, c.coord, null))).isEqualTo("RETURNED_FOR_REVISION");
        send("PUT", "/api/v1/reports/" + id, c.coord, FULL.replace("1500.50", "1800"));
        assertThat(status(send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null))).isEqualTo("SUBMITTED");
        // church reviewer can also return, and the whole trail is kept
        send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"UNDER_REVIEW\"}");
        String back = send("POST", "/api/v1/reports/" + id + "/review", c.pastor, "{\"decision\":\"RETURNED_FOR_REVISION\",\"comments\":\"Clarify outcomes\"}");
        assertThat(status(back)).isEqualTo("RETURNED_FOR_REVISION");
        assertThat((List<?>) JsonPath.read(back, "$.data.reviews")).hasSize(3);
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.pastor, "{\"decision\":\"APPROVED\"}"))).isEqualTo("ILLEGAL_TRANSITION");
    }

    @Test
    void onlyAssignedCoordinatorsOfCompletedActivitiesCanWriteReports() throws Exception {
        Ctx running = ctx(false);
        assertThat(code(create(running))).isEqualTo("ACTIVITY_NOT_COMPLETED");
        Ctx c = ctx(true);
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/reports", c.otherCoord, null))).isEqualTo("NOT_FOUND");   // cannot even see it
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/reports", c.leader, null))).isEqualTo("ACCESS_DENIED");    // no REPORT_SUBMIT
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/reports", c.member, null))).isEqualTo("ACCESS_DENIED");
        assertThat(status(create(c))).isEqualTo("DRAFT");
    }

    @Test
    void draftsArePrivateAndReportsAreNotVisibleToMembersOrAdministrators() throws Exception {
        Ctx c = ctx(true);
        String id = JsonPath.read(create(c), "$.data.summary.id");
        for (String t : new String[] {c.leader, c.pastor, c.member, c.admin, c.otherCoord}) assertThat(code(send("GET", "/api/v1/reports/" + id, t, null))).isEqualTo("NOT_FOUND");
        send("PUT", "/api/v1/reports/" + id, c.coord, FULL);
        send("POST", "/api/v1/reports/" + id + "/submit", c.coord, null);
        for (String t : new String[] {c.leader, c.pastor}) assertThat(status(send("GET", "/api/v1/reports/" + id, t, null))).isEqualTo("SUBMITTED");
        for (String t : new String[] {c.member, c.admin, c.otherCoord}) assertThat(code(send("GET", "/api/v1/reports/" + id, t, null))).isEqualTo("NOT_FOUND");
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/reports?activityId=" + c.activityId, c.admin, null), "$.data.items")).isEmpty();
        assertThat(code(send("POST", "/api/v1/reports/" + id + "/review", c.member, "{\"decision\":\"UNDER_REVIEW\"}"))).isEqualTo("ACCESS_DENIED");
    }

    @Test
    void reviewQueuesShowOnlyWhatIsWaitingForTheCaller() throws Exception {
        Ctx c = ctx(true);
        String id = submitted(c);
        String q = "/api/v1/reports?needsMyReview=true&activityId=" + c.activityId;
        assertThat((List<String>) JsonPath.read(send("GET", q, c.leader, null), "$.data.items[*].id")).containsExactly(id);
        assertThat((List<?>) JsonPath.read(send("GET", q, c.pastor, null), "$.data.items")).isEmpty();   // not yet forwarded
        assertThat((List<?>) JsonPath.read(send("GET", q, c.coord, null), "$.data.items")).isEmpty();    // authors do not review their own
        send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"UNDER_REVIEW\"}");
        assertThat((List<?>) JsonPath.read(send("GET", q, c.leader, null), "$.data.items")).isEmpty();
        assertThat((List<String>) JsonPath.read(send("GET", q, c.pastor, null), "$.data.items[*].id")).containsExactly(id);
    }

    @Test
    void ministryPerformanceIsComputedFromRealRecordsAndRestricted() throws Exception {
        Ctx c = ctx(true);
        String id = submitted(c);
        send("POST", "/api/v1/reports/" + id + "/review", c.leader, "{\"decision\":\"UNDER_REVIEW\"}");
        send("POST", "/api/v1/reports/" + id + "/review", c.pastor, "{\"decision\":\"APPROVED\"}");
        String obj = JsonPath.read(send("POST", "/api/v1/objectives", c.leader, "{\"scope\":\"MINISTRY\",\"ministryId\":\"" + c.ministryId
                + "\",\"title\":\"Reach 100\",\"startDate\":\"2030-01-01\",\"endDate\":\"2030-12-31\"}"), "$.data.summary.id");
        String ind = JsonPath.read(send("POST", "/api/v1/objectives/" + obj + "/indicators", c.leader, "{\"name\":\"Contacts\",\"type\":\"COUNT\",\"target\":100}"), "$.data.indicators[0].id");
        send("POST", "/api/v1/objectives/" + obj + "/indicators/" + ind + "/measurements", c.leader, "{\"measuredOn\":\"2024-05-01\",\"value\":87}");
        // a second activity that is only approved, plus a private draft
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", c.leader, null), "$.data[0].id");
        String s = Instant.now().plus(40, ChronoUnit.DAYS).toString();
        String body = "{\"ministryId\":\"" + c.ministryId + "\",\"categoryId\":\"" + cat + "\",\"title\":\"X\",\"startAt\":\"" + s + "\",\"endAt\":\"" + Instant.parse(s).plus(1, ChronoUnit.HOURS) + "\"}";
        String second = JsonPath.read(send("POST", "/api/v1/activities", c.leader, body), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + second + "/transitions", c.leader, "{\"action\":\"SUBMIT\"}");
        send("POST", "/api/v1/activities/" + second + "/decision", c.pastor, "{\"decision\":\"APPROVED\"}");
        send("POST", "/api/v1/activities", c.leader, body);

        String p = send("GET", "/api/v1/ministries/" + c.ministryId + "/performance", c.leader, null);
        assertThat((Integer) JsonPath.read(p, "$.data.activitiesTotal")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(p, "$.data.activitiesByStatus.DRAFT")).isEqualTo(1);
        assertThat((Double) JsonPath.read(p, "$.data.completionRate")).isEqualTo(50.0);  // 1 completed of 2 approved-or-later
        assertThat((Integer) JsonPath.read(p, "$.data.reportsByStatus.APPROVED")).isEqualTo(1);
        assertThat((Double) JsonPath.read(p, "$.data.objectiveProgress")).isEqualTo(87.0);
        assertThat((List<String>) JsonPath.read(p, "$.data.recentlyCompleted[*].title")).containsExactly("Outreach");
        // church leadership sees the figures without the leader's private draft
        String forPastor = send("GET", "/api/v1/ministries/" + c.ministryId + "/performance", c.pastor, null);
        assertThat((Integer) JsonPath.read(forPastor, "$.data.activitiesTotal")).isEqualTo(2);
        assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/performance", c.member, null))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/performance", c.otherCoord, null))).isEqualTo("NOT_FOUND");
    }
}
