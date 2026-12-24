package com.projectx.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.projectx.common.web.ApiResponse;
import com.projectx.identity.dto.AcceptInvitationRequest;
import com.projectx.identity.dto.TokenResponse;
import com.projectx.people.dto.ChildResponse;
import com.projectx.people.dto.CreateChildRequest;
import com.projectx.people.dto.InviteParentRequest;
import com.projectx.people.dto.InviteParentResponse;
import com.projectx.people.dto.ParentResponse;
import com.projectx.people.service.PhotoValidator;
import com.projectx.school.dto.CreateSchoolRequest;
import com.projectx.school.dto.SchoolResponse;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestTemplate;

/**
 * Real end-to-end coverage of profile-photo upload/replace/remove/serve for a parent's own photo
 * and their child's photo: a real small JPEG/PNG fixture is encoded in-memory (no binary files
 * checked into the repo), uploaded over real multipart HTTP, and the GET is checked byte-for-byte
 * against what was uploaded - not just "200 OK". Also covers the guardian-only write/read rule,
 * the school-staff read path, and real rejection of an oversized or non-image upload.
 */
class ProfilePhotoUploadTest extends IntegrationTestBase {

    // A plain RestTemplate (separate from the base class's private one) so this test can send
    // multipart/form-data bodies and read raw (non-ApiResponse-wrapped) byte[] responses.
    private final RestTemplate rawTemplate = buildRawTemplate();

    private static RestTemplate buildRawTemplate() {
        RestTemplate template = new RestTemplate(new JdkClientHttpRequestFactory());
        template.setErrorHandler(new DefaultResponseErrorHandler() {
            @Override
            public void handleError(URI url, HttpMethod method, ClientHttpResponse response) {
                // no-op: this test reads status/body directly on every status code
            }
        });
        return template;
    }

    private record SchoolFixture(Long schoolId, String schoolAdminToken, String parentToken) {
    }

    private SchoolFixture createSchoolAndParent(String platformToken) {
        String schoolAdminEmail = unique("photoadmin") + "@test.example";
        var createSchoolRequest = new CreateSchoolRequest(unique("Photo School "), "1 Test Rd", "Pune", null, null,
                null, null, null, 18.5204, 73.8567, 300, null, "Admin", "User", schoolAdminEmail, "Sunju#Test2026");
        ResponseEntity<ApiResponse<SchoolResponse>> schoolResponse = exchange(
                "/schools", HttpMethod.POST, createSchoolRequest, platformToken, new ParameterizedTypeReference<>() {});
        assertSuccess(schoolResponse);
        Long schoolId = schoolResponse.getBody().data().id();
        String schoolAdminToken = login(schoolAdminEmail, "Sunju#Test2026");

        var inviteRequest = new InviteParentRequest(unique("parent") + "@test.example", null);
        ResponseEntity<ApiResponse<InviteParentResponse>> inviteResponse = exchange(
                "/schools/" + schoolId + "/parents/invitations", HttpMethod.POST, inviteRequest, schoolAdminToken,
                new ParameterizedTypeReference<>() {});
        assertSuccess(inviteResponse);
        String inviteToken = inviteResponse.getBody().data().inviteToken();

        ResponseEntity<ApiResponse<TokenResponse>> acceptResponse = exchange(
                "/auth/invitations/" + inviteToken + "/accept", HttpMethod.POST,
                new AcceptInvitationRequest("Sunju#Test2026"), null, new ParameterizedTypeReference<>() {});
        assertSuccess(acceptResponse);
        String parentToken = acceptResponse.getBody().data().accessToken();

        return new SchoolFixture(schoolId, schoolAdminToken, parentToken);
    }

    private Long createChild(String parentToken) {
        var createChildRequest = new CreateChildRequest("Child", "Test", null, "1A", null, null, null, null, null);
        ResponseEntity<ApiResponse<ChildResponse>> childResponse = exchange(
                "/parents/me/children", HttpMethod.POST, createChildRequest, parentToken, new ParameterizedTypeReference<>() {});
        assertSuccess(childResponse);
        return childResponse.getBody().data().id();
    }

