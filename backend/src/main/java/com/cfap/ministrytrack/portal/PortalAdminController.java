package com.cfap.ministrytrack.portal;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.documents.FileStorage;
import com.cfap.ministrytrack.portal.PortalPosts.MediaDto;
import com.cfap.ministrytrack.portal.PortalPosts.PostDto;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Staff side of the members portal: write posts (announcements, highlights, activity updates, live broadcasts), attach photos, videos and
 * recordings, publish or archive them, and choose which events are shown. Nothing is deleted: posts are archived, media is marked removed.
 */
@RestController
@RequestMapping("/api/v1/portal")
@PreAuthorize("hasAnyAuthority('PORTAL_MANAGE', 'PORTAL_PROPOSE')")
@Tag(name = "Members portal (staff)")
public class PortalAdminController {
    public record PostForm(@NotNull @Pattern(regexp = "ANNOUNCEMENT|HIGHLIGHT|UPDATE|LIVE|EVENT|SERMON") String kind, @NotBlank @Size(max = 150) String title,
                           @NotBlank @Size(max = 4000) String body, UUID ministryId, UUID activityId, Instant expiresAt,
                           @Size(max = 500) String liveUrl, Boolean liveNow, Instant eventAt, @Size(max = 200) String location,
                           @Size(max = 120) String series, @Size(max = 120) String speaker) { }
    public record EventRow(UUID id, String title, String department, String status, Instant startAt, Instant endAt, boolean visible) { }
    public record Visibility(@NotNull Boolean visible) { }

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final PortalPosts posts;
    private final FileStorage storage;
    private final com.cfap.ministrytrack.notifications.Notifier notifier;

    public PortalAdminController(JdbcTemplate jdbc, AuditService audit, PortalPosts posts, FileStorage storage, com.cfap.ministrytrack.notifications.Notifier notifier) {
        this.jdbc = jdbc; this.audit = audit; this.posts = posts; this.storage = storage; this.notifier = notifier;
    }

