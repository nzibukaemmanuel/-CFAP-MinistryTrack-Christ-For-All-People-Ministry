package com.cfap.ministrytrack.portal;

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

class PortalApiTest extends IntegrationTestBase {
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
    void visitorsSeeOnlyPublishedContentAndStaffControlWhatIsShown() throws Exception {
        String admin = token(createUser("SYSTEM_ADMIN")), pastor = token(createUser("PASTOR")), leader = token(createUser("MINISTRY_LEADER")), member = token(createUser("MINISTRY_MEMBER"));
        String draft = "Draft-" + UUID.randomUUID(), live = "Live-" + UUID.randomUUID(), gone = "Expired-" + UUID.randomUUID(), story = "Story-" + UUID.randomUUID();

        // only portal managers (administrator, pastor) can write; everyone else is refused
        String form = "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"x\",\"body\":\"y\"}";
        // a leader may propose, but only for a department they lead (rules in the proposal test)
        assertThat(status(send("POST", "/api/v1/portal/posts", leader, form))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/portal/posts", member, form))).isEqualTo(403);
        assertThat(status(send("POST", "/api/v1/portal/posts", null, form))).isEqualTo(401);
        assertThat(status(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"NOPE\",\"title\":\"x\",\"body\":\"y\"}"))).isEqualTo(400);

        String d = body(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"" + draft + "\",\"body\":\"not yet\"}"));
        String l = body(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"" + live + "\",\"body\":\"Service at 9\"}"));
        String e = body(send("POST", "/api/v1/portal/posts", admin, "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"" + gone + "\",\"body\":\"old\",\"expiresAt\":\"" + Instant.now().minus(1, ChronoUnit.DAYS) + "\"}"));
        String h = body(send("POST", "/api/v1/portal/posts", admin, "{\"kind\":\"HIGHLIGHT\",\"title\":\"" + story + "\",\"body\":\"God moved\"}"));
        assertThat(JsonPath.<String>read(d, "$.data.status")).isEqualTo("DRAFT");
        for (String post : new String[] {l, e, h}) assertThat(status(send("POST", "/api/v1/portal/posts/" + JsonPath.read(post, "$.data.id") + "/publish", pastor, null))).isEqualTo(200);

        // a visitor with no token sees published, unexpired content only
        String anns = body(send("GET", "/api/v1/public/portal/announcements", null, null));
        assertThat(anns).contains(live).doesNotContain(draft).doesNotContain(gone);
        assertThat(body(send("GET", "/api/v1/public/portal/highlights", null, null))).contains(story).doesNotContain(live);

        // unpublishing and archiving take a post off the portal but keep it for staff
        String liveId = JsonPath.read(l, "$.data.id");
        send("POST", "/api/v1/portal/posts/" + liveId + "/archive", pastor, null);
        assertThat(body(send("GET", "/api/v1/public/portal/announcements", null, null))).doesNotContain(live);
        assertThat(body(send("GET", "/api/v1/portal/posts?kind=ANNOUNCEMENT&status=ARCHIVED&size=100", pastor, null))).contains(live);
        assertThat(status(send("GET", "/api/v1/portal/posts", member, null))).isEqualTo(403);
    }

    @Test
    void theArchiveSearchFindsOldPostsByWordsTypeAndYearButNeverUnpublishedOnes() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String tag = "zq" + Long.toHexString(System.nanoTime());
        String old = "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"Harvest " + tag + "\",\"body\":\"Thanksgiving harvest service\",\"expiresAt\":\"" + Instant.now().minus(30, ChronoUnit.DAYS) + "\"}";
        String tale = "{\"kind\":\"HIGHLIGHT\",\"title\":\"A testimony\",\"body\":\"God healed " + tag + " completely\"}";
        String hidden = "{\"kind\":\"ANNOUNCEMENT\",\"title\":\"Secret " + tag + "\",\"body\":\"draft\"}";
        for (String form : new String[] {old, tale}) {
            String id = JsonPath.read(body(send("POST", "/api/v1/portal/posts", pastor, form)), "$.data.id");
            assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null))).isEqualTo(200);
        }
        send("POST", "/api/v1/portal/posts", pastor, hidden); // stays a draft

        // an expired announcement is gone from the news page but is still in the archive
        assertThat(body(send("GET", "/api/v1/public/portal/announcements", null, null))).doesNotContain(tag);
        String all = body(send("GET", "/api/v1/public/portal/search?q=" + tag, null, null));
        assertThat((Integer) JsonPath.read(all, "$.data.totalItems")).isEqualTo(2);
        assertThat(all).contains("Harvest").contains("A testimony").doesNotContain("Secret");
        // text in the body matches too, and every word must match
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=thanksgiving " + tag.toUpperCase(), null, null)), "$.data.totalItems")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=thanksgiving healed " + tag, null, null)), "$.data.totalItems")).isEqualTo(0);
        // type and year filters
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag + "&kind=HIGHLIGHT", null, null)), "$.data.totalItems")).isEqualTo(1);
        int year = java.time.Year.now().getValue();
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag + "&year=" + year, null, null)), "$.data.totalItems")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag + "&year=" + (year - 5), null, null)), "$.data.totalItems")).isEqualTo(0);
        assertThat(body(send("GET", "/api/v1/public/portal/search/years", null, null))).contains(String.valueOf(year));
        // wildcards typed by a visitor are literal, so they cannot be used to dump everything
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=%25", null, null)), "$.data.totalItems")).isEqualTo(0);
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=_", null, null)), "$.data.totalItems")).isEqualTo(0);
        // paging and bad input
        assertThat((List<?>) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag + "&size=1", null, null)), "$.data.items")).hasSize(1);
        assertThat(status(send("GET", "/api/v1/public/portal/search?kind=NOPE", null, null))).isEqualTo(400);
        assertThat(status(send("GET", "/api/v1/public/portal/search?year=1", null, null))).isEqualTo(400);
        // unpublishing removes a post from the archive again
        String id = JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag + "&kind=HIGHLIGHT", null, null)), "$.data.items[0].id");
        send("POST", "/api/v1/portal/posts/" + id + "/unpublish", pastor, null);
        assertThat((Integer) JsonPath.read(body(send("GET", "/api/v1/public/portal/search?q=" + tag, null, null)), "$.data.totalItems")).isEqualTo(1);
    }

    @Test
    void onlyApprovedFuturePublicEventsShowAndStaffCanHideOne() throws Exception {
        User pastorU = createUser("PASTOR"), leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(pastorU), leader = token(leaderU);
        String dept = "Portal-" + UUID.randomUUID();
        String mid = JsonPath.read(body(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"" + dept + "\",\"purpose\":\"To serve\"}")), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String cat = JsonPath.read(body(send("GET", "/api/v1/activity-categories", leader, null)), "$.data[0].id");
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS);
        String approvedTitle = "Approved-" + UUID.randomUUID(), draftTitle = "Draft-" + UUID.randomUUID();
        String approved = JsonPath.read(body(send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"" + approvedTitle
                + "\",\"location\":\"Main hall\",\"estimatedBudget\":987654,\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\"}")), "$.data.summary.id");
        send("POST", "/api/v1/activities", leader, "{\"ministryId\":\"" + mid + "\",\"categoryId\":\"" + cat + "\",\"title\":\"" + draftTitle + "\",\"startAt\":\"" + start + "\",\"endAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\"}");
        send("POST", "/api/v1/activities/" + approved + "/transitions", leader, "{\"action\":\"SUBMIT\"}");
        send("POST", "/api/v1/activities/" + approved + "/decision", pastor, "{\"decision\":\"APPROVED\"}");

        String events = body(send("GET", "/api/v1/public/portal/events", null, null));
        assertThat(events).contains(approvedTitle).contains("Main hall").doesNotContain(draftTitle);
        assertThat(events).doesNotContain("987654").doesNotContain("estimatedBudget"); // nothing financial or internal is public

        assertThat(body(send("GET", "/api/v1/public/portal/departments", null, null))).contains(dept).contains("To serve");

        assertThat(status(send("PUT", "/api/v1/portal/events/" + approved + "/visibility", leader, "{\"visible\":false}"))).isEqualTo(403);
        assertThat(status(send("PUT", "/api/v1/portal/events/" + approved + "/visibility", pastor, "{\"visible\":false}"))).isEqualTo(200);
        assertThat(body(send("GET", "/api/v1/public/portal/events", null, null))).doesNotContain(approvedTitle);
        assertThat(body(send("GET", "/api/v1/portal/events", pastor, null))).contains(approvedTitle);
        send("PUT", "/api/v1/portal/events/" + approved + "/visibility", pastor, "{\"visible\":true}");
        assertThat(body(send("GET", "/api/v1/public/portal/events", null, null))).contains(approvedTitle);
    }

    private static final byte[] PNG = realPng();

    private static byte[] realPng() {
        try {
            var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static final byte[] MP4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2', 0, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};

    private org.springframework.mock.web.MockHttpServletResponse upload(String token, String postId, String name, byte[] bytes) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/portal/posts/" + postId + "/media")
                .file(new org.springframework.mock.web.MockMultipartFile("file", name, "application/octet-stream", bytes)).param("caption", "Sunday")
                .header("Authorization", bearer(token))).andReturn().getResponse();
    }

    @Test
    void photosVideosAndRecordingsAreCheckedServedOnlyWhenPublishedAndSupportSeeking() throws Exception {
        String pastor = token(createUser("PASTOR")), leader = token(createUser("MINISTRY_LEADER"));
        String title = "Update-" + UUID.randomUUID();
        String post = body(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"UPDATE\",\"title\":\"" + title + "\",\"body\":\"Great service\"}"));
        String id = JsonPath.read(post, "$.data.id");

        assertThat(upload(leader, id, "pic.png", PNG).getStatus()).isEqualTo(404); // not their post
        assertThat(upload(pastor, id, "run.exe", PNG).getStatus()).isEqualTo(415);            // type not allowed
        assertThat(upload(pastor, id, "fake.png", MP4).getStatus()).isEqualTo(415);           // content does not match the extension
        var photo = upload(pastor, id, "pic.png", PNG);
        var video = upload(pastor, id, "clip.mp4", MP4);
        assertThat(photo.getStatus()).isEqualTo(201);
        assertThat(video.getStatus()).isEqualTo(201);
        String photoId = JsonPath.read(photo.getContentAsString(), "$.data.id"), videoId = JsonPath.read(video.getContentAsString(), "$.data.id");
        assertThat((String) JsonPath.read(video.getContentAsString(), "$.data.type")).isEqualTo("VIDEO");

        // while a draft, the public cannot reach the files; staff can preview them
        assertThat(mvc.perform(get("/api/v1/public/portal/media/" + photoId)).andReturn().getResponse().getStatus()).isEqualTo(404);
        assertThat(mvc.perform(get("/api/v1/portal/media/" + photoId).header("Authorization", bearer(pastor))).andReturn().getResponse().getStatus()).isEqualTo(200);

        send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null);
        var served = mvc.perform(get("/api/v1/public/portal/media/" + photoId)).andReturn().getResponse();
        assertThat(served.getStatus()).isEqualTo(200);
        assertThat(served.getContentType()).isEqualTo("image/png");
        var range = mvc.perform(get("/api/v1/public/portal/media/" + videoId).header("Range", "bytes=0-9")).andReturn().getResponse();
        assertThat(range.getStatus()).isEqualTo(206);                                          // video seeking works
        assertThat(range.getContentAsByteArray()).hasSize(10);
        assertThat(body(send("GET", "/api/v1/public/portal/updates", null, null))).contains(title).contains(videoId);

        // removing media keeps the record but takes it off the portal
        assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/media/" + photoId + "/remove", pastor, null))).isEqualTo(200);
        assertThat(mvc.perform(get("/api/v1/public/portal/media/" + photoId)).andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void liveLinksMustComeFromAnAcceptedServiceAndAreEmbeddedFromARebuiltAddress() throws Exception {
        String pastor = token(createUser("PASTOR"));
        String bad = "{\"kind\":\"LIVE\",\"title\":\"Live\",\"body\":\"x\",\"liveUrl\":\"https://evil.example.com/watch?v=abc\"}";
        assertThat(status(send("POST", "/api/v1/portal/posts", pastor, bad))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/portal/posts", pastor, bad.replace("https://evil.example.com/watch?v=abc", "javascript:alert(1)")))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"LIVE\",\"title\":\"Live\",\"body\":\"x\",\"liveNow\":true}"))).isEqualTo(422);

        String title = "Live-" + UUID.randomUUID();
        String good = body(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"LIVE\",\"title\":\"" + title + "\",\"body\":\"Join us\",\"liveNow\":true,\"liveUrl\":\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\"}"));
        send("POST", "/api/v1/portal/posts/" + JsonPath.read(good, "$.data.id") + "/publish", pastor, null);
        String pub = body(send("GET", "/api/v1/public/portal/updates", null, null));
        assertThat(pub).contains(title).contains("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ").contains("\"liveNow\":true");
        assertThat(pub).doesNotContain("watch?v=");      // the address typed by staff is never handed to visitors
        assertThat(LiveLinks.embed("https://vimeo.com/123456789")).contains("https://player.vimeo.com/video/123456789");
        assertThat(LiveLinks.embed("http://youtube.com/watch?v=dQw4w9WgXcQ")).isEmpty();   // https only
    }

    @Test
    void postedEventsCarryFilesAndPublishingNotifiesEveryMember() throws Exception {
        String pastor = token(createUser("PASTOR")), member = token(createUser("MINISTRY_MEMBER"));
        String title = "Conference-" + UUID.randomUUID();
        // an event needs a date
        assertThat(status(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"EVENT\",\"title\":\"" + title + "\",\"body\":\"Join us\"}"))).isEqualTo(422);
        String when = Instant.now().plus(10, ChronoUnit.DAYS).toString();
        String post = body(send("POST", "/api/v1/portal/posts", pastor, "{\"kind\":\"EVENT\",\"title\":\"" + title + "\",\"body\":\"Join us\",\"eventAt\":\"" + when + "\",\"location\":\"Main hall\"}"));
        String id = JsonPath.read(post, "$.data.id");
        // documents are accepted as files and downloaded as attachments; a fake PDF is refused
        var ok = upload(pastor, id, "programme.pdf", "%PDF-1.4 test".getBytes());
        assertThat(ok.getStatus()).isEqualTo(201);
        assertThat((String) JsonPath.read(ok.getContentAsString(), "$.data.type")).isEqualTo("FILE");
        assertThat(upload(pastor, id, "fake.pdf", PNG).getStatus()).isEqualTo(415);
        String fileId = JsonPath.read(ok.getContentAsString(), "$.data.id");
        assertThat(body(send("GET", "/api/v1/public/portal/event-posts", null, null))).doesNotContain(title);
        int before = JsonPath.<Integer>read(body(send("GET", "/api/v1/notifications/unread-count", member, null)), "$.data.count");
        send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null);
        String listed = body(send("GET", "/api/v1/public/portal/event-posts", null, null));
        assertThat(listed).contains(title).contains("Main hall");
        var download = mvc.perform(get("/api/v1/public/portal/media/" + fileId)).andReturn().getResponse();
        assertThat(download.getStatus()).isEqualTo(200);
        assertThat(download.getHeader("Content-Disposition")).startsWith("attachment");
        // every member is told, and the notification names the event
        assertThat(JsonPath.<Integer>read(body(send("GET", "/api/v1/notifications/unread-count", member, null)), "$.data.count")).isEqualTo(before + 1);
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=5", member, null))).contains("New event: " + title);
    }

    @Test
    void leadersProposeForTheirOwnDepartmentAndAReviewerDecides() throws Exception {
        var leaderU = createUser("MINISTRY_LEADER");
        String pastor = token(createUser("PASTOR")), leader = token(leaderU), other = token(createUser("MINISTRY_LEADER")), member = token(createUser("MINISTRY_MEMBER"));
        String mid = JsonPath.read(send("POST", "/api/v1/ministries", pastor, "{\"name\":\"P-" + UUID.randomUUID() + "\"}").substring(4), "$.data.id");
        send("PUT", "/api/v1/ministries/" + mid + "/leader", pastor, "{\"leaderId\":\"" + leaderU.getId() + "\"}");
        String title = "Proposal-" + UUID.randomUUID();
        String form = "{\"kind\":\"HIGHLIGHT\",\"title\":\"" + title + "\",\"body\":\"God did this\",\"ministryId\":\"" + mid + "\"}";

        assertThat(status(send("POST", "/api/v1/portal/posts", member, form))).isEqualTo(403);
        // only for a department you lead, never a live broadcast
        assertThat(status(send("POST", "/api/v1/portal/posts", other, form))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/portal/posts", leader, form.replace("HIGHLIGHT", "LIVE")))).isEqualTo(422);
        assertThat(status(send("POST", "/api/v1/portal/posts", leader, form.replace(",\"ministryId\":\"" + mid + "\"", "")))).isEqualTo(422);
        String made = body(send("POST", "/api/v1/portal/posts", leader, form));
        String id = JsonPath.read(made, "$.data.id");

        // a leader cannot publish, sees only their own posts, and others cannot see or change this one
        assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/publish", leader, null))).isEqualTo(403);
        assertThat(status(send("GET", "/api/v1/portal/events", leader, null))).isEqualTo(403);
        assertThat(body(send("GET", "/api/v1/portal/posts?size=100", leader, null))).contains(title);
        assertThat(body(send("GET", "/api/v1/portal/posts?size=100", other, null))).doesNotContain(title);
        assertThat(status(send("PUT", "/api/v1/portal/posts/" + id, other, form))).isEqualTo(404);

        // submit for review: not public, the reviewer is told, and it is locked for the author
        assertThat(upload(leader, id, "pic.png", PNG).getStatus()).isEqualTo(201);
        int before = JsonPath.<Integer>read(body(send("GET", "/api/v1/notifications/unread-count", pastor, null)), "$.data.count");
        assertThat((String) JsonPath.read(body(send("POST", "/api/v1/portal/posts/" + id + "/submit", leader, null)), "$.data.status")).isEqualTo("PENDING");
        assertThat(JsonPath.<Integer>read(body(send("GET", "/api/v1/notifications/unread-count", pastor, null)), "$.data.count")).isGreaterThan(before);
        assertThat(body(send("GET", "/api/v1/public/portal/highlights", null, null))).doesNotContain(title);
        assertThat(status(send("PUT", "/api/v1/portal/posts/" + id, leader, form))).isEqualTo(422);

        // the reviewer sends it back with a reason; the author sees it and can edit again
        assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/return", pastor, "{\"note\":\"\"}"))).isEqualTo(400);
        String back = body(send("POST", "/api/v1/portal/posts/" + id + "/return", pastor, "{\"note\":\"Please add the date\"}"));
        assertThat((String) JsonPath.read(back, "$.data.status")).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(back, "$.data.reviewNote")).isEqualTo("Please add the date");
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=5", leader, null))).contains("Your portal post was returned");
        assertThat(status(send("PUT", "/api/v1/portal/posts/" + id, leader, form))).isEqualTo(200);

        // resubmit, then the reviewer publishes: it goes public and the author is told
        send("POST", "/api/v1/portal/posts/" + id + "/submit", leader, null);
        assertThat(status(send("POST", "/api/v1/portal/posts/" + id + "/publish", pastor, null))).isEqualTo(200);
        assertThat(body(send("GET", "/api/v1/public/portal/highlights", null, null))).contains(title);
        assertThat(body(send("GET", "/api/v1/notifications?unreadOnly=true&size=10", leader, null))).contains("Your portal post is live");
    }
}
