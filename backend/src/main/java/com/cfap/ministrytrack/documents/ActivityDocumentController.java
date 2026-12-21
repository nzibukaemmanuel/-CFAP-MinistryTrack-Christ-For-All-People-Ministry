package com.cfap.ministrytrack.documents;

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
@RequestMapping("/api/v1/activities/{activityId}/documents")
@Tag(name = "Activity documents")
public class ActivityDocumentController {
    private final ActivityDocumentService service;

    public ActivityDocumentController(ActivityDocumentService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<DocumentDto>> list(@PathVariable UUID activityId) { return ApiResponse.ok(service.list(activityId)); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<DocumentDto> upload(@PathVariable UUID activityId, @RequestPart("file") MultipartFile file, @RequestParam(required = false) String kind) {
        return ApiResponse.ok(service.upload(activityId, file, kind));
    }

    @GetMapping("/{documentId}/download")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID activityId, @PathVariable UUID documentId) {
        var d = service.download(activityId, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .contentLength(d.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(new InputStreamResource(d.stream()));
    }

    @PostMapping("/{documentId}/remove")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Void> remove(@PathVariable UUID activityId, @PathVariable UUID documentId, @Valid @RequestBody RemoveRequest body) {
        service.remove(activityId, documentId, body.reason());
        return ApiResponse.ok(null);
    }
}
