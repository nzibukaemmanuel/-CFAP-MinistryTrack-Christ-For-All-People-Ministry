package com.cfap.ministrytrack.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.cfap.ministrytrack.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

class EngagementApiTest extends IntegrationTestBase {
    @Autowired PublicGuard guard;
    @Autowired JdbcTemplate jdbc;
    @Autowired EventSignupController signups;

    @BeforeEach
    void clean() { guard.reset(); }

    private String send(String method, String path, String token, String body) throws Exception {
        var b = switch (method) { case "POST" -> post(path); case "PUT" -> put(path); default -> get(path); };
        if (token != null) b.header("Authorization", bearer(token));
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body);
        var r = mvc.perform(b).andReturn().getResponse();
        return r.getStatus() + "|" + r.getContentAsString();
    }

    private static int status(String r) { return Integer.parseInt(r.substring(0, r.indexOf('|'))); }
    private static String body(String r) { return r.substring(r.indexOf('|') + 1); }

    /** A fresh, correctly answered challenge as JSON fields. */
    private String solved() throws Exception {
        String c = body(send("GET", "/api/v1/public/challenge", null, null));
        Matcher m = Pattern.compile("(\\d+) \\+ (\\d+)").matcher(JsonPath.<String>read(c, "$.data.question"));
        assertThat(m.find()).isTrue();
        return "\"challengeToken\":\"" + JsonPath.read(c, "$.data.token") + "\",\"challengeAnswer\":\"" + (Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2))) + "\"";
    }

    private String publishedEvent(String pastor) throws Exception {
        String f = "{\"kind\":\"EVENT\",\"title\":\"Revival " + UUID.randomUUID() + "\",\"body\":\"Come\",\"eventAt\":\"" + Instant.now().plusSeconds(86400 * 5) + "\"}";
        String id = JsonPath.read(body(send("POST", "/api/v1/portal/posts", pastor, f)), "$.data.id");
        assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null))).isEqualTo(200);
        return id;
    }

    @Test
    void aSignUpNeedsTheSumConsentAndAValidContactAndIsKeptOnlyForAMonthAfterTheEvent() throws Exception {
        String pastor = token(createUser("PASTOR")), member = token(createUser("MINISTRY_MEMBER"));
        String event = publishedEvent(pastor);
        String url = "/api/v1/public/portal/event-posts/" + event + "/signup";
        String who = "\"name\":\"Alice\",\"contact\":\"alice@example.org\",\"guests\":2,\"consent\":true";

        assertThat(status(send("POST", url, null, "{" + who + "}"))).isEqualTo(400); // no challenge at all
        assertThat(status(send("POST", url, null, "{" + who + ",\"challengeToken\":\"1.a.b\",\"challengeAnswer\":\"5\"}"))).isEqualTo(400);
        assertThat(status(send("POST", url, null, "{" + who + "," + solved() + ",\"website\":\"http://spam\"}"))).isEqualTo(400); // honeypot
        assertThat(status(send("POST", url, null, "{\"name\":\"Alice\",\"contact\":\"alice@example.org\",\"guests\":2,\"consent\":false," + solved() + "}"))).isEqualTo(422);
        assertThat(status(send("POST", url, null, "{\"name\":\"Alice\",\"contact\":\"not a contact\",\"guests\":2,\"consent\":true," + solved() + "}"))).isEqualTo(422);
        assertThat(status(send("POST", url, null, "{\"name\":\"Alice\",\"contact\":\"alice@example.org\",\"guests\":11,\"consent\":true," + solved() + "}"))).isEqualTo(400);

        guard.reset(); // the failed attempts above also count towards the limit
        // a sum can be used once
        String sum = solved();
        assertThat(status(send("POST", url, null, "{" + who + "," + sum + "}"))).isEqualTo(201);
        assertThat(status(send("POST", url, null, "{\"name\":\"Bob\",\"contact\":\"bob@example.org\",\"guests\":1,\"consent\":true," + sum + "}"))).isEqualTo(400);

        // signing up again with the same contact updates, it does not double-count
        assertThat(status(send("POST", url, null, "{\"name\":\"Alice A\",\"contact\":\"ALICE@example.org\",\"guests\":3,\"consent\":true," + solved() + "}"))).isEqualTo(201);
        assertThat(status(send("POST", url, null, "{\"name\":\"Bob\",\"contact\":\"+250 788 123 456\",\"guests\":1,\"consent\":true," + solved() + "}"))).isEqualTo(201);
        assertThat(body(send("GET", "/api/v1/public/portal/signup-counts", null, null))).contains("\"" + event + "\":2");

        // only people who look after the event read names and contacts
        String list = body(send("GET", "/api/v1/portal/signups?postId=" + event, pastor, null));
        assertThat((Integer) JsonPath.read(list, "$.data.guests")).isEqualTo(4);
        assertThat(list).contains("Alice A").contains("alice@example.org").contains("+250788123456");
        assertThat(status(send("GET", "/api/v1/portal/signups?postId=" + event, member, null))).isEqualTo(404);
        assertThat(status(send("GET", "/api/v1/portal/signups?postId=" + event, null, null))).isEqualTo(401);

        // 30 days after the event the details are blanked but the head-count stays
        jdbc.update("update portal_posts set event_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(86400L * 40)), UUID.fromString(event));
        signups.purge();
        String after = body(send("GET", "/api/v1/portal/signups?postId=" + event, pastor, null));
        assertThat((Integer) JsonPath.read(after, "$.data.people")).isEqualTo(2);
        assertThat(after).doesNotContain("Alice").doesNotContain("alice@example.org").doesNotContain("788");
        // and nobody can sign up for a past event
        assertThat(status(send("POST", url, null, "{" + who + "," + solved() + "}"))).isEqualTo(404);
    }

    @Test
    void signUpsAreLimitedPerAddress() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String event = publishedEvent(pastor);
        int last = 0;
        for (int i = 0; i < 7; i++)
            last = status(send("POST", "/api/v1/public/portal/event-posts/" + event + "/signup", null,
                    "{\"name\":\"P" + i + "\",\"contact\":\"p" + i + "@example.org\",\"guests\":1,\"consent\":true," + solved() + "}"));
        assertThat(last).isEqualTo(429);
    }

    @Test
    void prayerRequestsAreReadableOnlyByThePrayerTeamAndClosingClearsTheContact() throws Exception {
        String pastor = token(createUser("PASTOR")), member = token(createUser("MINISTRY_MEMBER")), admin = token(createUser("SYSTEM_ADMIN"));
        String text = "Please pray for my mother " + UUID.randomUUID();
        assertThat(status(send("POST", "/api/v1/public/portal/prayer", null, "{\"request\":\"" + text + "\",\"consent\":true," + solved() + "}"))).isEqualTo(201); // anonymous is fine
        assertThat(status(send("POST", "/api/v1/public/portal/prayer", null, "{\"request\":\"x\",\"consent\":false," + solved() + "}"))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/public/portal/prayer", null, "{\"request\":\"x\",\"consent\":true}"))).isEqualTo(400);
        assertThat(status(send("POST", "/api/v1/public/portal/prayer", null, "{\"name\":\"Jo\",\"contact\":\"jo@example.org\",\"request\":\"" + text + " two\",\"consent\":true," + solved() + "}"))).isEqualTo(201);

        assertThat(status(send("GET", "/api/v1/prayer", member, null))).isEqualTo(403);
        assertThat(status(send("GET", "/api/v1/prayer", null, null))).isEqualTo(401);
        String list = body(send("GET", "/api/v1/prayer?status=NEW&size=50", pastor, null));
        assertThat(list).contains(text).contains("jo@example.org");
        String id = JsonPath.<java.util.List<String>>read(body(send("GET", "/api/v1/prayer?status=NEW&size=50", admin, null)), "$.data.items[?(@.contact=='jo@example.org')].id").get(0);
        assertThat(status(send("PUT", "/api/v1/prayer/" + id, pastor, "{\"status\":\"PRAYING\",\"note\":\"Team is praying\"}"))).isEqualTo(200);
        assertThat(status(send("PUT", "/api/v1/prayer/" + id, pastor, "{\"status\":\"WHATEVER\"}"))).isEqualTo(400);
        assertThat(status(send("PUT", "/api/v1/prayer/" + id, pastor, "{\"status\":\"CLOSED\"}"))).isEqualTo(200);
        assertThat(body(send("GET", "/api/v1/prayer?status=CLOSED&size=50", pastor, null))).contains(text).doesNotContain("jo@example.org");

        // the notification says only that a request arrived, never what it says
        String notes = body(send("GET", "/api/v1/notifications?size=50", pastor, null));
        assertThat(notes).doesNotContain(text);
    }

    @Test
    void registrationNeedsApprovalAndNeverRevealsWhetherAnEmailIsTaken() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN")), member = token(createUser("MINISTRY_MEMBER"));
        String email = "new-" + UUID.randomUUID() + "@example.org";
        String form = "{\"firstName\":\"New\",\"lastName\":\"Member\",\"email\":\"" + email + "\",\"password\":\"Welcome12345\",\"consent\":true,";
        assertThat(status(send("POST", "/api/v1/public/register", null, form.replace("Welcome12345", "weak") + solved() + "}"))).isEqualTo(400);
        assertThat(status(send("POST", "/api/v1/public/register", null, form + solved() + "}"))).isEqualTo(202);

        // cannot sign in yet, and is told why
        String login = send("POST", "/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"Welcome12345\"}");
        assertThat(status(login)).isEqualTo(403);
        assertThat(body(login)).contains("REGISTRATION_PENDING");

        // the same answer for an email that already exists, and no second account
        assertThat(status(send("POST", "/api/v1/public/register", null, form + solved() + "}"))).isEqualTo(202);
        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Long.class, email)).isEqualTo(1L);

        // only account managers see and decide
        assertThat(status(send("GET", "/api/v1/registrations", member, null))).isEqualTo(403);
        String list = body(send("GET", "/api/v1/registrations", admin, null));
        assertThat(list).contains(email);
        String id = JsonPath.<java.util.List<String>>read(list, "$.data[?(@.email=='" + email + "')].userId").get(0);
        assertThat(status(send("POST", "/api/v1/registrations/" + id + "/decision", member, "{\"decision\":\"APPROVE\"}"))).isEqualTo(403);
        assertThat(status(send("POST", "/api/v1/registrations/" + id + "/decision", admin, "{\"decision\":\"APPROVE\"}"))).isEqualTo(200);
        assertThat(status(send("POST", "/api/v1/registrations/" + id + "/decision", admin, "{\"decision\":\"APPROVE\"}"))).isEqualTo(404); // already decided
        assertThat(status(send("POST", "/api/v1/auth/login", null, "{\"email\":\"" + email + "\",\"password\":\"Welcome12345\"}"))).isEqualTo(200);
        // an ordinary member account gets no staff permissions from registering
        assertThat(jdbc.queryForObject("select count(*) from user_roles ur join roles r on r.id = ur.role_id join users u on u.id = ur.user_id where u.email = ? and r.code <> 'MINISTRY_MEMBER'", Long.class, email)).isEqualTo(0L);
    }

    @Test
    void sermonsAreBrowsableBySeriesAndSpeakerAndVisitDetailsComeFromSettings() throws Exception {
        String pastor = token(createUser("PASTOR")), admin = token(createUser("SYSTEM_ADMIN"));
        String series = "Faith-" + UUID.randomUUID().toString().substring(0, 8);
        String f = "{\"kind\":\"SERMON\",\"title\":\"Walking by faith\",\"body\":\"Notes\",\"series\":\"" + series + "\",\"speaker\":\"Pastor Jean\"}";
        String id = JsonPath.read(body(send("POST", "/api/v1/portal/posts", pastor, f)), "$.data.id");
        assertThat(body(send("GET", "/api/v1/public/portal/sermons?series=" + series, null, null))).doesNotContain("Walking"); // draft
        send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null);
        String r = body(send("GET", "/api/v1/public/portal/sermons?series=" + series + "&speaker=Pastor Jean", null, null));
        assertThat((Integer) JsonPath.read(r, "$.data.totalItems")).isEqualTo(1);
        assertThat(body(send("GET", "/api/v1/public/portal/sermons/facets", null, null))).contains(series).contains("Pastor Jean");
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/sermons?series=nothing-" + series, null, null)), "$.data.totalItems")).isEqualTo(0);
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?kind=SERMON&q=faith", null, null)), "$.data.totalItems")).isGreaterThanOrEqualTo(1);

        // visit details: administrator sets them, an http map link is refused
        String s = body(send("GET", "/api/v1/settings", admin, null));
        String base = "\"appName\":\"" + JsonPath.read(s, "$.data.appName") + "\",\"churchName\":\"" + JsonPath.read(s, "$.data.churchName") + "\",\"churchAbbreviation\":\"" + JsonPath.read(s, "$.data.churchAbbreviation")
                + "\",\"primaryColor\":\"" + JsonPath.read(s, "$.data.primaryColor") + "\",\"accentColor\":\"" + JsonPath.read(s, "$.data.accentColor") + "\",\"currency\":\"" + JsonPath.read(s, "$.data.currency") + "\"";
        assertThat(status(send("PUT", "/api/v1/settings", admin, "{" + base + ",\"mapUrl\":\"http://maps.example.org/x\"}"))).isEqualTo(422);
        assertThat(status(send("PUT", "/api/v1/settings", admin, "{" + base + ",\"address\":\"KG 1 Ave, Kigali\",\"serviceTimes\":\"Sunday 9:00\",\"mapUrl\":\"https://maps.example.org/x\",\"phone\":\"+250788000000\"}"))).isEqualTo(200);
        String v = body(send("GET", "/api/v1/public/portal/visit", null, null));
        assertThat(v).contains("KG 1 Ave, Kigali").contains("Sunday 9:00").contains("https://maps.example.org/x");
    }
}