    private static byte[] encodeImage(String format) {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 8; y++) {
                image.setRGB(x, y, Color.RED.getRGB());
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            boolean wrote = ImageIO.write(image, format, out);
            if (!wrote) {
                throw new IllegalStateException("No ImageIO writer for " + format);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private <T> ResponseEntity<ApiResponse<T>> uploadPhoto(String path, byte[] fileBytes, String filename,
            String declaredContentType, String bearerToken, ParameterizedTypeReference<ApiResponse<T>> responseType) {
        ByteArrayResource resource = new ByteArrayResource(fileBytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        HttpHeaders filePartHeaders = new HttpHeaders();
        filePartHeaders.setContentType(MediaType.parseMediaType(declaredContentType));
        HttpEntity<ByteArrayResource> filePart = new HttpEntity<>(resource, filePartHeaders);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", filePart);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);
        return rawTemplate.exchange("http://localhost:" + port + path, HttpMethod.POST, requestEntity, responseType);
    }

    private ResponseEntity<byte[]> getRawPhoto(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return rawTemplate.exchange("http://localhost:" + port + path, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    @Test
    void parentCanUploadReplaceAndRemoveOwnPhoto() {
        String platformToken = platformAdminToken();
        SchoolFixture fixture = createSchoolAndParent(platformToken);

        byte[] jpeg = encodeImage("jpg");
        ResponseEntity<ApiResponse<ParentResponse>> upload = uploadPhoto("/parents/me/photo", jpeg, "me.jpg",
                "image/jpeg", fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(upload);
        assertThat(upload.getBody().data().hasPhoto()).isTrue();
        assertThat(upload.getBody().data().photoUpdatedAt()).isNotNull();

        ResponseEntity<byte[]> get = getRawPhoto("/parents/me/photo", fixture.parentToken());
        assertThat(get.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(get.getBody()).isEqualTo(jpeg);

        // Replace with a PNG - same endpoint, different real image.
        byte[] png = encodeImage("png");
        ResponseEntity<ApiResponse<ParentResponse>> replace = uploadPhoto("/parents/me/photo", png, "me.png",
                "image/png", fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(replace);
        ResponseEntity<byte[]> getAfterReplace = getRawPhoto("/parents/me/photo", fixture.parentToken());
        assertThat(getAfterReplace.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getAfterReplace.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(getAfterReplace.getBody()).isEqualTo(png);

        // Confirm getMyProfile also reflects hasPhoto/photoUpdatedAt, not just the upload response.
        ResponseEntity<ApiResponse<ParentResponse>> myProfile = exchange("/parents/me", HttpMethod.GET, null,
                fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(myProfile);
        assertThat(myProfile.getBody().data().hasPhoto()).isTrue();

        ResponseEntity<ApiResponse<ParentResponse>> deleted = exchange("/parents/me/photo", HttpMethod.DELETE, null,
                fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(deleted);
        assertThat(deleted.getBody().data().hasPhoto()).isFalse();
        assertThat(deleted.getBody().data().photoUpdatedAt()).isNull();

        ResponseEntity<byte[]> getAfterDelete = getRawPhoto("/parents/me/photo", fixture.parentToken());
        assertThat(getAfterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void parentCanManageChildPhotoAndNonGuardianIsBlockedWhileStaffCanRead() {
        String platformToken = platformAdminToken();
        SchoolFixture fixture = createSchoolAndParent(platformToken);
        Long childId = createChild(fixture.parentToken());

        byte[] jpeg = encodeImage("jpg");
        ResponseEntity<ApiResponse<ChildResponse>> upload = uploadPhoto(
                "/parents/me/children/" + childId + "/photo", jpeg, "child.jpg", "image/jpeg",
                fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(upload);
        assertThat(upload.getBody().data().hasPhoto()).isTrue();

        ResponseEntity<byte[]> get = getRawPhoto("/parents/me/children/" + childId + "/photo", fixture.parentToken());
        assertThat(get.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(get.getBody()).isEqualTo(jpeg);

        // Confirm listMyChildren also reflects hasPhoto.
        ResponseEntity<ApiResponse<java.util.List<ChildResponse>>> myChildren = exchange(
                "/parents/me/children", HttpMethod.GET, null, fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(myChildren);
        assertThat(myChildren.getBody().data().stream().filter(c -> c.id().equals(childId)).findFirst().orElseThrow().hasPhoto())
                .isTrue();

        // A second, unrelated parent (different school) is not a guardian of this child - must be blocked both ways.
        SchoolFixture otherFixture = createSchoolAndParent(platformToken);
        ResponseEntity<byte[]> blockedGet = getRawPhoto("/parents/me/children/" + childId + "/photo", otherFixture.parentToken());
        assertThat(blockedGet.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND);

        ResponseEntity<ApiResponse<ChildResponse>> blockedUpload = uploadPhoto(
                "/parents/me/children/" + childId + "/photo", jpeg, "child.jpg", "image/jpeg",
                otherFixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertThat(blockedUpload.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND);

        // This child's OWN school admin (staff who can already see this child elsewhere) CAN read the photo.
        ResponseEntity<byte[]> staffGet = getRawPhoto("/schools/" + fixture.schoolId() + "/children/" + childId + "/photo",
                fixture.schoolAdminToken());
        assertThat(staffGet.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(staffGet.getBody()).isEqualTo(jpeg);

        // The OTHER school's admin (not this child's school) must NOT be able to read it.
        ResponseEntity<byte[]> wrongSchoolStaffGet = getRawPhoto(
                "/schools/" + otherFixture.schoolId() + "/children/" + childId + "/photo", otherFixture.schoolAdminToken());
        assertThat(wrongSchoolStaffGet.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND);

        ResponseEntity<ApiResponse<ChildResponse>> deleted = exchange("/parents/me/children/" + childId + "/photo",
                HttpMethod.DELETE, null, fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertSuccess(deleted);
        assertThat(deleted.getBody().data().hasPhoto()).isFalse();

        ResponseEntity<byte[]> getAfterDelete = getRawPhoto("/parents/me/children/" + childId + "/photo", fixture.parentToken());
        assertThat(getAfterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void oversizedUploadIsRejectedWithA400() {
        String platformToken = platformAdminToken();
        SchoolFixture fixture = createSchoolAndParent(platformToken);

        // Real JPEG magic bytes up front, then padded well past the 3MB cap - this exercises the
        // explicit PhotoValidator size check (and, depending on exact size, Spring's own
        // max-file-size guard), never trusting the client's declared size/type either way.
        byte[] real = encodeImage("jpg");
        byte[] oversized = new byte[PhotoValidator.MAX_BYTES + 500_000];
        System.arraycopy(real, 0, oversized, 0, real.length);

        ResponseEntity<ApiResponse<Object>> response = uploadPhoto("/parents/me/photo", oversized, "huge.jpg",
                "image/jpeg", fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void nonImageUploadIsRejectedEvenWithAnImageContentTypeDeclared() {
        String platformToken = platformAdminToken();
        SchoolFixture fixture = createSchoolAndParent(platformToken);

        // Declares image/jpeg but is actually an SVG (script-capable) - must be rejected by real
        // magic-byte sniffing, not by trusting this declared content type.
        byte[] fakeSvg = "<svg xmlns='http://www.w3.org/2000/svg' onload='alert(1)'></svg>".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<ApiResponse<Object>> response = uploadPhoto("/parents/me/photo", fakeSvg, "evil.svg.jpg",
                "image/jpeg", fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Plain garbage bytes with no recognizable image signature at all.
        byte[] garbage = "not an image, just text".getBytes(StandardCharsets.UTF_8);
        ResponseEntity<ApiResponse<Object>> response2 = uploadPhoto("/parents/me/photo", garbage, "garbage.jpg",
                "image/jpeg", fixture.parentToken(), new ParameterizedTypeReference<>() {});
        assertThat(response2.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
