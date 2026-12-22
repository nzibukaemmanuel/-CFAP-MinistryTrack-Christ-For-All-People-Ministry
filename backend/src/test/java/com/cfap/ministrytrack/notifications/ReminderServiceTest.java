package com.cfap.ministrytrack.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.cfap.ministrytrack.users.User;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class ReminderServiceTest extends IntegrationTestBase {
    @Autowired ReminderService reminders;

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private int unread(String token) throws Exception { return JsonPath.read(send("GET", "/api/v1/notifications/unread-count", token, null), "$.data.count"); }

    @Test
    void upcomingActivityRemindsItsOwnerOncePerDayAndOverdueReportsToo() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"R-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(1, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Soon\",\"startAt\":\""
                + start + "\",\"endAt\":\"" + start.plus(1, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        send("POST", "/api/v1/activities/" + id + "/decision", pastor, "{\"decision\":\"APPROVED\"}");

        int before = unread(leader);
        reminders.runOnce(Instant.now());
        assertThat(unread(leader)).isEqualTo(before + 1);
        reminders.runOnce(Instant.now());
        assertThat(unread(leader)).as("no duplicate on a second run the same day").isEqualTo(before + 1);

        // five days later the activity is over and no report exists
        reminders.runOnce(Instant.now().plus(5, ChronoUnit.DAYS));
        assertThat(unread(leader)).isEqualTo(before + 2);
        String list = send("GET", "/api/v1/notifications?unreadOnly=true", leader, null);
        assertThat(list).contains("Report overdue").contains("Activity starting soon");
    }

    @Test
    void overdueTasksStaleApprovalsAndOverdueCareItemsNudgeTheRightPeopleOncePerPeriod() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"T-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(30, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"Later\",\"startAt\":\""
                + start + "\",\"endAt\":\"" + start.plus(1, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}"); // waits for the pastor

        int pastorBefore = unread(pastor);
        reminders.runOnce(Instant.now().plus(4, ChronoUnit.DAYS));
        assertThat(unread(pastor)).as("approver reminded after 3 days").isGreaterThan(pastorBefore);
        int after = unread(pastor);
        reminders.runOnce(Instant.now().plus(4, ChronoUnit.DAYS));
        assertThat(unread(pastor)).as("not twice in the same week").isEqualTo(after);
        assertThat(send("GET", "/api/v1/notifications?unreadOnly=true&size=50", pastor, null)).contains("Approval waiting");

        // a care item due yesterday reminds its owner, without naming the person
        String name = "Person-" + UUID.randomUUID();
        send("POST", "/api/v1/care", pastor, "{\"kind\":\"CARE_VISIT\",\"personName\":\"" + name + "\",\"summary\":\"Visit\",\"ownerId\":\"" + pastorU.getId() + "\",\"dueOn\":\"" + java.time.LocalDate.now().minusDays(1) + "\"}");
        reminders.runOnce(Instant.now());
        String list = send("GET", "/api/v1/notifications?unreadOnly=true&size=50", pastor, null);
        assertThat(list).contains("Care item overdue").doesNotContain(name);
    }
}
