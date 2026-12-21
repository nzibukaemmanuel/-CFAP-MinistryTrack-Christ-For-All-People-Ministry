package com.cfap.ministrytrack.common.api;

import java.time.Instant;
import java.util.List;

/** Standard error envelope. {@code code} is a stable machine-readable identifier. */
public record ApiError(boolean success, int status, String code, String message,
                       List<FieldViolation> fieldErrors, String path, Instant timestamp) {

    public record FieldViolation(String field, String message) { }

    public static ApiError of(int status, String code, String message, String path) {
        return new ApiError(false, status, code, message, List.of(), path, Instant.now());
    }

    public static ApiError of(int status, String code, String message, String path, List<FieldViolation> fields) {
        return new ApiError(false, status, code, message, fields, path, Instant.now());
    }
}
