package com.example.notification;

/** Business error with an HTTP status; turned into {"error": "..."} by the service's ApiErrors advice. */
public class ApiException extends RuntimeException {
    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() { return status; }
}
