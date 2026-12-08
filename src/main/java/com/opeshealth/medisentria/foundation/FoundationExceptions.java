package com.opeshealth.medisentria.foundation;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Typed outcomes of foundation operations; mapped to HTTP below. Reason codes never contain record contents. */
public final class FoundationExceptions {
    private FoundationExceptions() {}
    public static class Denied extends RuntimeException {
        private final String reason;
        public Denied(String reason) { super(reason, null, false, false); this.reason = reason; }
        public String reason() { return reason; }
    }
    public static class Rejected extends RuntimeException {
        private final String reason;
        public Rejected(String reason) { super(reason, null, false, false); this.reason = reason; }
        public String reason() { return reason; }
    }
    public static class Conflict extends RuntimeException {
        private final String reason;
        public Conflict(String reason) { super(reason, null, false, false); this.reason = reason; }
        public String reason() { return reason; }
    }
    public static class Missing extends RuntimeException {
        public Missing() { super("not found", null, false, false); }
    }
    public static class Unavailable extends RuntimeException {
        private final String reason;
        public Unavailable(String reason) { super(reason, null, false, false); this.reason = reason; }
        public String reason() { return reason; }
    }

    @RestControllerAdvice
    static class Mapping {
        @ExceptionHandler(Denied.class) @ResponseStatus(HttpStatus.FORBIDDEN)
        Map<String, String> denied(Denied ex) { return Map.of("error", "FORBIDDEN", "reason", ex.reason()); }
        @ExceptionHandler(Rejected.class) @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
        Map<String, String> rejected(Rejected ex) { return Map.of("error", "REJECTED", "reason", ex.reason()); }
        @ExceptionHandler(Conflict.class) @ResponseStatus(HttpStatus.CONFLICT)
        Map<String, String> conflict(Conflict ex) { return Map.of("error", "CONFLICT", "reason", ex.reason()); }
        @ExceptionHandler(Missing.class) @ResponseStatus(HttpStatus.NOT_FOUND)
        Map<String, String> missing(Missing ex) { return Map.of("error", "NOT_FOUND"); }
        @ExceptionHandler(Unavailable.class) @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
        Map<String, String> unavailable(Unavailable ex) { return Map.of("error", "UNAVAILABLE", "reason", ex.reason()); }
    }
}
