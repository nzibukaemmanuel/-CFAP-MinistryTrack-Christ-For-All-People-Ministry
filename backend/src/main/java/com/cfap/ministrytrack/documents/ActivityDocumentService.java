package com.cfap.ministrytrack.documents;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAccess;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.documents.DocumentDtos.DocumentDto;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Supporting documents and evidence for an activity. Visible to whoever can see the activity; added by the planner or an assigned coordinator. */
@Service
public class ActivityDocumentService {
    private final JdbcTemplate jdbc;
    private final FileStorage storage;
    private final ActivityRepository activities;
    private final ActivityAccess access;
    private final AuditService audit;

    public ActivityDocumentService(JdbcTemplate jdbc, FileStorage storage, ActivityRepository activities, ActivityAccess access, AuditService audit) {
        this.jdbc = jdbc; this.storage = storage; this.activities = activities; this.access = access; this.audit = audit;
    }

    public record Download(String fileName, String contentType, java.io.InputStream stream, long size) { }

    private Activity visible(UUID activityId) {
        Activity a = activities.findById(activityId).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!access.canView(a)) throw new NotFoundException("Activity not found");
        return a;
    }

    @Transactional(readOnly = true)
    public List<DocumentDto> list(UUID activityId) {
        Activity a = visible(activityId);
        UUID me = SecurityUtils.currentUserId().orElse(null);
        boolean planner = access.isPlanner(a);
        return jdbc.query("select d.id, d.file_name, d.content_type, d.size_bytes, d.kind, d.uploaded_at, d.uploaded_by, u.first_name || ' ' || u.last_name from activity_documents d "
                        + "join users u on u.id = d.uploaded_by where d.activity_id = ? and d.removed_at is null order by d.uploaded_at desc",
                (rs, i) -> new DocumentDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5),
                        rs.getString(8), rs.getTimestamp(6).toInstant(), planner || rs.getObject(7, UUID.class).equals(me)), activityId);
    }

    @Transactional
    public DocumentDto upload(UUID activityId, MultipartFile file, String kind) {
        Activity a = visible(activityId);
        if (!access.canExecute(a)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the department leader or an assigned coordinator can add documents");
        String k = kind == null || kind.isBlank() ? "SUPPORTING" : kind.toUpperCase();
        if (!k.equals("SUPPORTING") && !k.equals("EVIDENCE")) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Kind must be SUPPORTING or EVIDENCE");
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        var stored = storage.store(file);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into activity_documents (id, activity_id, file_name, content_type, size_bytes, storage_key, kind, uploaded_by, uploaded_at) values (?,?,?,?,?,?,?,?,?)",
                id, activityId, stored.fileName(), stored.contentType(), stored.size(), stored.key(), k, me, Timestamp.from(Instant.now()));
        audit.record("DOCUMENT_UPLOADED", "ACTIVITY", activityId, stored.fileName() + " (" + k + ")");
        return list(activityId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public Download download(UUID activityId, UUID documentId) {
        visible(activityId);
        var rows = jdbc.query("select file_name, content_type, size_bytes, storage_key from activity_documents where id = ? and activity_id = ? and removed_at is null",
                (rs, i) -> new String[] {rs.getString(1), rs.getString(2), String.valueOf(rs.getLong(3)), rs.getString(4)}, documentId, activityId);
        if (rows.isEmpty()) throw new NotFoundException("Document not found");
        String[] r = rows.get(0);
        try {
            return new Download(r[0], r[1], storage.open(r[3]), Long.parseLong(r[2]));
        } catch (java.io.IOException e) {
            throw new NotFoundException("Document not found");
        }
    }

    @Transactional
    public void remove(UUID activityId, UUID documentId, String reason) {
        Activity a = visible(activityId);
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        var owner = jdbc.queryForList("select uploaded_by from activity_documents where id = ? and activity_id = ? and removed_at is null", UUID.class, documentId, activityId);
        if (owner.isEmpty()) throw new NotFoundException("Document not found");
        if (!access.isPlanner(a) && !owner.get(0).equals(me)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the uploader or the department leader can remove a document");
        jdbc.update("update activity_documents set removed_at = ?, removed_by = ?, remove_reason = ? where id = ?", Timestamp.from(Instant.now()), me, reason.trim(), documentId);
        audit.record("DOCUMENT_REMOVED", "ACTIVITY", activityId, "document=" + documentId + ": " + reason.trim());
    }
}
