package com.cfap.ministrytrack.notifications;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** A user only ever sees and changes their own notifications. */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
@PreAuthorize("isAuthenticated()")
public class NotificationController {
    public record NotificationDto(UUID id, String type, String title, String message, String entityType, UUID entityId, boolean read, Instant createdAt) { }

    public record Preferences(boolean emailEnabled, boolean emailAvailable) { }
    public record PreferencesForm(@jakarta.validation.constraints.NotNull Boolean emailEnabled) { }

    private final NotificationRepository repository;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.cfap.ministrytrack.auth.AuthProperties props;
    private final LiveNotifications live;

    public NotificationController(NotificationRepository repository, org.springframework.jdbc.core.JdbcTemplate jdbc, com.cfap.ministrytrack.auth.AuthProperties props, LiveNotifications live) {
        this.repository = repository; this.jdbc = jdbc; this.props = props; this.live = live;
    }

    /** Open stream of new notifications for the signed-in user (server-sent events). */
    @GetMapping("/stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter stream() { return live.register(me()); }

    @GetMapping("/preferences")
    public ApiResponse<Preferences> preferences() {
        Boolean on = jdbc.queryForObject("select email_notifications from users where id = ?", Boolean.class, me());
        return ApiResponse.ok(new Preferences(Boolean.TRUE.equals(on), props.mailEnabled()));
    }

    @PutMapping("/preferences")
    @Transactional
    public ApiResponse<Preferences> updatePreferences(@jakarta.validation.Valid @RequestBody PreferencesForm body) {
        jdbc.update("update users set email_notifications = ? where id = ?", body.emailEnabled(), me());
        return ApiResponse.ok(new Preferences(body.emailEnabled(), props.mailEnabled()));
    }

    private static UUID me() { return SecurityUtils.currentUserId().orElseThrow(); }

    private static NotificationDto dto(Notification n) {
        return new NotificationDto(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getEntityType(), n.getEntityId(), n.getReadAt() != null, n.getCreatedAt());
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<NotificationDto>> list(@RequestParam(defaultValue = "false") boolean unreadOnly, @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        var result = unreadOnly ? repository.findByUserIdAndReadAtIsNull(me(), pageable) : repository.findByUserId(me(), pageable);
        return ApiResponse.ok(PageResponse.of(result, NotificationController::dto));
    }

    @GetMapping("/unread-count")
    @Transactional(readOnly = true)
    public ApiResponse<Map<String, Long>> unreadCount() { return ApiResponse.ok(Map.of("count", repository.countByUserIdAndReadAtIsNull(me()))); }

    @PostMapping("/{id}/read")
    @Transactional
    public ApiResponse<NotificationDto> read(@PathVariable UUID id) {
        Notification n = repository.findByIdAndUserId(id, me()).orElseThrow(() -> new NotFoundException("Notification not found"));
        n.markRead();
        return ApiResponse.ok(dto(n));
    }

    @PostMapping("/read-all")
    @Transactional
    public ApiResponse<Map<String, Integer>> readAll() { return ApiResponse.ok(Map.of("updated", repository.markAllRead(me(), Instant.now()))); }
}
