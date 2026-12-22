package com.cfap.ministrytrack.portal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Reads portal posts together with their photos, videos and audio. Used by the public and the staff controllers. */
@Component
public class PortalPosts {
    public record MediaDto(UUID id, String type, String fileName, String contentType, String caption, long size) { }
    /** The one shape for posts; staff-only fields are null in the public views. */
    public record PostDto(UUID id, String kind, String title, String body, UUID ministryId, String department, UUID activityId, String activity,
                          String status, Instant publishedAt, Instant expiresAt, boolean liveNow, String liveUrl, String embedUrl,
                          String createdBy, Instant createdAt, Instant eventAt, String location, String reviewNote, String series, String speaker, List<MediaDto> media) { }

    private static final String SELECT = "select p.id, p.kind, p.title, p.body, p.ministry_id, m.name, p.activity_id, a.title, p.status, p.published_at, p.expires_at, "
            + "p.live_now, p.live_url, u.first_name || ' ' || u.last_name, p.created_at, p.event_at, p.location, p.review_note, p.series, p.speaker "
            + "from portal_posts p left join ministries m on m.id = p.ministry_id left join activities a on a.id = p.activity_id join users u on u.id = p.created_by";

    private final JdbcTemplate jdbc;

    public PortalPosts(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }

    /** @param staff true keeps staff-only details (live address as typed, author); false hides them. */
    public List<PostDto> find(String where, List<Object> args, String orderLimit, boolean staff) {
        List<PostDto> bare = jdbc.query(SELECT + " " + where + " " + orderLimit, (rs, i) -> row(rs, staff), args.toArray());
        return withMedia(bare);
    }

    public PostDto one(UUID id, boolean staff) {
        List<PostDto> r = find("where p.id = ?", List.of(id), "", staff);
        return r.isEmpty() ? null : r.get(0);
    }

    private PostDto row(ResultSet rs, boolean staff) throws SQLException {
        String live = rs.getString(13);
        String embed = LiveLinks.embed(live).orElse(null);
        return new PostDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), at(rs.getTimestamp(10)), at(rs.getTimestamp(11)), rs.getBoolean(12),
                staff ? live : null, embed, staff ? rs.getString(14) : null, rs.getTimestamp(15).toInstant(), at(rs.getTimestamp(16)), rs.getString(17), staff ? rs.getString(18) : null, rs.getString(19), rs.getString(20), List.of());
    }

    private List<PostDto> withMedia(List<PostDto> posts) {
        if (posts.isEmpty()) return posts;
        String marks = String.join(",", posts.stream().map(p -> "?").toList());
        Map<UUID, List<MediaDto>> byPost = new HashMap<>();
        jdbc.query("select post_id, id, media_type, file_name, content_type, caption, size_bytes from portal_media where removed_at is null and post_id in (" + marks + ") order by created_at",
                rs -> {
                    byPost.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new MediaDto(rs.getObject(2, UUID.class), rs.getString(3),
                            rs.getString(4), rs.getString(5), rs.getString(6), rs.getLong(7)));
                }, posts.stream().map(PostDto::id).toArray());
        return posts.stream().map(p -> new PostDto(p.id(), p.kind(), p.title(), p.body(), p.ministryId(), p.department(), p.activityId(), p.activity(), p.status(),
                p.publishedAt(), p.expiresAt(), p.liveNow(), p.liveUrl(), p.embedUrl(), p.createdBy(), p.createdAt(), p.eventAt(), p.location(), p.reviewNote(), p.series(), p.speaker(), byPost.getOrDefault(p.id(), List.of()))).toList();
    }
}
