package com.cfap.ministrytrack.care;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.notifications.Notifier;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pastoral care and visitor follow-up. Every item has one owner and a due date. Notes are added, never edited or deleted, and an item is
 * closed (done or cancelled) instead of removed, so the history stays. Only people with CARE_MANAGE can see any of it.
 */
@RestController
@RequestMapping("/api/v1/care")
@PreAuthorize("hasAuthority('CARE_MANAGE')")
@Tag(name = "Pastoral care")
public class CareController {
    public record ItemForm(@NotNull @Pattern(regexp = "VISITOR_FOLLOWUP|CARE_VISIT|PRAYER_NEED") String kind, @NotBlank @Size(max = 120) String personName,
                           @Size(max = 160) String contact, @NotBlank @Size(max = 1000) String summary, @NotNull UUID ownerId, @NotNull LocalDate dueOn) { }
    public record NoteForm(@NotBlank @Size(max = 1000) String note) { }
    public record CloseForm(@NotNull @Pattern(regexp = "DONE|CANCELLED") String status, @NotBlank @Size(max = 1000) String outcome) { }
    public record Note(UUID id, String author, String note, Instant createdAt) { }
    public record Item(UUID id, String kind, String personName, String contact, String summary, UUID ownerId, String ownerName, LocalDate dueOn, String status,
                       String outcome, Instant createdAt, Instant closedAt, boolean overdue, List<Note> notes) { }
    public record Owner(UUID id, String name) { }

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Notifier notifier;

    public CareController(JdbcTemplate jdbc, AuditService audit, Notifier notifier) { this.jdbc = jdbc; this.audit = audit; this.notifier = notifier; }

    private static UUID me() { return SecurityUtils.currentUserId().orElseThrow(); }

    private static final String SELECT = "select i.id, i.kind, i.person_name, i.contact, i.summary, i.owner_id, o.first_name || ' ' || o.last_name, i.due_on, i.status, i.outcome, i.created_at, i.closed_at "
            + "from care_items i join users o on o.id = i.owner_id";

