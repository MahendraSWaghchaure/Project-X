package com.projectx.attendance.dto;

import com.projectx.attendance.domain.ParentHelpRequest;
import com.projectx.common.validation.Patterns;
import com.projectx.common.validation.StrongPassword;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class ParentRegistrationDtos {

    private ParentRegistrationDtos() {
    }

    public record StartRegistrationRequest(
            @NotNull Long schoolId,
            @NotBlank @Pattern(regexp = Patterns.PHONE, message = Patterns.PHONE_MESSAGE) String phone) {
    }

    /** The same answer whether or not the number matched. {@code devCode} is always null outside tests and local development. */
    public record StartRegistrationResponse(String token, Instant expiresAt, String devCode) {
    }

    public record VerifyCodeRequest(@NotBlank @Size(max = 200) String token,
                                    @NotBlank @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code) {
    }

    /** {@code available} is false when the student already rides or already has an open request. */
    public record MatchedStudent(Long id, String firstName, String lastName, String className, boolean available) {
    }

    public record VerifyCodeResponse(Instant expiresAt, List<MatchedStudent> students) {
    }

    public record CompleteRegistrationRequest(
            @NotBlank @Size(max = 200) String token,
            @NotEmpty @Size(max = 10) List<@NotNull Long> studentIds,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @StrongPassword String password,
            @NotBlank @Size(max = 300) String address,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @Size(max = 300) String note,
            @AssertTrue(message = "must be accepted") boolean guardianConsent) {
    }

    /** {@code website} is a honeypot, as on the public inquiry form. */
    public record HelpRequest(
            @NotNull Long schoolId,
            @NotBlank @Size(max = 100) String parentName,
            @NotBlank @Pattern(regexp = Patterns.PHONE, message = Patterns.PHONE_MESSAGE) String phone,
            @NotBlank @Size(max = 100) String childName,
            @Size(max = 64) String className,
            @Size(max = 200) String website) {
    }

    public record HelpReceipt(boolean received) {
    }

    public record HelpRequestResponse(Long id, String parentName, String phone, String childName, String className, Instant createdAt) {
        public static HelpRequestResponse from(ParentHelpRequest r) {
            return new HelpRequestResponse(r.getId(), r.getParentName(), r.getPhone(), r.getChildName(), r.getClassName(), r.getCreatedAt());
        }
    }
}
