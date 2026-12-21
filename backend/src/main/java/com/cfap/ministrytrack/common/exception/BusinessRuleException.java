package com.cfap.ministrytrack.common.exception;

/** A domain rule was violated (e.g. illegal status transition). Maps to HTTP 422. */
public class BusinessRuleException extends RuntimeException {
    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
