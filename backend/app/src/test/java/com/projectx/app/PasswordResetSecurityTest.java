package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.events.PasswordResetRequestedEvent;
import com.projectx.common.web.ApiResponse;
import com.projectx.identity.dto.ForgotPasswordRequest;
import com.projectx.identity.dto.ResetPasswordRequest;
import com.projectx.notification.listener.PasswordResetEmailListener;
import com.projectx.notification.sender.EmailSender;
import com.projectx.school.dto.CreateSchoolRequest;
import com.projectx.school.dto.SchoolResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.event.ApplicationEventMulticaster;

/** SEC-04: the password-reset token is delivered by email only and never written to the logs. */
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetSecurityTest extends IntegrationTestBase {

    private static final String PASSWORD = "Sunju#Test2026";

    @Autowired
    private ApplicationEventMulticaster multicaster;

    // The request is handled on a server thread, so @RecordApplicationEvents (test-thread only)
    // can't see the event; a listener added to the running context can, without a new context.
    private final List<PasswordResetRequestedEvent> published = new CopyOnWriteArrayList<>();
    private final ApplicationListener<PayloadApplicationEvent<PasswordResetRequestedEvent>> recorder =
            event -> published.add(event.getPayload());

    @BeforeEach
    void startRecording() {
        multicaster.addApplicationListener(recorder);
    }

    @AfterEach
    void stopRecording() {
        multicaster.removeApplicationListener(recorder);
    }

    private String newSchoolAdmin() {
        String email = unique("resetadmin") + "@test.example";
        CreateSchoolRequest request = new CreateSchoolRequest(unique("Reset School "), "1 Test Rd", "Pune", null, null,
                null, null, null, 18.5204, 73.8567, 300, null, "Admin", "User", email, PASSWORD);
        assertSuccess(exchange("/schools", HttpMethod.POST, request, platformAdminToken(),
                new ParameterizedTypeReference<ApiResponse<SchoolResponse>>() {}));
        return email;
    }

    @Test
    void resetTokenIsNeverLoggedAndStillCompletesTheFlow(CapturedOutput output) throws Exception {
        String email = newSchoolAdmin();

        assertSuccess(exchange("/auth/forgot-password", HttpMethod.POST, new ForgotPasswordRequest(email), null,
                new ParameterizedTypeReference<ApiResponse<Void>>() {}));

        assertThat(published).hasSize(1);
        PasswordResetRequestedEvent event = published.get(0);
        assertThat(event.email()).isEqualToIgnoringCase(email);
        assertThat(event.toString()).doesNotContain(event.rawToken());

        Thread.sleep(500); // let the async email listener run, so its log lines are captured too
        assertThat(output.getAll()).doesNotContain(event.rawToken());

        String newPassword = "Fresh#Reset2026";
        assertSuccess(exchange("/auth/reset-password", HttpMethod.POST, new ResetPasswordRequest(event.rawToken(), newPassword), null,
                new ParameterizedTypeReference<ApiResponse<Void>>() {}));
        assertThat(login(email, newPassword)).isNotBlank();

        // One-time use: replaying the same token fails.
        ResponseEntity<ApiResponse<Void>> replay = exchange("/auth/reset-password", HttpMethod.POST,
                new ResetPasswordRequest(event.rawToken(), "Another#Reset2026"), null, new ParameterizedTypeReference<>() {});
        assertStatus(replay, HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unknownEmailPublishesNothing() {
        assertSuccess(exchange("/auth/forgot-password", HttpMethod.POST, new ForgotPasswordRequest(unique("nobody") + "@test.example"),
                null, new ParameterizedTypeReference<ApiResponse<Void>>() {}));
        assertThat(published).isEmpty();
    }

    @Test
    void emailCarriesAWorkingLinkToTheFrontend() {
        List<String[]> sent = new ArrayList<>();
        EmailSender capture = (to, subject, body) -> sent.add(new String[] {to, subject, body});
        new PasswordResetEmailListener(capture, "https://app.example/")
                .onPasswordResetRequested(new PasswordResetRequestedEvent(7L, "p@test.example", "tok123"));

        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)[0]).isEqualTo("p@test.example");
        assertThat(sent.get(0)[2]).contains("https://app.example/reset-password/tok123");
    }
}
