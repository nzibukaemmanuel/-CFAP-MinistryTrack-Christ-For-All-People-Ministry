package com.cfap.ministrytrack.activities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class ActivityApiTest extends IntegrationTestBase {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    @org.springframework.beans.factory.annotation.Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** A ministry with a leader and members, plus tokens for everyone involved. */
    private record Setup(String pastor, String leader, String member, String outsider, User memberUser, User leaderUser, String ministryId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); case "PATCH" -> patch(path); case "DELETE" -> delete(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private Setup setup() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER"), memberU = createUser("ACTIVITY_COORDINATOR");
        String pastor = token(pastorU), leader = token(leaderU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"M-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + memberU.getId() + "\",\"memberRole\":\"MEMBER\"}");
        return new Setup(pastor, leader, token(memberU), token(createUser("MINISTRY_MEMBER")), memberU, leaderU, mid);
    }

    private String category(String token) throws Exception {
        return JsonPath.read(send("GET", "/api/v1/activity-categories", token, null), "$.data[0].id");
    }

    private String form(Setup s, String title, int startInDays, String location) throws Exception {
        Instant start = Instant.now().plus(startInDays, ChronoUnit.DAYS);
        return "{\"ministryId\":\"" + s.ministryId + "\",\"categoryId\":\"" + category(s.leader) + "\",\"title\":\"" + title
                + "\",\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\""
                + (location == null ? "" : ",\"location\":\"" + location + "\"") + "}";
    }

    private String create(Setup s, String title, int days, String location) throws Exception {
        return JsonPath.read(send("POST", "/api/v1/activities", s.leader, form(s, title, days, location)), "$.data.summary.id");
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }
    private String statusOf(String body) { return JsonPath.read(body, "$.data.summary.status"); }

    private String act(String path, String token, String action, String reason) throws Exception {
        return send("POST", "/api/v1/activities/" + path + "/transitions", token,
                "{\"action\":\"" + action + "\"" + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}");
    }

    @Test
    void fullLifecycleFromDraftToCompletedKeepsAnAppendOnlyHistory() throws Exception {
        Setup s = setup();
        String id = create(s, "Youth Camp", 10, "Hall A");
        assertThat(statusOf(send("GET", "/api/v1/activities/" + id, s.leader, null))).isEqualTo("DRAFT");
        assertThat(statusOf(act(id, s.leader, "SUBMIT", null))).isEqualTo("SUBMITTED");
        // the leader cannot approve their own plan
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/decision", s.leader, "{\"decision\":\"APPROVED\"}"))).isEqualTo("ACCESS_DENIED");
        assertThat(statusOf(send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\",\"comments\":\"Go ahead\"}"))).isEqualTo("APPROVED");
        // assign the member as coordinator, who can then run it
        String assigned = send("POST", "/api/v1/activities/" + id + "/assignments", s.leader,
                "{\"userId\":\"" + s.memberUser.getId() + "\",\"role\":\"COORDINATOR\"}");
        assertThat((List<?>) JsonPath.read(assigned, "$.data.assignments")).hasSize(1);
        assertThat(statusOf(act(id, s.member, "START", null))).isEqualTo("IN_PROGRESS");
        String upd = send("POST", "/api/v1/activities/" + id + "/progress", s.member, "{\"type\":\"PROGRESS_UPDATE\",\"note\":\"Halfway\",\"progressPercent\":50}");
        assertThat((Integer) JsonPath.read(upd, "$.data.summary.progressPercent")).isEqualTo(50);
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/progress", s.member, "{\"type\":\"PROGRESS_UPDATE\",\"note\":\"x\",\"progressPercent\":10}"))).isEqualTo("PROGRESS_REGRESSION");
        assertThat(code(act(id, s.member, "COMPLETE", null))).isEqualTo("REASON_REQUIRED");
        String done = act(id, s.member, "COMPLETE", "Camp held, 80 attended");
        assertThat(statusOf(done)).isEqualTo("COMPLETED");
        assertThat((Integer) JsonPath.read(done, "$.data.summary.progressPercent")).isEqualTo(100);
        // creation, submit, approval, start, progress, completion
        assertThat((List<?>) JsonPath.read(done, "$.data.history")).hasSize(6);
        assertThat((List<?>) JsonPath.read(done, "$.data.approvals")).hasSize(1);
        assertThat(code(act(id, s.leader, "CANCEL", "too late"))).isEqualTo("ILLEGAL_TRANSITION");
    }

    @Test
    void whenTheChurchDoesNotRequireApprovalANewActivitySkipsIt() throws Exception {
        Setup s = setup();
        String before = create(s, "Needs approval", 8, null); // created under the default (approval required)
        jdbc.update("update system_settings set setting_value = 'false' where setting_key = 'approval.default_requires_church_approval'");
        try {
            String id = create(s, "Prayer breakfast", 9, null);
            assertThat(statusOf(act(id, s.leader, "SUBMIT", null))).isEqualTo("APPROVED");
            // an activity created earlier keeps the rule it was created under
            assertThat(statusOf(act(before, s.leader, "SUBMIT", null))).isEqualTo("SUBMITTED");
        } finally {
            jdbc.update("update system_settings set setting_value = 'true' where setting_key = 'approval.default_requires_church_approval'");
        }
    }

    @Test
    void onlyTheMinistryLeaderWithPlanningPermissionCanPlan() throws Exception {
        Setup s = setup();
        String body = form(s, "Nope", 5, null);
        for (String t : new String[] {s.member, s.outsider}) assertThat(code(send("POST", "/api/v1/activities", t, body))).isEqualTo("ACCESS_DENIED");
        // a leader of a different ministry may not plan here, and cannot even see this ministry
        String otherLeader = token(createUser("MINISTRY_LEADER"));
        assertThat(code(send("POST", "/api/v1/activities", otherLeader, body))).isEqualTo("NOT_FOUND");
        mvc.perform(post("/api/v1/activities")).andExpect(status().isUnauthorized());
    }

    @Test
    void draftsAreHiddenUntilApprovedAndOutsidersNeverSeeThem() throws Exception {
        Setup s = setup();
        String id = create(s, "Secret Plan", 7, null);
        for (String t : new String[] {s.member, s.outsider, s.pastor}) {
            assertThat(code(send("GET", "/api/v1/activities/" + id, t, null))).isEqualTo("NOT_FOUND");
        }
        act(id, s.leader, "SUBMIT", null);
        assertThat(statusOf(send("GET", "/api/v1/activities/" + id, s.pastor, null))).isEqualTo("SUBMITTED"); // approvers need to see it
        assertThat(code(send("GET", "/api/v1/activities/" + id, s.member, null))).isEqualTo("NOT_FOUND");       // members only see approved work
        send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\"}");
        assertThat(statusOf(send("GET", "/api/v1/activities/" + id, s.member, null))).isEqualTo("APPROVED");
        assertThat(code(send("GET", "/api/v1/activities/" + id, s.outsider, null))).isEqualTo("NOT_FOUND");
        String list = send("GET", "/api/v1/activities?ministryId=" + s.ministryId, s.outsider, null);
        assertThat((List<?>) JsonPath.read(list, "$.data.items")).isEmpty();
    }

    @Test
    void rejectionReturnsToDraftWithFeedbackAndCanBeResubmitted() throws Exception {
        Setup s = setup();
        String id = create(s, "Needs Work", 9, null);
        act(id, s.leader, "SUBMIT", null);
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"REJECTED\"}"))).isEqualTo("COMMENTS_REQUIRED");
        String r = send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"REVISION_REQUESTED\",\"comments\":\"Add a budget\"}");
        assertThat(statusOf(r)).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(r, "$.data.statusReason")).isEqualTo("Add a budget");
        // the returned draft is private to the planner again, so the pastor no longer sees it; editing is possible
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\"}"))).isEqualTo("NOT_FOUND");
        String edit = form(s, "Needs Work v2", 9, null).replace("}", ",\"estimatedBudget\":150000}");
        assertThat((String) JsonPath.read(send("PUT", "/api/v1/activities/" + id, s.leader, edit), "$.data.summary.title")).isEqualTo("Needs Work v2");
        assertThat(statusOf(act(id, s.leader, "SUBMIT", null))).isEqualTo("SUBMITTED");
        String approved = send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\"}");
        assertThat((List<?>) JsonPath.read(approved, "$.data.approvals")).hasSize(2);
        // approved activities are no longer editable
        assertThat(code(send("PUT", "/api/v1/activities/" + id, s.leader, edit))).isEqualTo("NOT_EDITABLE");
    }

    @Test
    void scheduleAndStateValidation() throws Exception {
        Setup s = setup();
        String body = "{\"ministryId\":\"" + s.ministryId + "\",\"categoryId\":\"" + category(s.leader) + "\",\"title\":\"Bad\",\"startAt\":\"2030-05-02T10:00:00Z\",\"endAt\":\"2030-05-02T09:00:00Z\"}";
        assertThat(code(send("POST", "/api/v1/activities", s.leader, body))).isEqualTo("INVALID_SCHEDULE");
        assertThat(code(send("POST", "/api/v1/activities", s.leader, body.replace("\"title\":\"Bad\"", "\"title\":\" \"")))).isEqualTo("VALIDATION_FAILED");
        // a draft in the past is allowed but cannot be submitted
        String past = "{\"ministryId\":\"" + s.ministryId + "\",\"categoryId\":\"" + category(s.leader) + "\",\"title\":\"Old\",\"startAt\":\"2020-05-02T09:00:00Z\",\"endAt\":\"2020-05-02T10:00:00Z\"}";
        String id = JsonPath.read(send("POST", "/api/v1/activities", s.leader, past), "$.data.summary.id");
        assertThat(code(act(id, s.leader, "SUBMIT", null))).isEqualTo("START_IN_PAST");
        assertThat(code(act(id, s.leader, "START", null))).isEqualTo("ILLEGAL_TRANSITION");
        assertThat(code(act(id, s.leader, "CANCEL", null))).isEqualTo("REASON_REQUIRED");
        assertThat(statusOf(act(id, s.leader, "CANCEL", "Replaced"))).isEqualTo("CANCELLED");
        assertThat(code(act(id, s.leader, "CANCEL", "again"))).isEqualTo("ILLEGAL_TRANSITION");
    }

    @Test
    void overlappingActivitiesAtTheSameLocationAreFlagged() throws Exception {
        Setup a = setup();
        Setup b = setup();
        String loc = "Main Hall " + UUID.randomUUID();
        String first = create(a, "First", 20, loc);
        act(first, a.leader, "SUBMIT", null);
        String second = create(b, "Second", 20, loc);
        String detail = send("GET", "/api/v1/activities/" + second, b.leader, null);
        // the first one is still only SUBMITTED; the leader of the second ministry cannot see it, so nothing is leaked
        assertThat((List<?>) JsonPath.read(detail, "$.data.conflicts")).isEmpty();
        // the pastor can see both, and sees the clash
        act(second, b.leader, "SUBMIT", null);
        String forPastor = send("GET", "/api/v1/activities/" + second, b.pastor, null);
        assertThat((List<String>) JsonPath.read(forPastor, "$.data.conflicts[*].kind")).containsExactly("LOCATION");
    }

    @Test
    void assignmentsAndTasksFollowMembershipAndRoles() throws Exception {
        Setup s = setup();
        String id = create(s, "Outreach Day", 12, null);
        String outsiderId = JsonPath.read(send("GET", "/api/v1/auth/me", s.outsider, null), "$.data.id");
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/assignments", s.leader, "{\"userId\":\"" + outsiderId + "\",\"role\":\"VOLUNTEER\"}"))).isEqualTo("NOT_A_MEMBER");
        String body = "{\"userId\":\"" + s.memberUser.getId() + "\",\"role\":\"VOLUNTEER\"}";
        String ok = send("POST", "/api/v1/activities/" + id + "/assignments", s.leader, body);
        String assignmentId = JsonPath.read(ok, "$.data.assignments[0].id");
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/assignments", s.leader, body))).isEqualTo("ALREADY_ASSIGNED");
        assertThat((List<?>) JsonPath.read(send("DELETE", "/api/v1/activities/" + id + "/assignments/" + assignmentId, s.leader, null), "$.data.assignments")).isEmpty();
        assertThat((List<?>) JsonPath.read(send("POST", "/api/v1/activities/" + id + "/assignments", s.leader, body), "$.data.assignments")).hasSize(1);
        // the volunteer is not a coordinator, so cannot create tasks
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/tasks", s.member, "{\"title\":\"Pack\"}"))).isEqualTo("NOT_FOUND"); // draft: members cannot see it yet
        act(id, s.leader, "SUBMIT", null);
        send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\"}");
        assertThat(code(send("POST", "/api/v1/activities/" + id + "/tasks", s.member, "{\"title\":\"Pack\"}"))).isEqualTo("ACCESS_DENIED");
        String withTask = send("POST", "/api/v1/activities/" + id + "/tasks", s.leader,
                "{\"title\":\"Pack boxes\",\"assigneeId\":\"" + s.memberUser.getId() + "\"}");
        String taskId = JsonPath.read(withTask, "$.data.tasks[0].id");
        // the assignee can move their own task but not rename it
        String moved = send("PATCH", "/api/v1/activities/" + id + "/tasks/" + taskId, s.member, "{\"status\":\"DONE\",\"title\":\"Hacked\"}");
        assertThat((String) JsonPath.read(moved, "$.data.tasks[0].status")).isEqualTo("DONE");
        assertThat((String) JsonPath.read(moved, "$.data.tasks[0].title")).isEqualTo("Pack boxes");
        assertThat(code(send("PATCH", "/api/v1/activities/" + id + "/tasks/" + taskId, s.outsider, "{\"status\":\"TODO\"}"))).isEqualTo("NOT_FOUND");
    }

    @Test
    void calendarShowsOnlyWhatTheCallerMaySee() throws Exception {
        Setup s = setup();
        String id = create(s, "Calendar Event", 15, "Chapel");
        create(s, "Hidden Draft", 16, null);
        act(id, s.leader, "SUBMIT", null);
        send("POST", "/api/v1/activities/" + id + "/decision", s.pastor, "{\"decision\":\"APPROVED\"}");
        String range = "?from=" + Instant.now() + "&to=" + Instant.now().plus(60, ChronoUnit.DAYS) + "&ministryId=" + s.ministryId;
        assertThat((List<String>) JsonPath.read(send("GET", "/api/v1/activities/calendar" + range, s.member, null), "$.data[*].title")).containsExactly("Calendar Event");
        assertThat((List<String>) JsonPath.read(send("GET", "/api/v1/activities/calendar" + range, s.leader, null), "$.data[*].title")).containsExactlyInAnyOrder("Calendar Event", "Hidden Draft");
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/activities/calendar" + range, s.outsider, null), "$.data")).isEmpty();
        assertThat(code(send("GET", "/api/v1/activities/calendar?from=2030-01-02T00:00:00Z&to=2030-01-01T00:00:00Z", s.leader, null))).isEqualTo("INVALID_RANGE");
    }
}
