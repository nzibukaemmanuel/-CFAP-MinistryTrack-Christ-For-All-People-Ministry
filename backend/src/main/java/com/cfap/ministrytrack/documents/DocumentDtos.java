package com.cfap.ministrytrack.documents;

import java.time.Instant;
import java.util.UUID;

public final class DocumentDtos {
    private DocumentDtos() { }
    public record DocumentDto(UUID id, String fileName, String contentType, long sizeBytes, String kind, String uploadedBy, Instant uploadedAt, boolean canRemove) { }
    public record RemoveRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500) String reason) { }
}
