package com.cfap.ministrytrack.exports;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exports")
@Tag(name = "Exports")
public class ExportController {
    private final ExportService service;
    private final ExportWriter writer;

    public ExportController(ExportService service, ExportWriter writer) { this.service = service; this.writer = writer; }

    /** datasets: activities, finance, participation, outreach, reports, objectives. formats: csv, xlsx, pdf. */
    @GetMapping("/{dataset}")
    @PreAuthorize("hasAuthority('EXPORT_DATA')")
    public ResponseEntity<byte[]> export(@PathVariable String dataset, @RequestParam(defaultValue = "csv") String format, @RequestParam(required = false) UUID ministryId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        ExportWriter.Format f;
        try { f = ExportWriter.Format.valueOf(format.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new com.cfap.ministrytrack.common.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "INVALID_FORMAT", "Use csv, xlsx or pdf"); }
        ExportTable table = service.build(dataset, ministryId, from, to);
        String name = "cfap-" + dataset.replaceAll("[^a-z]", "") + "-" + LocalDate.now() + "." + f.extension;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.parseMediaType(f.contentType))
                .body(writer.write(table, f));
    }
}
