package dev.xassoma.carteira.common;

import org.springframework.http.HttpStatus;

/** A business error that maps one-to-one to an RFC 9457 problem response. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String type;
    private final String title;

    public ApiException(HttpStatus status, String type, String title, String detail) {
        super(detail);
        this.status = status;
        this.type = type;
        this.title = title;
    }

    public HttpStatus status() { return status; }
    public String type() { return type; }
    public String title() { return title; }
}
