package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.documents.DocumentDtos.DocumentDto;
import com.cfap.ministrytrack.documents.FileStorage;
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

/** Photos and files supporting a report. Only the author adds or removes them, and only while the report is editable; reviewers can view and download. */
@Service
public class ReportAttachmentService {
    private final JdbcTemplate jdbc;
    private final FileStorage storage;
    private final ReportService reports;
    private final ReportAccess access;
    private final AuditService audit;

    public ReportAttachmentService(JdbcTemplate jdbc, FileStorage storage, ReportService reports, ReportAccess access, AuditService audit) {
        this.jdbc = jdbc; this.storage = storage; this.reports = reports; this.access = access; this.audit = audit;
    }

    public record Download(String fileName, String contentType, java.io.InputStream stream, long size) { }

    private static boolean editable(ActivityReport r) {
        return r.getStatus() == ActivityReport.Status.DRAFT || r.getStatus() == ActivityReport.Status.RETURNED_FOR_REVISION;
    }

    @Transactional(readOnly = true)
    public List<DocumentDto> list(UUID reportId) {
        ActivityReport r = reports.visible(reportId);
        boolean canRemove = access.isAuthor(r) && editable(r);
        return jdbc.query("select a.id, a.file_name, a.content_type, a.size_bytes, a.is_photo, a.uploaded_at, u.first_name || ' ' || u.last_name from report_attachments a "
                        + "join users u on u.id = a.uploaded_by where a.report_id = ? and a.removed_at is null order by a.uploaded_at",
                (rs, i) -> new DocumentDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getBoolean(5) ? "PHOTO" : "FILE",
                        rs.getString(7), rs.getTimestamp(6).toInstant(), canRemove), reportId);
    }

    @Transactional
    public DocumentDto upload(UUID reportId, MultipartFile file) {
        ActivityReport r = reports.visible(reportId);
        if (!access.isAuthor(r)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the author can attach files to this report");
        if (!editable(r)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT_LOCKED", "A " + r.getStatus() + " report cannot be changed");
        var stored = storage.store(file);
        boolean photo = stored.contentType().startsWith("image/");
        UUID id = UUID.randomUUID();
        jdbc.update("insert into report_attachments (id, report_id, file_name, content_type, size_bytes, storage_key, is_photo, uploaded_by, uploaded_at) values (?,?,?,?,?,?,?,?,?)",
                id, reportId, stored.fileName(), stored.contentType(), stored.size(), stored.key(), photo, SecurityUtils.currentUserId().orElseThrow(), Timestamp.from(Instant.now()));
        audit.record("REPORT_ATTACHMENT_ADDED", "REPORT", reportId, stored.fileName());
        return list(reportId).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public Download download(UUID reportId, UUID attachmentId) {
        reports.visible(reportId);
        var rows = jdbc.query("select file_name, content_type, size_bytes, storage_key from report_attachments where id = ? and report_id = ? and removed_at is null",
                (rs, i) -> new String[] {rs.getString(1), rs.getString(2), String.valueOf(rs.getLong(3)), rs.getString(4)}, attachmentId, reportId);
        if (rows.isEmpty()) throw new NotFoundException("Attachment not found");
        String[] a = rows.get(0);
        try {
            return new Download(a[0], a[1], storage.open(a[3]), Long.parseLong(a[2]));
        } catch (java.io.IOException e) {
            throw new NotFoundException("Attachment not found");
        }
    }

    @Transactional
    public void remove(UUID reportId, UUID attachmentId, String reason) {
        ActivityReport r = reports.visible(reportId);
        if (!access.isAuthor(r)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the author can remove attachments");
        if (!editable(r)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT_LOCKED", "A " + r.getStatus() + " report cannot be changed");
        int n = jdbc.update("update report_attachments set removed_at = ?, removed_by = ?, remove_reason = ? where id = ? and report_id = ? and removed_at is null",
                Timestamp.from(Instant.now()), SecurityUtils.currentUserId().orElseThrow(), reason.trim(), attachmentId, reportId);
        if (n == 0) throw new NotFoundException("Attachment not found");
        audit.record("REPORT_ATTACHMENT_REMOVED", "REPORT", reportId, "attachment=" + attachmentId + ": " + reason.trim());
    }
}
