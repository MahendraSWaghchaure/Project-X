package com.projectx.common.exception;

/** A limit that depends on more than the caller's IP address (which RateLimitFilter covers), such as codes per phone number. Maps to HTTP 429. */
public class TooManyRequestsException extends RuntimeException {

    public TooManyRequestsException(String message) {
        super(message);
    }
}
