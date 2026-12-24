package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.validation.StrongPasswordValidator;
import com.projectx.common.web.ApiResponse;
import com.projectx.school.dto.CreateSchoolRequest;
import com.projectx.school.dto.SchoolResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Regression tests for the security assessment's SEC-01 (token revocation), SEC-02 (weak passwords), SEC-03 (HSTS) and API-09 (body size). */
class SecurityHardeningTest extends IntegrationTestBase {

    private CreateSchoolRequest schoolRequest(String adminEmail, String adminPassword) {
        return new CreateSchoolRequest(unique("Sec School "), "1 Test Rd", "Pune", null, null,
                null, null, null, 18.5204, 73.8567, 300, null, "Admin", "User", adminEmail, adminPassword);
    }

    private String newSchoolAdminToken() {
        String email = unique("secadmin") + "@test.example";
        ResponseEntity<ApiResponse<SchoolResponse>> created = exchange("/schools", HttpMethod.POST,
                schoolRequest(email, "Sunju#Test2026"), platformAdminToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(created);
        return login(email, "Sunju#Test2026");
    }

    @Test
    void logoutImmediatelyInvalidatesTheAccessTokenAlreadyIssued() {
        String token = newSchoolAdminToken();
        ResponseEntity<ApiResponse<Object>> before = exchange("/auth/logout", HttpMethod.POST, null, token,
                new ParameterizedTypeReference<>() {});
        assertSuccess(before);

        ResponseEntity<ApiResponse<Object>> replay = exchange("/schools", HttpMethod.GET, null, token,
                new ParameterizedTypeReference<>() {});
        assertStatus(replay, HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aFreshLoginAfterLogoutStillWorks() {
        String email = unique("relogin") + "@test.example";
        assertSuccess(exchange("/schools", HttpMethod.POST, schoolRequest(email, "Sunju#Test2026"), platformAdminToken(),
                new ParameterizedTypeReference<ApiResponse<SchoolResponse>>() {}));
        String first = login(email, "Sunju#Test2026");
        assertSuccess(exchange("/auth/logout", HttpMethod.POST, null, first, new ParameterizedTypeReference<ApiResponse<Object>>() {}));

        String second = login(email, "Sunju#Test2026");
        ResponseEntity<ApiResponse<Object>> response = exchange("/auth/logout", HttpMethod.POST, null, second,
                new ParameterizedTypeReference<>() {});
        assertSuccess(response);
    }

    @Test
    void commonPasswordsAreRejectedWhenCreatingASchoolAdmin() {
        String platformToken = platformAdminToken();
        for (String weak : new String[] {"password", "Password123", "12345678", "qwertyuiop", "aaaaaaaaaa"}) {
            ResponseEntity<ApiResponse<SchoolResponse>> response = exchange("/schools", HttpMethod.POST,
                    schoolRequest(unique("weak") + "@test.example", weak), platformToken, new ParameterizedTypeReference<>() {});
            assertStatus(response, HttpStatus.BAD_REQUEST);
        }
    }

    @Test
    void passwordRuleUnit() {
        assertThat(StrongPasswordValidator.isStrong("password")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("PASSWORD1")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("short1!")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("abababab")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("Sunju#Test2026")).isTrue();
        assertThat(StrongPasswordValidator.isStrong("blue tiger river lamp")).isTrue();
    }

    @Test
    void hstsHeaderIsSentEvenOverPlainHttpBehindTheProxy() {
        ResponseEntity<ApiResponse<Object>> response = exchange("/schools", HttpMethod.GET, null, null,
                new ParameterizedTypeReference<>() {});
        assertThat(response.getHeaders().getFirst("Strict-Transport-Security"))
                .startsWith("max-age=63072000").contains("includeSubDomains");
    }

    @Test
    void oversizedJsonBodiesAreRejectedBeforeParsing() {
        // API-09: a 2 MB body to an anonymous endpoint used to be read and parsed in full.
        java.util.Map<String, String> huge = java.util.Map.of("email", "x@test.example", "password", "a".repeat(2_000_000));
        ResponseEntity<ApiResponse<Object>> response = exchange("/auth/login", HttpMethod.POST, huge, null,
                new ParameterizedTypeReference<>() {});
        assertThat(response.getStatusCode().value()).isEqualTo(413);

        // A normal-sized login still goes through the usual path (wrong password -> 401, not 413).
        ResponseEntity<ApiResponse<Object>> normal = exchange("/auth/login", HttpMethod.POST,
                java.util.Map.of("email", "x@test.example", "password", "Wrong#Pass2026"), null, new ParameterizedTypeReference<>() {});
        assertStatus(normal, HttpStatus.UNAUTHORIZED);
    }
}