    private Item row(java.sql.ResultSet rs, boolean withNotes) throws java.sql.SQLException {
        UUID id = rs.getObject(1, UUID.class);
        LocalDate due = rs.getDate(8).toLocalDate();
        String status = rs.getString(9);
        return new Item(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), due, status, rs.getString(10),
                rs.getTimestamp(11).toInstant(), rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(), "OPEN".equals(status) && due.isBefore(LocalDate.now()),
                withNotes ? notes(id) : List.of());
    }

    private List<Note> notes(UUID id) {
        return jdbc.query("select n.id, u.first_name || ' ' || u.last_name, n.note, n.created_at from care_notes n join users u on u.id = n.author_id where n.item_id = ? order by n.created_at",
                (rs, i) -> new Note(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), id);
    }

    @GetMapping("/owners")
    @Transactional(readOnly = true)
    public ApiResponse<List<Owner>> owners() {
        return ApiResponse.ok(jdbc.query("select distinct u.id, u.first_name || ' ' || u.last_name from users u join user_roles ur on ur.user_id = u.id join role_permissions rp on rp.role_id = ur.role_id "
                + "join permissions p on p.id = rp.permission_id where p.code = 'CARE_MANAGE' and u.enabled = true order by 2", (rs, i) -> new Owner(rs.getObject(1, UUID.class), rs.getString(2))));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<Item>> list(@RequestParam(defaultValue = "open") String view, @RequestParam(required = false) String kind,
                                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        StringBuilder where = new StringBuilder(" where 1 = 1");
        List<Object> args = new ArrayList<>();
        switch (view) {
            case "mine" -> { where.append(" and i.status = 'OPEN' and i.owner_id = ?"); args.add(me()); }
            case "overdue" -> { where.append(" and i.status = 'OPEN' and i.due_on < ?"); args.add(Date.valueOf(LocalDate.now())); }
            case "closed" -> where.append(" and i.status <> 'OPEN'");
            case "open" -> where.append(" and i.status = 'OPEN'");
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VIEW", "Unknown view");
        }
        if (kind != null && !kind.isBlank()) {
            if (!kind.matches("VISITOR_FOLLOWUP|CARE_VISIT|PRAYER_NEED")) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_KIND", "Unknown type");
            where.append(" and i.kind = ?"); args.add(kind);
        }
        int pageNo = Math.max(0, page), pageSize = Math.min(50, Math.max(1, size));
        Long total = jdbc.queryForObject("select count(*) from care_items i" + where, Long.class, args.toArray());
        long count = total == null ? 0 : total;
        String order = "closed".equals(view) ? " order by i.closed_at desc, i.id" : " order by i.due_on, i.id";
        List<Item> items = jdbc.query(SELECT + where + order + " limit " + pageSize + " offset " + ((long) pageNo * pageSize), (rs, i) -> row(rs, false), args.toArray());
        return ApiResponse.ok(new PageResponse<>(items, pageNo, pageSize, count, (int) Math.ceil(count / (double) pageSize)));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ApiResponse<Item> get(@PathVariable UUID id) { return ApiResponse.ok(find(id)); }

    private Item find(UUID id) {
        List<Item> r = jdbc.query(SELECT + " where i.id = ?", (rs, i) -> row(rs, true), id);
        if (r.isEmpty()) throw new NotFoundException("Care item not found");
        return r.get(0);
    }

    private void checkOwner(UUID ownerId) {
        Long ok = jdbc.queryForObject("select count(distinct u.id) from users u join user_roles ur on ur.user_id = u.id join role_permissions rp on rp.role_id = ur.role_id "
                + "join permissions p on p.id = rp.permission_id where p.code = 'CARE_MANAGE' and u.enabled = true and u.id = ?", Long.class, ownerId);
        if (ok == null || ok == 0) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_OWNER", "Choose someone on the pastoral care team as the owner");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<Item> create(@Valid @RequestBody ItemForm f) {
        checkOwner(f.ownerId());
        UUID id = UUID.randomUUID();
        jdbc.update("insert into care_items (id, kind, person_name, contact, summary, owner_id, due_on, created_by) values (?,?,?,?,?,?,?,?)",
                id, f.kind(), f.personName().trim(), blank(f.contact()), f.summary().trim(), f.ownerId(), Date.valueOf(f.dueOn()), me());
        audit.record("CARE_ITEM_CREATED", "CARE_ITEM", id, f.kind());
        // the notification names the kind and date, never the person or the details
        notifier.toUser(f.ownerId(), me(), "CARE_ASSIGNED", "A care item was assigned to you", "Due " + f.dueOn() + ". Open Pastoral care to see it.", "CARE_ITEM", id);
        return ApiResponse.ok(find(id));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<Item> update(@PathVariable UUID id, @Valid @RequestBody ItemForm f) {
        Item before = find(id);
        if (!"OPEN".equals(before.status())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ITEM_CLOSED", "A closed item cannot be changed");
        checkOwner(f.ownerId());
        jdbc.update("update care_items set kind = ?, person_name = ?, contact = ?, summary = ?, owner_id = ?, due_on = ? where id = ?",
                f.kind(), f.personName().trim(), blank(f.contact()), f.summary().trim(), f.ownerId(), Date.valueOf(f.dueOn()), id);
        boolean reassigned = !before.ownerId().equals(f.ownerId());
        audit.record("CARE_ITEM_UPDATED", "CARE_ITEM", id, reassigned ? "owner changed" : null);
        if (reassigned) notifier.toUser(f.ownerId(), me(), "CARE_ASSIGNED", "A care item was assigned to you", "Due " + f.dueOn() + ". Open Pastoral care to see it.", "CARE_ITEM", id);
        return ApiResponse.ok(find(id));
    }

    @PostMapping("/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<Item> addNote(@PathVariable UUID id, @Valid @RequestBody NoteForm f) {
        find(id);
        jdbc.update("insert into care_notes (id, item_id, author_id, note) values (?,?,?,?)", UUID.randomUUID(), id, me(), f.note().trim());
        audit.record("CARE_NOTE_ADDED", "CARE_ITEM", id, null);
        return ApiResponse.ok(find(id));
    }

    @PostMapping("/{id}/close")
    @Transactional
    public ApiResponse<Item> close(@PathVariable UUID id, @Valid @RequestBody CloseForm f) {
        Item it = find(id);
        if (!"OPEN".equals(it.status())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ITEM_CLOSED", "This item is already closed");
        jdbc.update("update care_items set status = ?, outcome = ?, closed_by = ?, closed_at = ? where id = ?", f.status(), f.outcome().trim(), me(), Timestamp.from(Instant.now()), id);
        audit.record("CARE_ITEM_" + f.status(), "CARE_ITEM", id, null);
        return ApiResponse.ok(find(id));
    }

    @PostMapping("/{id}/reopen")
    @Transactional
    public ApiResponse<Item> reopen(@PathVariable UUID id) {
        Item it = find(id);
        if ("OPEN".equals(it.status())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ITEM_OPEN", "This item is already open");
        jdbc.update("update care_items set status = 'OPEN', closed_by = null, closed_at = null where id = ?", id);
        jdbc.update("insert into care_notes (id, item_id, author_id, note) values (?,?,?,?)", UUID.randomUUID(), id, me(), "Reopened. Earlier outcome: " + it.outcome());
        audit.record("CARE_ITEM_REOPENED", "CARE_ITEM", id, null);
        return ApiResponse.ok(find(id));
    }
}
