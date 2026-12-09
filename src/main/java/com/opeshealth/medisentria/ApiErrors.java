package com.opeshealth.medisentria;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler({DataIntegrityViolationException.class, Conflict.class})
    @ResponseStatus(HttpStatus.CONFLICT) Map<String,String> conflict() { return Map.of("error","CONFLICT"); }
    @ExceptionHandler({IllegalArgumentException.class, ArithmeticException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST) Map<String,String> invalid() { return Map.of("error","INVALID_REQUEST"); }
    @ExceptionHandler(Missing.class) @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("error","NOT_FOUND"); }
    static class Conflict extends RuntimeException {}
    static class Missing extends RuntimeException {}
}
