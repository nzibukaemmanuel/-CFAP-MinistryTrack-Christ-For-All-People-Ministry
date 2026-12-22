package com.cfap.ministrytrack.portal;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.documents.FileStorage;
import com.cfap.ministrytrack.portal.PortalPosts.PostDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public members portal. No sign-in is required, so everything here is deliberately limited to what a visitor may see:
 * approved upcoming events (no budgets, notes or people), published posts with their media, and department names with their purpose.
 */
@RestController
@RequestMapping("/api/v1/public/portal")
@Tag(name = "Members portal (public)")
public class PortalPublicController {
    public record EventDto(UUID id, String title, String category, String department, Instant startAt, Instant endAt, String location, String audience) { }
    public record DepartmentDto(UUID id, String name, String description, String purpose, String leader) { }

    private final JdbcTemplate jdbc;
    private final PortalPosts posts;
    private final FileStorage storage;

    public PortalPublicController(JdbcTemplate jdbc, PortalPosts posts, FileStorage storage) { this.jdbc = jdbc; this.posts = posts; this.storage = storage; }

    @GetMapping("/events")
    @Operation(summary = "Upcoming approved events that staff have not hidden")
    @Transactional(readOnly = true)
    public ApiResponse<List<EventDto>> events() {
        return ApiResponse.ok(jdbc.query("select a.id, a.title, c.name, m.name, a.start_at, a.end_at, a.location, a.target_audience "
                        + "from activities a join ministries m on m.id = a.ministry_id join activity_categories c on c.id = a.category_id "
                        + "where a.status in ('APPROVED', 'IN_PROGRESS') and a.portal_visible = true and m.status = 'ACTIVE' and a.end_at >= ? "
                        + "order by a.start_at asc limit 60",
                (rs, i) -> new EventDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getTimestamp(5).toInstant(), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8)),
                Timestamp.from(Instant.now())));
    }

    @GetMapping("/announcements")
    @Operation(summary = "Published announcements that have not expired")
    @Transactional(readOnly = true)
    public ApiResponse<List<PostDto>> announcements() {
        return ApiResponse.ok(posts.find("where p.kind = 'ANNOUNCEMENT' and p.status = 'PUBLISHED' and (p.expires_at is null or p.expires_at > ?)",
                List.of(Timestamp.from(Instant.now())), "order by p.published_at desc limit 40", false));
    }

    @GetMapping("/event-posts")
    @Operation(summary = "Events posted by staff (with photos, videos and files) that have not passed")
    @Transactional(readOnly = true)
    public ApiResponse<List<PostDto>> eventPosts() {
        return ApiResponse.ok(posts.find("where p.kind = 'EVENT' and p.status = 'PUBLISHED' and (p.expires_at is null or p.expires_at > ?) and (p.event_at is null or p.event_at > ?)",
                List.of(Timestamp.from(Instant.now()), Timestamp.from(Instant.now().minusSeconds(6 * 3600))), "order by p.event_at asc limit 40", false));
    }

    @GetMapping("/highlights")
    @Operation(summary = "Published highlights and testimonies")
    @Transactional(readOnly = true)
    public ApiResponse<List<PostDto>> highlights() {
        return ApiResponse.ok(posts.find("where p.kind = 'HIGHLIGHT' and p.status = 'PUBLISHED'", List.of(), "order by p.published_at desc limit 40", false));
    }

    @GetMapping("/updates")
    @Operation(summary = "Published activity updates (photos, videos, recordings) and live broadcasts; live ones first")
    @Transactional(readOnly = true)
    public ApiResponse<List<PostDto>> updates() {
        return ApiResponse.ok(posts.find("where p.kind in ('UPDATE', 'LIVE') and p.status = 'PUBLISHED' and (p.expires_at is null or p.expires_at > ?)",
                List.of(Timestamp.from(Instant.now())), "order by p.live_now desc, p.published_at desc limit 40", false));
    }

    @GetMapping("/departments")
    @Operation(summary = "Active departments with their purpose and leader's name")
    @Transactional(readOnly = true)
    public ApiResponse<List<DepartmentDto>> departments() {
        return ApiResponse.ok(jdbc.query("select m.id, m.name, m.description, m.purpose, u.first_name || ' ' || u.last_name "
                        + "from ministries m left join users u on u.id = m.leader_id where m.status = 'ACTIVE' order by m.name",
                (rs, i) -> new DepartmentDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))));
    }

    @GetMapping("/media/{id}")
    @Operation(summary = "A photo, video or audio file of a published post (supports range requests for seeking)")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> media(@PathVariable UUID id) {
        List<String[]> r = jdbc.query("select m.storage_key, m.content_type, m.file_name, m.media_type from portal_media m join portal_posts p on p.id = m.post_id "
                + "where m.id = ? and m.removed_at is null and p.status = 'PUBLISHED'", (rs, i) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, id);
        if (r.isEmpty()) throw new NotFoundException("Media not found");
        return stream(r.get(0), storage);
    }

    static ResponseEntity<Resource> stream(String[] row, FileStorage storage) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(row[1]))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .header(HttpHeaders.CONTENT_DISPOSITION, (row.length > 3 && "FILE".equals(row[3]) ? ContentDisposition.attachment() : ContentDisposition.inline()).filename(row[2], java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(storage.path(row[0])));
    }
}
