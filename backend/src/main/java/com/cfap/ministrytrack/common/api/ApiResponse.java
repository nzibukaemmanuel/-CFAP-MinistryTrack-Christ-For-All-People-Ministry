package com.cfap.ministrytrack.common.api;

import java.time.Instant;

/** Standard success envelope for every REST response. */
public record ApiResponse<T>(boolean success, T data, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, Instant.now());
    }
}
