package com.projectx.common.events;

/**
 * Published by module-identity when a password reset is requested for a registered email;
 * module-notification emails the link. The raw token is credential-equivalent, so
 * {@link #toString()} redacts it - this event must never end up in a log line or a persisted
 * notification body (security assessment SEC-04).
 */
public record PasswordResetRequestedEvent(Long userId, String email, String rawToken) {

    @Override
    public String toString() {
        return "PasswordResetRequestedEvent[userId=" + userId + ", token=<redacted>]";
    }
}
