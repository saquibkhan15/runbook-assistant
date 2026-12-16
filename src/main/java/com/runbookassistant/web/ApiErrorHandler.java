package com.runbookassistant.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/** Turns failures into messages a non-developer can act on. */
@RestControllerAdvice
public class ApiErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

    @ExceptionHandler(ResourceAccessException.class)
    ResponseEntity<Map<String, String>> ollamaDown(ResourceAccessException e) {
        log.error("Ollama not reachable", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE,
                "Cannot reach Ollama or it timed out. Check that Ollama is running (scripts\\check.ps1) and try again. Detail: " + e.getMessage());
    }

    @ExceptionHandler(RestClientResponseException.class)
    ResponseEntity<Map<String, String>> ollamaError(RestClientResponseException e) {
        log.error("Ollama returned an error", e);
        return error(HttpStatus.BAD_GATEWAY,
                "Ollama returned an error. If it says the model is not found, run scripts\\setup.ps1 again. Detail: "
                        + e.getResponseBodyAsString());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException e) {
        return error(HttpStatus.BAD_REQUEST, "Please enter a question (up to 1000 characters).");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> other(Exception e) {
        log.error("Unexpected error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error: " + e.getMessage());
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