    @GetMapping("/posts")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<PostDto>> list(@RequestParam(required = false) String kind, @RequestParam(required = false) String status,
                                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        int s = Math.min(Math.max(size, 1), 100), p = Math.max(page, 0);
        StringBuilder where = new StringBuilder("where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!manager()) { where.append(" and p.created_by = ?"); args.add(me()); }
        if (kind != null && !kind.isBlank()) { where.append(kind.contains(",") ? " and p.kind in (" + String.join(",", java.util.Arrays.stream(kind.split(",")).map(k -> "?").toList()) + ")" : " and p.kind = ?");
            for (String k : kind.split(",")) args.add(k.trim()); }
        if (status != null && !status.isBlank()) { where.append(" and p.status = ?"); args.add(status); }
        long total = jdbc.queryForObject("select count(*) from portal_posts p " + where, Long.class, args.toArray());
        List<Object> a2 = new ArrayList<>(args);
        a2.add(s); a2.add(p * s);
        List<PostDto> rows = posts.find(where.toString(), a2, "order by p.created_at desc limit ? offset ?", true);
        return ApiResponse.ok(new PageResponse<>(rows, p, s, total, (int) Math.ceil(total / (double) s)));
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<PostDto> create(@Valid @RequestBody PostForm f) {
        check(f);
        proposerRules(f);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into portal_posts (id, kind, title, body, ministry_id, activity_id, expires_at, live_url, live_now, created_by, event_at, location, series, speaker) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, f.kind(), f.title().trim(), f.body().trim(), f.ministryId(), f.activityId(), f.expiresAt() == null ? null : Timestamp.from(f.expiresAt()),
                blank(f.liveUrl()), Boolean.TRUE.equals(f.liveNow()), SecurityUtils.currentUserId().orElseThrow(),
                f.eventAt() == null ? null : Timestamp.from(f.eventAt()), blank(f.location()), blank(f.series()), blank(f.speaker()));
        audit.record("PORTAL_POST_CREATED", "PORTAL_POST", id, f.kind());
        return ApiResponse.ok(posts.one(id, true));
    }

    @PutMapping("/posts/{id}")
    @Transactional
    public ApiResponse<PostDto> update(@PathVariable UUID id, @Valid @RequestBody PostForm f) {
        check(f);
        editable(id);
        proposerRules(f);
        int n = jdbc.update("update portal_posts set kind = ?, title = ?, body = ?, ministry_id = ?, activity_id = ?, expires_at = ?, live_url = ?, live_now = ?, updated_at = ?, event_at = ?, location = ?, series = ?, speaker = ? where id = ?",
                f.kind(), f.title().trim(), f.body().trim(), f.ministryId(), f.activityId(), f.expiresAt() == null ? null : Timestamp.from(f.expiresAt()),
                blank(f.liveUrl()), Boolean.TRUE.equals(f.liveNow()), Timestamp.from(Instant.now()),
                f.eventAt() == null ? null : Timestamp.from(f.eventAt()), blank(f.location()), blank(f.series()), blank(f.speaker()), id);
        if (n == 0) throw new NotFoundException("Post not found");
        audit.record("PORTAL_POST_UPDATED", "PORTAL_POST", id, null);
        return ApiResponse.ok(posts.one(id, true));
    }

    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @PostMapping("/posts/{id}/publish")
    @Transactional
    public ApiResponse<PostDto> publish(@PathVariable UUID id) { return ApiResponse.ok(setStatus(id, "PUBLISHED", "PORTAL_POST_PUBLISHED")); }

    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @PostMapping("/posts/{id}/unpublish")
    @Transactional
    public ApiResponse<PostDto> unpublish(@PathVariable UUID id) { return ApiResponse.ok(setStatus(id, "DRAFT", "PORTAL_POST_UNPUBLISHED")); }

    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @PostMapping("/posts/{id}/archive")
    @Transactional
    public ApiResponse<PostDto> archive(@PathVariable UUID id) {
        jdbc.update("update portal_posts set live_now = false where id = ?", id);
        return ApiResponse.ok(setStatus(id, "ARCHIVED", "PORTAL_POST_ARCHIVED"));
    }

    /** A proposer sends a draft to the reviewers. */
    @PostMapping("/posts/{id}/submit")
    @Transactional
    public ApiResponse<PostDto> submit(@PathVariable UUID id) {
        editable(id);
        PostDto p = posts.one(id, true);
        if (p.media().isEmpty() && p.body().isBlank()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "POST_EMPTY", "Add some text or media before sending for review");
        jdbc.update("update portal_posts set status = 'PENDING', review_note = null, updated_at = ? where id = ?", Timestamp.from(Instant.now()), id);
        audit.record("PORTAL_POST_SUBMITTED", "PORTAL_POST", id, null);
        notifier.toPermission("PORTAL_MANAGE", me(), "PORTAL_PROPOSAL", "Portal post awaiting review", p.title(), "PORTAL_POST", id);
        return ApiResponse.ok(posts.one(id, true));
    }

    public record ReturnForm(@NotBlank @Size(max = 500) String note) { }

    /** A reviewer sends a proposal back to its author with a reason. */
    @PostMapping("/posts/{id}/return")
    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @Transactional
    public ApiResponse<PostDto> sendBack(@PathVariable UUID id, @Valid @RequestBody ReturnForm f) {
        PostDto p = posts.one(id, true);
        if (p == null) throw new NotFoundException("Post not found");
        if (!"PENDING".equals(p.status())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_PENDING", "Only a post waiting for review can be sent back");
        jdbc.update("update portal_posts set status = 'DRAFT', review_note = ?, updated_at = ? where id = ?", f.note().trim(), Timestamp.from(Instant.now()), id);
        audit.record("PORTAL_POST_RETURNED", "PORTAL_POST", id, f.note().trim());
        UUID author = jdbc.queryForObject("select created_by from portal_posts where id = ?", UUID.class, id);
        notifier.toUser(author, me(), "PORTAL_RETURNED", "Your portal post was returned", p.title() + ": " + f.note().trim(), "PORTAL_POST", id);
        return ApiResponse.ok(posts.one(id, true));
    }

    // ---- media
    @PostMapping(value = "/posts/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<MediaDto> addMedia(@PathVariable UUID id, @RequestParam("file") MultipartFile file, @RequestParam(required = false) String caption) {
        String cap = blank(caption);
        if (cap != null && cap.length() > 300) cap = cap.substring(0, 300);
        editable(id);
        FileStorage.StoredMedia m = storage.storeMedia(file);
        UUID mid = UUID.randomUUID();
        jdbc.update("insert into portal_media (id, post_id, media_type, file_name, content_type, storage_key, size_bytes, caption, created_by) values (?,?,?,?,?,?,?,?,?)",
                mid, id, m.mediaType(), m.fileName(), m.contentType(), m.key(), m.size(), cap, SecurityUtils.currentUserId().orElseThrow());
        audit.record("PORTAL_MEDIA_ADDED", "PORTAL_POST", id, m.mediaType() + ": " + m.fileName());
        return ApiResponse.ok(new MediaDto(mid, m.mediaType(), m.fileName(), m.contentType(), cap, m.size()));
    }

    @PostMapping("/posts/{id}/media/{mediaId}/remove")
    @Transactional
    public ApiResponse<Void> removeMedia(@PathVariable UUID id, @PathVariable UUID mediaId) {
        editable(id);
        int n = jdbc.update("update portal_media set removed_at = ?, removed_by = ? where id = ? and post_id = ? and removed_at is null",
                Timestamp.from(Instant.now()), SecurityUtils.currentUserId().orElseThrow(), mediaId, id);
        if (n == 0) throw new NotFoundException("Media not found");
        audit.record("PORTAL_MEDIA_REMOVED", "PORTAL_POST", id, mediaId.toString());
        return ApiResponse.ok(null);
    }

    /** Preview for staff, including media of posts that are not published yet. */
    @GetMapping("/media/{mediaId}")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> previewMedia(@PathVariable UUID mediaId) {
        if (!manager() && jdbc.queryForObject("select count(*) from portal_media m join portal_posts p on p.id = m.post_id where m.id = ? and p.created_by = ?", Long.class, mediaId, me()) == 0)
            throw new NotFoundException("Media not found");
        List<String[]> r = jdbc.query("select storage_key, content_type, file_name, media_type from portal_media where id = ? and removed_at is null",
                (rs, i) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, mediaId);
        if (r.isEmpty()) throw new NotFoundException("Media not found");
        return PortalPublicController.stream(r.get(0), storage);
    }

    // ---- events
    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @GetMapping("/events")
    @Transactional(readOnly = true)
    public ApiResponse<List<EventRow>> events() {
        return ApiResponse.ok(jdbc.query("select a.id, a.title, m.name, a.status, a.start_at, a.end_at, a.portal_visible from activities a join ministries m on m.id = a.ministry_id "
                        + "where a.status in ('APPROVED', 'IN_PROGRESS') and a.end_at >= ? order by a.start_at asc limit 200",
                (rs, i) -> new EventRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(),
                        rs.getTimestamp(6).toInstant(), rs.getBoolean(7)), Timestamp.from(Instant.now())));
    }

    @PreAuthorize("hasAuthority('PORTAL_MANAGE')")
    @PutMapping("/events/{id}/visibility")
    @Transactional
    public ApiResponse<Void> visibility(@PathVariable UUID id, @Valid @RequestBody Visibility v) {
        if (jdbc.update("update activities set portal_visible = ? where id = ?", v.visible(), id) == 0) throw new NotFoundException("Activity not found");
        audit.record(v.visible() ? "PORTAL_EVENT_SHOWN" : "PORTAL_EVENT_HIDDEN", "ACTIVITY", id, null);
        return ApiResponse.ok(null);
    }

    private PostDto setStatus(UUID id, String status, String action) {
        Timestamp now = Timestamp.from(Instant.now());
        int n = "PUBLISHED".equals(status)
                ? jdbc.update("update portal_posts set status = ?, updated_at = ?, published_at = ?, published_by = ? where id = ?", status, now, now, SecurityUtils.currentUserId().orElseThrow(), id)
                : jdbc.update("update portal_posts set status = ?, updated_at = ? where id = ?", status, now, id);
        if (n == 0) throw new NotFoundException("Post not found");
        audit.record(action, "PORTAL_POST", id, null);
        PostDto saved = posts.one(id, true);
        if ("PUBLISHED".equals(status)) {
            announce(saved);
            UUID author = jdbc.queryForObject("select created_by from portal_posts where id = ?", UUID.class, id);
            notifier.toUser(author, me(), "PORTAL_PUBLISHED", "Your portal post is live", saved.title(), "PORTAL_POST", id);
        }
        return saved;
    }

    /** Tells every member about new public content: events, announcements and live services. */
    private void announce(PostDto p) {
        String title = switch (p.kind()) { case "EVENT" -> "New event: " + p.title(); case "LIVE" -> "Live: " + p.title(); case "ANNOUNCEMENT" -> "Announcement: " + p.title(); default -> null; };
        if (title == null) return;
        notifier.toEveryone(SecurityUtils.currentUserId().orElse(null), "PORTAL_" + p.kind(), title, p.body().length() > 160 ? p.body().substring(0, 157) + "..." : p.body(), "PORTAL_POST", p.id());
    }

    private static UUID me() { return SecurityUtils.currentUserId().orElseThrow(); }

    private static boolean manager() { return SecurityUtils.isSystemAdmin() || SecurityUtils.hasAuthority("PORTAL_MANAGE"); }

    /** Managers may change any post; a proposer only their own post, and only while it is a draft (not waiting, not public). */
    private void editable(UUID id) {
        List<String[]> r = jdbc.query("select status, created_by from portal_posts where id = ?", (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, id);
        if (r.isEmpty()) throw new NotFoundException("Post not found");
        if (manager()) return;
        if (!r.get(0)[1].equals(me().toString())) throw new NotFoundException("Post not found");
        if (!"DRAFT".equals(r.get(0)[0])) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "POST_LOCKED", "A post that is waiting for review or already public cannot be changed");
    }

    /** Leaders may propose news, events, highlights and updates for the department they lead, never a live broadcast. */
    private void proposerRules(PostForm f) {
        if (manager()) return;
        if ("LIVE".equals(f.kind()) || Boolean.TRUE.equals(f.liveNow()))
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PROPOSAL_NOT_ALLOWED", "Live broadcasts are posted by the pastor or the administrator");
        if (f.ministryId() == null || jdbc.queryForObject("select count(*) from ministries where id = ? and leader_id = ?", Long.class, f.ministryId(), me()) == 0)
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_YOUR_DEPARTMENT", "Choose a department that you lead");
    }

    private void check(PostForm f) {
        if ("EVENT".equals(f.kind()) && f.eventAt() == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EVENT_DATE_REQUIRED", "Choose the date and time of the event");
        if (f.ministryId() != null && jdbc.queryForObject("select count(*) from ministries where id = ?", Long.class, f.ministryId()) == 0) throw new NotFoundException("Department not found");
        if (f.activityId() != null && jdbc.queryForObject("select count(*) from activities where id = ?", Long.class, f.activityId()) == 0) throw new NotFoundException("Activity not found");
        if (blank(f.liveUrl()) != null && LiveLinks.embed(f.liveUrl()).isEmpty())
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LIVE_LINK_NOT_ALLOWED", "Use a YouTube, Vimeo or Facebook video or live link that starts with https://");
        if (Boolean.TRUE.equals(f.liveNow()) && blank(f.liveUrl()) == null)
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LIVE_LINK_REQUIRED", "Add the live link before marking the post as live now");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
