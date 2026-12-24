package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.web.ApiResponse;
import com.projectx.people.dto.InviteParentRequest;
import com.projectx.people.dto.InviteParentResponse;
import com.projectx.people.dto.ParentResponse;
import com.projectx.school.dto.CreateSchoolRequest;
import com.projectx.school.dto.SchoolResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * QA BUG-01: GET /schools/{id}/parents used to issue one UserAccount lookup per parent
 * (ParentService.toResponse), which hung indefinitely once a school had a realistic number of
 * parents. This confirms the batched listParentsForSchool actually returns every invited parent,
 * correctly matched to their own account - not just that it responds quickly.
 */
class SchoolParentsListTest extends IntegrationTestBase {

    @Test
    void listsEveryInvitedParentWithTheRightAccountMatched() {
        String platformToken = platformAdminToken();

        String schoolAdminEmail = unique("schooladmin") + "@test.example";
        var createSchoolRequest = new CreateSchoolRequest(unique("Parents School "), "1 Test Rd", "Pune", null, null,
                null, null, null, 18.5204, 73.8567, 300, null, "Admin", "User", schoolAdminEmail, "Sunju#Test2026");
        ResponseEntity<ApiResponse<SchoolResponse>> schoolResponse = exchange(
                "/schools", HttpMethod.POST, createSchoolRequest, platformToken, new ParameterizedTypeReference<>() {});
        assertSuccess(schoolResponse);
        Long schoolId = schoolResponse.getBody().data().id();
        String schoolAdminToken = login(schoolAdminEmail, "Sunju#Test2026");

        int parentCount = 15;
        List<String> invitedEmails = new java.util.ArrayList<>();
        for (int i = 0; i < parentCount; i++) {
            String email = unique("parent" + i) + "@test.example";
            invitedEmails.add(email);
            ResponseEntity<ApiResponse<InviteParentResponse>> inviteResponse = exchange(
                    "/schools/" + schoolId + "/parents/invitations", HttpMethod.POST,
                    new InviteParentRequest(email, null), schoolAdminToken, new ParameterizedTypeReference<>() {});
            assertSuccess(inviteResponse);
        }

        ResponseEntity<ApiResponse<List<ParentResponse>>> listResponse = exchange(
                "/schools/" + schoolId + "/parents", HttpMethod.GET, null, schoolAdminToken,
                new ParameterizedTypeReference<>() {});
        assertSuccess(listResponse);
        List<ParentResponse> parents = listResponse.getBody().data();
        assertThat(parents).hasSize(parentCount);
        assertThat(parents).extracting(ParentResponse::email).containsExactlyInAnyOrderElementsOf(invitedEmails);
        assertThat(parents).extracting(ParentResponse::invitedBySchoolId).allMatch(id -> id.equals(schoolId));
    }
}
