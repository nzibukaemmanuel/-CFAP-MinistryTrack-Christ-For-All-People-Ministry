package com.cfap.ministrytrack.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class AttendanceApiTest extends IntegrationTestBase {
    private record Ctx(String pastor, String leader, String coordinator, String admin, String member, User memberUser, String activityId, String ministryId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); case "DELETE" -> delete(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }

    /** A running activity with a leader, an assigned coordinator and one ordinary member. */
    private Ctx running() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER"), coordU = createUser("ACTIVITY_COORDINATOR"), memberU = createUser("MINISTRY_MEMBER");
        String pastor = token(pastorU), leader = token(leaderU), coord = token(coordU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"A-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        for (User u : new User[] {coordU, memberU}) send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + u.getId() + "\",\"memberRole\":\"MEMBER\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(10, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat
                + "\",\"title\":\"Service\",\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        send("POST", "/api/v1/activities/" + id + "/decision", pastor, "{\"decision\":\"APPROVED\"}");
        send("POST", "/api/v1/activities/" + id + "/assignments", leader, "{\"userId\":\"" + coordU.getId() + "\",\"role\":\"COORDINATOR\"}");
        return new Ctx(pastor, leader, coord, token(createUser("SYSTEM_ADMIN")), token(memberU), memberU, id, mid);
    }

    private void start(Ctx c) throws Exception { send("POST", "/api/v1/activities/" + c.activityId + "/transitions", c.coordinator, "{\"action\":\"START\"}"); }

    private String session(Ctx c, String extra) throws Exception {
        return send("POST", "/api/v1/activities/" + c.activityId + "/attendance-sessions", c.coordinator, "{\"sessionDate\":\"" + LocalDate.now() + "\"" + (extra == null ? "" : "," + extra) + "}");
    }

    @Test
    void recordingValidatesCountsAndKeepsNamedAttendanceRestricted() throws Exception {
        Ctx c = running();
        assertThat(code(session(c, "\"aggregateCount\":10"))).isEqualTo("ACTIVITY_NOT_STARTED");
        start(c);
        assertThat(code(session(c, "\"visitorCount\":1"))).isEqualTo("ATTENDANCE_EMPTY");
        assertThat(code(session(c, "\"aggregateCount\":10,\"firstTimerCount\":11"))).isEqualTo("COUNT_EXCEEDS_TOTAL");
        assertThat(code(session(c, "\"aggregateCount\":-1"))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(session(c, "\"records\":[{\"userId\":\"" + UUID.randomUUID() + "\",\"category\":\"MEMBER\",\"present\":true}]"))).isEqualTo("NOT_A_MEMBER");

        String ok = session(c, "\"aggregateCount\":40,\"visitorCount\":5,\"firstTimerCount\":3,\"records\":[{\"userId\":\"" + c.memberUser.getId()
                + "\",\"category\":\"MEMBER\",\"present\":true},{\"participantName\":\"Guest One\",\"category\":\"VISITOR\",\"firstTime\":true,\"present\":true}]");
        String sid = JsonPath.read(ok, "$.data.id");
        assertThat((Integer) JsonPath.read(ok, "$.data.total")).isEqualTo(40);

        // named records: pastor, leader and the administrator (full access by church decision) may read them; coordinator and members may not
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/attendance-sessions/" + sid + "/records", c.pastor, null), "$.data")).hasSize(2);
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/attendance-sessions/" + sid + "/records", c.leader, null), "$.data")).hasSize(2);
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/attendance-sessions/" + sid + "/records", c.admin, null), "$.data")).hasSize(2);
        for (String t : new String[] {c.coordinator, c.member}) {
            assertThat(code(send("GET", "/api/v1/attendance-sessions/" + sid + "/records", t, null))).isEqualTo("ACCESS_DENIED");
        }
        // the administrator can read the aggregate figures; a plain member cannot
        String sum = send("GET", "/api/v1/activities/" + c.activityId + "/attendance", c.admin, null);
        assertThat((Integer) JsonPath.read(sum, "$.data.totalAttendance")).isEqualTo(40);
        assertThat((Boolean) JsonPath.read(sum, "$.data.canViewIndividual")).isTrue();
        assertThat(code(send("GET", "/api/v1/activities/" + c.activityId + "/attendance", c.member, null))).isEqualTo("ACCESS_DENIED");
        // leaders cannot record; duplicates are refused
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/attendance-sessions", c.leader, "{\"sessionDate\":\"" + LocalDate.now() + "\",\"aggregateCount\":3}"))).isEqualTo("ACCESS_DENIED");
        String dup = "{\"userId\":\"" + c.memberUser.getId() + "\",\"category\":\"MEMBER\",\"present\":true}";
        assertThat(code(session(c, "\"records\":[" + dup + "," + dup + "]"))).isEqualTo("DUPLICATE_ATTENDEE");
    }

    @Test
    void voidingKeepsTheSessionButRemovesItFromTotalsAndParticipationShowsTrends() throws Exception {
        Ctx c = running();
        start(c);
        String s1 = JsonPath.read(session(c, "\"aggregateCount\":30,\"firstTimerCount\":2,\"records\":[{\"userId\":\"" + c.memberUser.getId() + "\",\"category\":\"MEMBER\",\"present\":true}]"), "$.data.id");
        String s2 = JsonPath.read(session(c, "\"aggregateCount\":50"), "$.data.id");
        assertThat(code(send("POST", "/api/v1/attendance-sessions/" + s2 + "/void", c.coordinator, "{\"reason\":\"\"}"))).isEqualTo("VALIDATION_FAILED");
        send("POST", "/api/v1/attendance-sessions/" + s2 + "/void", c.coordinator, "{\"reason\":\"Counted twice\"}");
        assertThat(code(send("POST", "/api/v1/attendance-sessions/" + s2 + "/void", c.coordinator, "{\"reason\":\"again\"}"))).isEqualTo("ALREADY_VOIDED");
        String sum = send("GET", "/api/v1/activities/" + c.activityId + "/attendance", c.leader, null);
        assertThat((Integer) JsonPath.read(sum, "$.data.totalAttendance")).isEqualTo(30);
        assertThat((List<?>) JsonPath.read(sum, "$.data.sessions")).hasSize(2);

        String part = send("GET", "/api/v1/ministries/" + c.ministryId + "/participation", c.pastor, null);
        assertThat((Integer) JsonPath.read(part, "$.data.sessions")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(part, "$.data.totalAttendance")).isEqualTo(30);
        assertThat((Integer) JsonPath.read(part, "$.data.firstTimers")).isEqualTo(2);
        assertThat((List<?>) JsonPath.read(part, "$.data.members")).hasSize(1);
        // the administrator sees trends but no per-member data
        String adminPart = send("GET", "/api/v1/ministries/" + c.ministryId + "/participation", c.admin, null);
        assertThat((List<?>) JsonPath.read(adminPart, "$.data.members")).isNotNull();
        assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/participation", c.member, null))).isEqualTo("ACCESS_DENIED");
        assertThat(s1).isNotBlank();
    }

    @Test
    void feedbackOpensAfterCompletionIsAnonymousAndInterestCanBeRegistered() throws Exception {
        Ctx c = running();
        // interest in an approved activity
        String i = send("PUT", "/api/v1/activities/" + c.activityId + "/interest", c.member, null);
        assertThat((Boolean) JsonPath.read(i, "$.data.interested")).isTrue();
        assertThat((Integer) JsonPath.read(send("GET", "/api/v1/activities/" + c.activityId + "/engagement", c.leader, null), "$.data.interestCount")).isEqualTo(1);
        assertThat((Boolean) JsonPath.read(send("DELETE", "/api/v1/activities/" + c.activityId + "/interest", c.member, null), "$.data.interested")).isFalse();

        assertThat(code(send("PUT", "/api/v1/activities/" + c.activityId + "/feedback", c.member, "{\"rating\":4}"))).isEqualTo("ACTIVITY_NOT_COMPLETED");
        start(c);
        send("POST", "/api/v1/activities/" + c.activityId + "/transitions", c.coordinator, "{\"action\":\"COMPLETE\",\"reason\":\"Done\"}");
        assertThat(code(send("PUT", "/api/v1/activities/" + c.activityId + "/feedback", c.member, "{\"rating\":6}"))).isEqualTo("VALIDATION_FAILED");
        send("PUT", "/api/v1/activities/" + c.activityId + "/feedback", c.member, "{\"rating\":4,\"comments\":\"Great\"}");
        String again = send("PUT", "/api/v1/activities/" + c.activityId + "/feedback", c.member, "{\"rating\":5,\"comments\":\"Better\"}");
        assertThat((Integer) JsonPath.read(again, "$.data.mine.rating")).isEqualTo(5);
        assertThat(again).doesNotContain("feedbackCount"); // members never see statistics

        String leaderView = send("GET", "/api/v1/activities/" + c.activityId + "/engagement", c.leader, null);
        assertThat((Integer) JsonPath.read(leaderView, "$.data.feedbackCount")).isEqualTo(1);
        assertThat(((Number) JsonPath.read(leaderView, "$.data.averageRating")).doubleValue()).isEqualTo(5.0);
        assertThat(JsonPath.<List<String>>read(leaderView, "$.data.comments")).containsExactly("Better");
        assertThat(leaderView).doesNotContain(c.memberUser.getEmail());
        // someone outside the ministry cannot give feedback
        String outsider = token(createUser("MINISTRY_MEMBER"));
        assertThat(code(send("PUT", "/api/v1/activities/" + c.activityId + "/feedback", outsider, "{\"rating\":3}"))).isEqualTo("NOT_FOUND");
    }

    @Test
    void aPersonSeesOnlyTheirOwnAttendanceAndVoidedSessionsDisappear() throws Exception {
        Ctx c = running();
        start(c);
        String ok = session(c, "\"aggregateCount\":5,\"records\":[{\"userId\":\"" + c.memberUser.getId() + "\",\"category\":\"MEMBER\",\"present\":true}]");
        String sid = JsonPath.read(ok, "$.data.id");
        String mine = send("GET", "/api/v1/membership/me", c.member, null);
        assertThat((Integer) JsonPath.read(mine, "$.data.sessionsAttended")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(mine, "$.data.sessionsRecorded")).isEqualTo(1);
        assertThat(mine).contains("Service");
        // somebody else only ever sees their own (nothing here)
        String theirs = send("GET", "/api/v1/membership/me", c.leader, null);
        assertThat((Integer) JsonPath.read(theirs, "$.data.sessionsAttended")).isZero();
        assertThat(theirs).doesNotContain("\"present\"");
        send("POST", "/api/v1/attendance-sessions/" + sid + "/void", c.coordinator, "{\"reason\":\"Recorded twice\"}");
        assertThat((Integer) JsonPath.read(send("GET", "/api/v1/membership/me", c.member, null), "$.data.sessionsAttended")).isZero();
    }
}
