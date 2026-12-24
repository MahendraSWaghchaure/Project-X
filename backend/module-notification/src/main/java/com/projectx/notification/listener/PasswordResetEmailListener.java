package com.projectx.notification.listener;

import com.projectx.common.events.PasswordResetRequestedEvent;
import com.projectx.notification.sender.ChannelNotConfiguredException;
import com.projectx.notification.sender.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Emails the password-reset link. Sends straight through {@link EmailSender} rather than
 * NotificationDispatchService on purpose: the dispatcher persists message bodies, and a reset
 * link is a live credential that must not sit in the notifications table. The token is never
 * logged here either - only the user id (SEC-04).
 */
@Component
public class PasswordResetEmailListener {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetEmailListener.class);
    static final String SUBJECT = "Reset your Sunju password";

    private final EmailSender emailSender;
    private final String frontendBaseUrl;

    public PasswordResetEmailListener(EmailSender emailSender,
                                      @Value("${projectx.frontend-base-url:http://localhost:5173}") String frontendBaseUrl) {
        this.emailSender = emailSender;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("notificationExecutor")
    public void onPasswordResetRequested(PasswordResetRequestedEvent event) {
        String link = frontendBaseUrl + "/reset-password/" + event.rawToken();
        String body = """
                We received a request to reset the password for your Sunju account.

                Open this link to choose a new password (it works once and expires in 1 hour):
                %s

                If you didn't ask for this, you can ignore this email - your password won't change.
                """.formatted(link);
        try {
            emailSender.send(event.email(), SUBJECT, body);
            log.info("Password reset email sent to user {}", event.userId());
        } catch (ChannelNotConfiguredException e) {
            log.warn("Password reset email for user {} not sent - email channel not configured ({})", event.userId(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("Password reset email for user {} failed", event.userId(), e);
        }
    }
}
