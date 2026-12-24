package com.projectx.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Password-strength rule for every endpoint that SETS a password (invite accept, reset, school
 * admin creation, driver creation/self-registration). Follows NIST 800-63B: length plus a
 * common/breached-password blocklist, not arbitrary "one uppercase + one symbol" rules.
 * Never put this on the login DTO - existing accounts with older passwords must still log in.
 * A null value passes; pair with {@code @NotBlank} where the field is required.
 */
@Documented
@Constraint(validatedBy = StrongPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface StrongPassword {

    String message() default "must be 8-128 characters and not a commonly used password";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
