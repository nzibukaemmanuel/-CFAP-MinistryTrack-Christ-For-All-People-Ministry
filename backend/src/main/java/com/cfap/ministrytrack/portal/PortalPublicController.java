package com.cfap.ministrytrack.portal;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestParam;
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

    private static final java.util.Set<String> KINDS = java.util.Set.of("ANNOUNCEMENT", "HIGHLIGHT", "UPDATE", "LIVE", "EVENT", "SERMON");

    @GetMapping("/search")
    @Operation(summary = "Search everything ever published, newest first (the archive): by words, type and year")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<PostDto>> search(@RequestParam(required = false) String q, @RequestParam(required = false) String kind,
                                                     @RequestParam(required = false) Integer year, @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "10") int size) {
        if (kind != null && !kind.isBlank() && !KINDS.contains(kind)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_KIND", "Unknown type");
        if (year != null && (year < 2000 || year > 2200)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_YEAR", "Unknown year");
        int pageNo = Math.max(0, page), pageSize = Math.min(20, Math.max(1, size));
        StringBuilder where = new StringBuilder("where p.status = 'PUBLISHED'");
        List<Object> args = new java.util.ArrayList<>();
        if (kind != null && !kind.isBlank()) { where.append(" and p.kind = ?"); args.add(kind); }
        if (year != null) { where.append(" and extract(year from p.published_at) = ?"); args.add(year); }
        String words = q == null ? "" : q.trim();
        if (words.length() > 100) words = words.substring(0, 100);
        for (String w : words.toLowerCase().split("\\s+")) {
            if (w.isEmpty()) continue;
            // every word must appear in the title or text; LIKE wildcards typed by a visitor are matched literally
            String like = "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" and (lower(p.title) like ? escape '\\' or lower(p.body) like ? escape '\\')");
            args.add(like); args.add(like);
        }
        Long total = jdbc.queryForObject("select count(*) from portal_posts p " + where, Long.class, args.toArray());
        long count = total == null ? 0 : total;
        List<PostDto> items = posts.find(where.toString(), args, "order by p.published_at desc, p.id limit " + pageSize + " offset " + ((long) pageNo * pageSize), false);
        return ApiResponse.ok(new PageResponse<>(items, pageNo, pageSize, count, (int) Math.ceil(count / (double) pageSize)));
    }

    @GetMapping("/search/years")
    @Operation(summary = "Years that have published posts, newest first (for the archive filter)")
    @Transactional(readOnly = true)
    public ApiResponse<List<Integer>> years() {
        return ApiResponse.ok(jdbc.query("select distinct extract(year from published_at) y from portal_posts where status = 'PUBLISHED' and published_at is not null order by y desc",
                (rs, i) -> rs.getInt(1)));
    }


    public record Facets(List<String> series, List<String> speakers, List<Integer> years) { }
    public record Visit(String address, String serviceTimes, String mapUrl, String phone) { }

    @GetMapping("/sermons")
    @Operation(summary = "The sermon archive: published sermons by series, speaker, year or words")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<PostDto>> sermons(@RequestParam(required = false) String series, @RequestParam(required = false) String speaker,
                                                      @RequestParam(required = false) Integer year, @RequestParam(required = false) String q,
                                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        int pageNo = Math.max(0, page), pageSize = Math.min(20, Math.max(1, size));
        StringBuilder where = new StringBuilder("where p.kind = 'SERMON' and p.status = 'PUBLISHED'");
        List<Object> args = new java.util.ArrayList<>();
        if (series != null && !series.isBlank()) { where.append(" and p.series = ?"); args.add(series.trim()); }
        if (speaker != null && !speaker.isBlank()) { where.append(" and p.speaker = ?"); args.add(speaker.trim()); }
        if (year != null) { where.append(" and extract(year from p.published_at) = ?"); args.add(year); }
        String words = q == null ? "" : q.trim();
        if (words.length() > 100) words = words.substring(0, 100);
        for (String w : words.toLowerCase().split("\\s+")) {
            if (w.isEmpty()) continue;
            String like = "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" and (lower(p.title) like ? escape '\\' or lower(p.body) like ? escape '\\')");
            args.add(like); args.add(like);
        }
        Long total = jdbc.queryForObject("select count(*) from portal_posts p " + where, Long.class, args.toArray());
        long count = total == null ? 0 : total;
        List<PostDto> items = posts.find(where.toString(), args, "order by p.published_at desc, p.id limit " + pageSize + " offset " + ((long) pageNo * pageSize), false);
        return ApiResponse.ok(new PageResponse<>(items, pageNo, pageSize, count, (int) Math.ceil(count / (double) pageSize)));
    }

    @GetMapping("/sermons/facets")
    @Operation(summary = "Series, speakers and years that have published sermons (for the archive filters)")
    @Transactional(readOnly = true)
    public ApiResponse<Facets> sermonFacets() {
        String base = "from portal_posts where kind = 'SERMON' and status = 'PUBLISHED'";
        return ApiResponse.ok(new Facets(
                jdbc.query("select distinct series " + base + " and series is not null order by series", (rs, i) -> rs.getString(1)),
                jdbc.query("select distinct speaker " + base + " and speaker is not null order by speaker", (rs, i) -> rs.getString(1)),
                jdbc.query("select distinct extract(year from published_at) y " + base + " and published_at is not null order by y desc", (rs, i) -> rs.getInt(1))));
    }

    @GetMapping("/visit")
    @Operation(summary = "Where and when to find the church (set by the administrator on the Settings page)")
    @Transactional(readOnly = true)
    public ApiResponse<Visit> visit() {
        java.util.Map<String, String> v = new java.util.HashMap<>();
        jdbc.query("select setting_key, setting_value from system_settings where setting_key in ('church.address','church.service_times','church.map_url','church.phone')",
                rs -> { v.put(rs.getString(1), rs.getString(2)); });
        java.util.function.Function<String, String> get = k -> v.get(k) == null || v.get(k).isBlank() ? null : v.get(k);
        return ApiResponse.ok(new Visit(get.apply("church.address"), get.apply("church.service_times"), get.apply("church.map_url"), get.apply("church.phone")));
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
