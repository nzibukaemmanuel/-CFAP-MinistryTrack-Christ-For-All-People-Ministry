package com.cfap.ministrytrack.finance;

import static org.assertj.core.api.Assertions.assertThat;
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

class FinanceApiTest extends IntegrationTestBase {
    private record Ctx(String pastor, String leader, String coordinator, String admin, String activityId, String ministryId) { }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }

    private String code(String body) { return JsonPath.read(body, "$.code"); }

    /** An approved activity whose ministry has a leader and an assigned coordinator. */
    private Ctx approvedActivity() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER"), coordU = createUser("ACTIVITY_COORDINATOR");
        String pastor = token(pastorU), leader = token(leaderU);
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"F-" + UUID.randomUUID() + "\"}"), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(send("GET", "/api/v1/activity-categories", leader, null), "$.data[0].id");
        Instant start = Instant.now().plus(10, ChronoUnit.DAYS);
        String id = JsonPath.read(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat
                + "\",\"title\":\"Outreach\",\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\"}"), "$.data.summary.id");
        send("POST", "/api/v1/activities/" + id + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        send("POST", "/api/v1/activities/" + id + "/decision", pastor, "{\"decision\":\"APPROVED\"}");
        send("POST", "/api/v1/ministries/" + mid + "/members", leader, "{\"userId\":\"" + coordU.getId() + "\",\"memberRole\":\"MEMBER\"}");
        send("POST", "/api/v1/activities/" + id + "/assignments", leader, "{\"userId\":\"" + coordU.getId() + "\",\"role\":\"COORDINATOR\"}");
        return new Ctx(pastor, leader, token(coordU), token(createUser("SYSTEM_ADMIN")), id, mid);
    }

    private String approvedBudget(Ctx c, String amount) throws Exception {
        String bid = JsonPath.read(send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.leader,
                "{\"requestedAmount\":" + amount + ",\"justification\":\"Food and transport\"}"), "$.data.id");
        send("POST", "/api/v1/budgets/" + bid + "/submit", c.leader, null);
        send("POST", "/api/v1/budgets/" + bid + "/decision", c.pastor, "{\"outcome\":\"APPROVE\"}");
        return bid;
    }

    private String categoryId(Ctx c) throws Exception { return JsonPath.read(send("GET", "/api/v1/expense-categories", c.coordinator, null), "$.data[0].id"); }

    private String spend(Ctx c, String amount, String extra) throws Exception {
        return send("POST", "/api/v1/activities/" + c.activityId + "/expenditures", c.coordinator, "{\"categoryId\":\"" + categoryId(c) + "\",\"amount\":" + amount
                + ",\"spentOn\":\"" + LocalDate.now() + "\",\"description\":\"Lunch\"" + (extra == null ? "" : "," + extra) + "}");
    }

    private double num(String body, String path) { return ((Number) JsonPath.read(body, path)).doubleValue(); }

    private int receipt(String method, String expId, String token, byte[] bytes, String name) throws Exception {
        if (method.equals("GET")) return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/expenditures/" + expId + "/receipt")
                .header("Authorization", bearer(token))).andReturn().getResponse().getStatus();
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/expenditures/" + expId + "/receipt")
                .file(new org.springframework.mock.web.MockMultipartFile("file", name, "application/octet-stream", bytes)).header("Authorization", bearer(token))).andReturn().getResponse().getStatus();
    }

    @Test
    void receiptsAreAttachedOnceByTheRecorderAndHiddenFromTheAdministrator() throws Exception {
        Ctx c = approvedActivity();
        approvedBudget(c, "50000");
        String exp = JsonPath.read(spend(c, "1000", null), "$.data.id");
        byte[] pdf = "%PDF-1.4 receipt".getBytes();
        assertThat(receipt("POST", exp, c.admin, pdf, "r.pdf")).as("admin has no EXPENDITURE_RECORD").isEqualTo(403);
        assertThat(receipt("POST", exp, c.leader, pdf, "r.pdf")).as("leader is not the recorder").isEqualTo(403);
        assertThat(receipt("POST", exp, c.coordinator, "MZ".getBytes(), "r.pdf")).isEqualTo(415);
        assertThat(receipt("POST", exp, c.coordinator, pdf, "r.pdf")).isEqualTo(200);
        assertThat(receipt("POST", exp, c.coordinator, pdf, "again.pdf")).as("never replaced").isEqualTo(409);
        assertThat(receipt("GET", exp, c.admin, null, null)).isEqualTo(403);
        assertThat(receipt("GET", exp, c.leader, null, null)).isEqualTo(200);
        assertThat(receipt("GET", exp, c.coordinator, null, null)).isEqualTo(200);
        String list = send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.coordinator, null);
        assertThat(list).contains("\"receiptName\":\"r.pdf\"");
    }

    @Test
    void budgetLifecycleSpendingOverspendAndVoidKeepTotalsCorrect() throws Exception {
        Ctx c = approvedActivity();
        assertThat(code(spend(c, "100", null))).isEqualTo("NO_APPROVED_BUDGET");

        String created = send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.leader, "{\"requestedAmount\":90000.50,\"justification\":\"Food\"}");
        String bid = JsonPath.read(created, "$.data.id");
        assertThat((String) JsonPath.read(created, "$.data.status")).isEqualTo("DRAFT");
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.leader, "{\"requestedAmount\":1,\"justification\":\"again\"}"))).isEqualTo("BUDGET_EXISTS");
        send("PUT", "/api/v1/budgets/" + bid, c.leader, "{\"requestedAmount\":100000,\"justification\":\"Food and transport\"}");
        assertThat(code(send("POST", "/api/v1/budgets/" + bid + "/decision", c.pastor, "{\"outcome\":\"APPROVE\"}"))).isEqualTo("NOT_SUBMITTED");
        send("POST", "/api/v1/budgets/" + bid + "/submit", c.leader, null);
        assertThat(code(send("PUT", "/api/v1/budgets/" + bid, c.leader, "{\"requestedAmount\":5,\"justification\":\"x\"}"))).isEqualTo("BUDGET_LOCKED");
        // the requester cannot approve; the pastor approves a lower amount
        assertThat(code(send("POST", "/api/v1/budgets/" + bid + "/decision", c.leader, "{\"outcome\":\"APPROVE\"}"))).isEqualTo("ACCESS_DENIED");
        String ok = send("POST", "/api/v1/budgets/" + bid + "/decision", c.pastor, "{\"outcome\":\"APPROVE\",\"approvedAmount\":80000,\"comments\":\"Trimmed\"}");
        assertThat((String) JsonPath.read(ok, "$.data.status")).isEqualTo("APPROVED");

        assertThat((String) JsonPath.read(spend(c, "50000", "\"paymentReference\":\"R-1\""), "$.data.categoryName")).isNotBlank();
        String sum = send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.leader, null);
        assertThat(num(sum, "$.data.approved")).isEqualTo(80000.0);
        assertThat(num(sum, "$.data.spent")).isEqualTo(50000.0);
        assertThat(num(sum, "$.data.remaining")).isEqualTo(30000.0);
        assertThat((String) JsonPath.read(sum, "$.data.currency")).isEqualTo("RWF");

        // going over the budget needs an explanation
        assertThat(code(spend(c, "40000", null))).isEqualTo("OVERSPEND_EXPLANATION_REQUIRED");
        String over = spend(c, "40000", "\"overspendExplanation\":\"Prices rose\"");
        String overId = JsonPath.read(over, "$.data.id");
        sum = send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.pastor, null);
        assertThat((Boolean) JsonPath.read(sum, "$.data.overspent")).isTrue();
        assertThat(num(sum, "$.data.remaining")).isEqualTo(-10000.0);

        // voiding needs a reason, is allowed once, and drops the amount from the totals without deleting it
        assertThat(code(send("POST", "/api/v1/expenditures/" + overId + "/void", c.coordinator, "{\"reason\":\"\"}"))).isEqualTo("VALIDATION_FAILED");
        send("POST", "/api/v1/expenditures/" + overId + "/void", c.coordinator, "{\"reason\":\"Duplicate entry\"}");
        assertThat(code(send("POST", "/api/v1/expenditures/" + overId + "/void", c.coordinator, "{\"reason\":\"again\"}"))).isEqualTo("ALREADY_VOIDED");
        sum = send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.leader, null);
        assertThat(num(sum, "$.data.spent")).isEqualTo(50000.0);
        assertThat((List<?>) JsonPath.read(sum, "$.data.expenditures")).hasSize(2);

        String ministry = send("GET", "/api/v1/ministries/" + c.ministryId + "/finance", c.leader, null);
        assertThat(num(ministry, "$.data.approved")).isEqualTo(80000.0);
        assertThat(num(ministry, "$.data.spent")).isEqualTo(50000.0);
        assertThat((List<?>) JsonPath.read(ministry, "$.data.activities")).hasSize(1);
    }

    @Test
    void rejectionNeedsCommentsAndAllowsANewRequest() throws Exception {
        Ctx c = approvedActivity();
        String bid = JsonPath.read(send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.leader, "{\"requestedAmount\":500,\"justification\":\"x\"}"), "$.data.id");
        send("POST", "/api/v1/budgets/" + bid + "/submit", c.leader, null);
        assertThat(code(send("POST", "/api/v1/budgets/" + bid + "/decision", c.pastor, "{\"outcome\":\"REJECT\"}"))).isEqualTo("COMMENTS_REQUIRED");
        String r = send("POST", "/api/v1/budgets/" + bid + "/decision", c.pastor, "{\"outcome\":\"REJECT\",\"comments\":\"Too high\"}");
        assertThat((String) JsonPath.read(r, "$.data.status")).isEqualTo("REJECTED");
        String again = send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.leader, "{\"requestedAmount\":300,\"justification\":\"Lower\"}");
        assertThat((String) JsonPath.read(again, "$.data.status")).isEqualTo("DRAFT");
        // both requests stay on record
        assertThat((List<?>) JsonPath.read(send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.leader, null), "$.data.budgets")).hasSize(2);
        String queue = send("GET", "/api/v1/budgets?status=REJECTED", c.pastor, null);
        assertThat((Integer) JsonPath.read(queue, "$.data.totalItems")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void financeIsHiddenFromTheAdministratorAndOutsidersAndRoleLimitsApply() throws Exception {
        Ctx c = approvedActivity();
        String bid = approvedBudget(c, "1000");
        // the System Administrator has no finance access at all
        assertThat(code(send("GET", "/api/v1/activities/" + c.activityId + "/finance", c.admin, null))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/finance", c.admin, null))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("GET", "/api/v1/budgets", c.admin, null))).isEqualTo("ACCESS_DENIED");
        // a leader of another ministry cannot see this activity
        String otherLeader = token(createUser("MINISTRY_LEADER"));
        assertThat(code(send("GET", "/api/v1/activities/" + c.activityId + "/finance", otherLeader, null))).isEqualTo("NOT_FOUND");
        assertThat(code(send("GET", "/api/v1/ministries/" + c.ministryId + "/finance", otherLeader, null))).isEqualTo("ACCESS_DENIED");
        // role limits: coordinators cannot request or decide budgets, leaders cannot record spending
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/budgets", c.coordinator, "{\"requestedAmount\":1,\"justification\":\"x\"}"))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("POST", "/api/v1/budgets/" + bid + "/decision", c.coordinator, "{\"outcome\":\"APPROVE\"}"))).isEqualTo("ACCESS_DENIED");
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/expenditures", c.leader,
                "{\"categoryId\":\"" + categoryId(c) + "\",\"amount\":10,\"spentOn\":\"" + LocalDate.now() + "\",\"description\":\"x\"}"))).isEqualTo("ACCESS_DENIED");
        // a coordinator who is not assigned to this activity cannot record against it
        String stranger = token(createUser("ACTIVITY_COORDINATOR"));
        assertThat(code(send("POST", "/api/v1/activities/" + c.activityId + "/expenditures", stranger,
                "{\"categoryId\":\"" + categoryId(c) + "\",\"amount\":10,\"spentOn\":\"" + LocalDate.now() + "\",\"description\":\"x\"}"))).isEqualTo("NOT_FOUND");
        // amounts must be positive
        assertThat(code(spend(c, "0", null))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(spend(c, "-5", null))).isEqualTo("VALIDATION_FAILED");
    }
}
