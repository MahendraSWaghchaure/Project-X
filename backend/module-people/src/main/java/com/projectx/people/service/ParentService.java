package com.projectx.people.service;

import com.projectx.common.events.AuditEvent;
import com.projectx.common.exception.ConflictException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.geo.GeoPoints;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.security.Role;
import com.projectx.identity.domain.UserAccount;
import com.projectx.identity.domain.UserStatus;
import com.projectx.identity.repo.UserAccountRepository;
import com.projectx.identity.security.TokenService;
import com.projectx.identity.service.InvitationService;
import com.projectx.identity.service.UserProvisioningService;
import com.projectx.people.domain.ParentProfile;
import com.projectx.people.dto.CompleteParentProfileRequest;
import com.projectx.people.dto.InviteParentRequest;
import com.projectx.people.dto.InviteParentResponse;
import com.projectx.people.dto.ParentResponse;
import com.projectx.people.repo.ParentProfileRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Point;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class ParentService {

    private final ParentProfileRepository parentProfileRepository;
    private final UserAccountRepository userAccountRepository;
    private final UserProvisioningService userProvisioningService;
    private final InvitationService invitationService;
    private final ApplicationEventPublisher eventPublisher;
    private final TokenService tokenService;

    public ParentService(ParentProfileRepository parentProfileRepository, UserAccountRepository userAccountRepository,
                          UserProvisioningService userProvisioningService, InvitationService invitationService,
                          ApplicationEventPublisher eventPublisher, TokenService tokenService) {
        this.parentProfileRepository = parentProfileRepository;
        this.userAccountRepository = userAccountRepository;
        this.userProvisioningService = userProvisioningService;
        this.invitationService = invitationService;
        this.eventPublisher = eventPublisher;
        this.tokenService = tokenService;
    }

    public InviteParentResponse inviteParent(Long schoolId, InviteParentRequest request) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        return provisionParentInvite(schoolId, request);
    }

    /**
     * Same provisioning as inviteParent, without the school-admin access gate - for callers who've
     * already done their own authorization (e.g. ChildService.inviteGuardian checks the
     * caller is a guardian of the specific child, which is the correct check there, not
     * "is a school admin for this school").
     */
    public InviteParentResponse provisionParentInvite(Long schoolId, InviteParentRequest request) {
        UserAccount user = userProvisioningService.provisionInvited(request.email(), request.phone(), Role.PARENT, null);
        ParentProfile profile = parentProfileRepository.save(new ParentProfile(user.getId(), schoolId, null, null));
        String inviteToken = invitationService.issueInvitation(user.getId());

        return new InviteParentResponse(profile.getId(), user.getEmail(), inviteToken);
    }

    /** The parent a school's child belongs to; {@code inviteToken} is null when that parent already has a working login. */
    public record SchoolParent(Long parentProfileId, String inviteToken) {
    }

    /**
     * Brings a family into a school by email: a new parent is invited, a parent this school invited before is reused (a
     * brother or sister), with a fresh link if they never set a password. An email that belongs to anyone else is a 409.
     * Does no access check of its own - the caller must have checked that the current user may act for this school.
     */
    public SchoolParent findOrInviteForSchool(Long schoolId, String email, String phone) {
        UserAccount account = userAccountRepository.findByEmailIgnoreCase(email).orElse(null);
        if (account == null) {
            InviteParentResponse invited = provisionParentInvite(schoolId, new InviteParentRequest(email, phone));
            return new SchoolParent(invited.parentProfileId(), invited.inviteToken());
        }
        ParentProfile profile = parentProfileRepository.findByUserId(account.getId())
                .filter(p -> account.getRole() == Role.PARENT && schoolId.equals(p.getInvitedBySchoolId()))
                .orElseThrow(() -> new ConflictException("That email is already used by another account"));
        String token = account.getStatus() == UserStatus.INVITED ? invitationService.reissueInvitation(account.getId()) : null;
        return new SchoolParent(profile.getId(), token);
    }

    /** A parent signing up by themselves; {@code phone} is one they have proved is theirs. Position is optional. */
    public record NewParent(Long schoolId, String email, String password, String firstName, String lastName, String phone,
                            String address, Double latitude, Double longitude) {
    }

    /**
     * Creates a working parent account and returns its user id; an email already in use is a 409. Does no check of its own:
     * the caller must have verified that this person is a guardian on that school's register.
     */
    public Long registerSelf(NewParent parent) {
        UserAccount user = userProvisioningService.provision(parent.email(), parent.phone(), parent.password(), Role.PARENT, null);
        ParentProfile profile = new ParentProfile(user.getId(), parent.schoolId(), null, null);
        profile.completeProfile(parent.firstName(), parent.lastName(), parent.phone(), parent.address(),
                pointOrNull(parent.latitude(), parent.longitude()));
        parentProfileRepository.save(profile);
        return user.getId();
    }

    private static Point pointOrNull(Double latitude, Double longitude) {
        return latitude != null && longitude != null ? GeoPoints.toPoint(latitude, longitude) : null;
    }

    public ParentResponse completeMyProfile(CompleteParentProfileRequest request) {
        ParentProfile profile = findByUserIdOrThrow(CurrentUserContext.get().userId());
        profile.completeProfile(request.firstName(), request.lastName(), request.phone(), request.address(),
                pointOrNull(request.latitude(), request.longitude()));
        return toResponse(profile);
    }

    @Transactional(readOnly = true)
    public ParentResponse getMyProfile() {
        return toResponse(findByUserIdOrThrow(CurrentUserContext.get().userId()));
    }

    /** Upload/replace the caller's own profile photo. Real image validation happens in PhotoValidator, not here. */
    public ParentResponse uploadMyPhoto(MultipartFile file) {
        ParentProfile profile = findByUserIdOrThrow(CurrentUserContext.get().userId());
        PhotoValidator.ValidatedPhoto validated = PhotoValidator.validate(file);
        profile.setPhoto(validated.data(), validated.contentType());
        return toResponse(profile);
    }

    public ParentResponse removeMyPhoto() {
        ParentProfile profile = findByUserIdOrThrow(CurrentUserContext.get().userId());
        profile.clearPhoto();
        return toResponse(profile);
    }

    /** Returns the entity (not the DTO) so the controller can stream the raw bytes with the right Content-Type. */
    @Transactional(readOnly = true)
    public ParentProfile getMyPhotoEntity() {
        return findByUserIdOrThrow(CurrentUserContext.get().userId());
    }

    /** Batches the UserAccount lookups (1 query total, not per parent) - same technique as VehicleService.listVehicles. */
    @Transactional(readOnly = true)
    public List<ParentResponse> listParentsForSchool(Long schoolId) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        List<ParentProfile> parents = parentProfileRepository.findByInvitedBySchoolId(schoolId);
        Map<Long, UserAccount> accountsByUserId = userAccountRepository
                .findAllById(parents.stream().map(ParentProfile::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(UserAccount::getId, account -> account));
        return parents.stream()
                .filter(parent -> accountsByUserId.containsKey(parent.getUserId()))
                .map(parent -> ParentResponse.from(parent, accountsByUserId.get(parent.getUserId())))
                .toList();
    }

    /** "Delete" from the school admin's perspective - disabling the login keeps the parent/child/trip history intact and is reversible. */
    public void deactivateParent(Long schoolId, Long parentProfileId) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        ParentProfile parent = findWithinSchoolOrThrow(schoolId, parentProfileId);
        UserAccount account = userAccountRepository.findById(parent.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("No login for this parent"));
        account.setStatus(UserStatus.DISABLED);
        // Without this a deactivated parent kept using the app until their access token expired.
        tokenService.revokeAllForUser(account.getId());
        eventPublisher.publishEvent(AuditEvent.of("PARENT_DEACTIVATED", "PARENT_PROFILE", parent.getId(), schoolId,
                "Parent account " + account.getEmail() + " disabled"));
    }

    ParentProfile findByUserIdOrThrow(Long userId) {
        return parentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent profile not found for current user"));
    }

    private ParentProfile findWithinSchoolOrThrow(Long schoolId, Long parentProfileId) {
        ParentProfile parent = parentProfileRepository.findById(parentProfileId)
                .orElseThrow(() -> ResourceNotFoundException.of("Parent", parentProfileId));
        if (!parent.getInvitedBySchoolId().equals(schoolId)) {
            throw ResourceNotFoundException.of("Parent", parentProfileId);
        }
        return parent;
    }

    private ParentResponse toResponse(ParentProfile parent) {
        UserAccount account = userAccountRepository.findById(parent.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("No login for this parent"));
        return ParentResponse.from(parent, account);
    }
}
