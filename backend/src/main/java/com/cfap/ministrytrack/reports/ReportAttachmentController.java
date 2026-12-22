package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.documents.DocumentDtos.DocumentDto;
import com.cfap.ministrytrack.documents.DocumentDtos.RemoveRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/reports/{reportId}/attachments")
@Tag(name = "Report attachments")
public class ReportAttachmentController {
    private final ReportAttachmentService service;

    public ReportAttachmentController(ReportAttachmentService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<DocumentDto>> list(@PathVariable UUID reportId) { return ApiResponse.ok(service.list(reportId)); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REPORT_SUBMIT')")
    public ApiResponse<DocumentDto> upload(@PathVariable UUID reportId, @RequestPart("file") MultipartFile file) { return ApiResponse.ok(service.upload(reportId, file)); }

    @GetMapping("/{id}/download")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID reportId, @PathVariable UUID id) {
        var d = service.download(reportId, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(d.contentType())).contentLength(d.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(new InputStreamResource(d.stream()));
    }

    @PostMapping("/{id}/remove")
    @PreAuthorize("hasAuthority('REPORT_SUBMIT')")
    public ApiResponse<Void> remove(@PathVariable UUID reportId, @PathVariable UUID id, @Valid @RequestBody RemoveRequest body) {
        service.remove(reportId, id, body.reason());
        return ApiResponse.ok(null);
    }
}
