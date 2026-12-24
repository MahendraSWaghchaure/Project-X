package com.projectx.common.exception;

import java.io.IOException;

/**
 * Thrown while reading a request body that passes the configured size cap (see
 * RequestBodySizeLimitFilter). It is an IOException because it surfaces from inside the body
 * stream; GlobalExceptionHandler finds it in the cause chain and answers 413, not 400.
 */
public class RequestBodyTooLargeException extends IOException {

    public RequestBodyTooLargeException(long maxBytes) {
        super("Request body exceeds " + maxBytes + " bytes");
    }
}
