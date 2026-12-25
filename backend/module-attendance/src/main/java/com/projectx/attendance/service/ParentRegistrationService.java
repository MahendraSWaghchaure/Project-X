package com.projectx.attendance.service;

import com.projectx.attendance.domain.Classroom;
import com.projectx.attendance.domain.ParentRegistration;
import com.projectx.attendance.domain.Student;
import com.projectx.attendance.domain.TransportRequestStatus;
import com.projectx.attendance.dto.ParentRegistrationDtos.CompleteRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.MatchedStudent;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.StartRegistrationResponse;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.VerifyCodeResponse;
import com.projectx.attendance.repo.ClassroomRepository;
import com.projectx.attendance.repo.ParentRegistrationRepository;
import com.projectx.attendance.repo.StudentRepository;
import com.projectx.attendance.repo.TransportRequestRepository;
import com.projectx.common.events.AuditEvent;
import com.projectx.common.exception.ConflictException;
import com.projectx.common.exception.GoneException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.exception.TooManyRequestsException;
import com.projectx.common.trace.TraceIds;
import com.projectx.common.validation.PhoneNumbers;
import com.projectx.identity.dto.LoginRequest;
import com.projectx.identity.dto.TokenResponse;
import com.projectx.identity.security.TokenHasher;
import com.projectx.identity.service.AuthService;
import com.projectx.notification.service.NotificationDispatchService;
import com.projectx.people.service.ParentService;
import com.projectx.people.service.ParentService.NewParent;
import com.projectx.school.domain.School;
import com.projectx.school.domain.SchoolStatus;
import com.projectx.school.repo.SchoolRepository;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets a parent sign up by themselves when their child is already on the school register.
 * <ol>
 *   <li>{@code start}: school + mobile number. If the number is on a student's record, a code goes to the contact <em>on the
 *       record</em>, never to what was typed.</li>
 *   <li>{@code verify}: the code proves the number is theirs. Only now is a child's name shown.</li>
 *   <li>{@code complete}: creates the parent's account and one bus request per chosen child, which the school and the
 *       platform still have to approve.</li>
 * </ol>
 * A number that matches nobody gets the same answers as one that does, so this cannot be used to find out which school a
 * child goes to.
 */
@Service
@Transactional
public class ParentRegistrationService {

    static final int MAX_CODES_PER_DAY = 5;
    static final int MAX_ATTEMPTS = 5;
    /** A number on more records than this is not one family's (an office number typed in for a whole class, say). */
    static final int MAX_CHILDREN = 8;
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final Duration SESSION_TTL = Duration.ofMinutes(30);
    private static final int CODE_BOUND = 1_000_000;
    private static final String GONE_MESSAGE = "This code no longer works. Ask for a new one.";
    private static final String TEMPLATE = "registration.CODE";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ParentRegistrationRepository registrationRepository;
    private final StudentRepository studentRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolRepository schoolRepository;
    private final TransportRequestRepository transportRequestRepository;
    private final TransportRequestService transportRequestService;
    private final SchoolOfficeNotifier officeNotifier;
    private final ParentService parentService;
    private final AuthService authService;
    private final NotificationDispatchService dispatchService;
    private final ApplicationEventPublisher eventPublisher;
    private final boolean exposeDevCode;

    public ParentRegistrationService(ParentRegistrationRepository registrationRepository, StudentRepository studentRepository,
                                     ClassroomRepository classroomRepository, SchoolRepository schoolRepository,
                                     TransportRequestRepository transportRequestRepository,
                                     TransportRequestService transportRequestService, SchoolOfficeNotifier officeNotifier,
                                     ParentService parentService, AuthService authService,
                                     NotificationDispatchService dispatchService, ApplicationEventPublisher eventPublisher,
                                     @Value("${projectx.parent-registration.expose-dev-code:false}") boolean exposeDevCode) {
        this.registrationRepository = registrationRepository;
        this.studentRepository = studentRepository;
        this.classroomRepository = classroomRepository;
        this.schoolRepository = schoolRepository;
        this.transportRequestRepository = transportRequestRepository;
        this.transportRequestService = transportRequestService;
        this.officeNotifier = officeNotifier;
        this.parentService = parentService;
        this.authService = authService;
        this.dispatchService = dispatchService;
        this.eventPublisher = eventPublisher;
        this.exposeDevCode = exposeDevCode;
    }

    public StartRegistrationResponse start(StartRegistrationRequest request) {
        requireActiveSchool(request.schoolId());
        String phone = PhoneNumbers.canonical(request.phone());
        Instant now = Instant.now();
        if (registrationRepository.countByPhoneAndCreatedAtAfter(phone, now.minus(Duration.ofDays(1))) >= MAX_CODES_PER_DAY) {
            throw new TooManyRequestsException("Too many codes were asked for with this number today. Try again tomorrow.");
        }

        List<Student> students = findStudents(request.schoolId(), phone);
        String token = TokenHasher.newOpaqueToken();
        String code = students.isEmpty() ? null : "%06d".formatted(RANDOM.nextInt(CODE_BOUND));
        Instant expiresAt = now.plus(CODE_TTL);
        registrationRepository.save(new ParentRegistration(request.schoolId(), phone, TokenHasher.sha256(token),
                code == null ? null : hashCode(token, code), expiresAt));
        if (code != null) {
            sendCode(students, code);
        }
        return new StartRegistrationResponse(token, expiresAt, exposeDevCode ? code : null);
    }

    /** A wrong code is answered with a 400 but must still cost an attempt, hence noRollbackFor. */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public VerifyCodeResponse verify(VerifyCodeRequest request) {
        String tokenHash = TokenHasher.sha256(request.token());
        Instant now = Instant.now();
        if (registrationRepository.spendAttempt(tokenHash, MAX_ATTEMPTS, now) != 1) {
            throw new GoneException(GONE_MESSAGE);
        }
        ParentRegistration registration = require(tokenHash);
        if (registration.getCodeHash() == null || !sameHash(registration.getCodeHash(), hashCode(request.token(), request.code()))) {
            throw new IllegalArgumentException("That code is not right. Check it and try again.");
        }
        Instant expiresAt = now.plus(SESSION_TTL);
        if (registrationRepository.markVerified(registration.getId(), now, expiresAt) != 1) {
            throw new GoneException(GONE_MESSAGE);
        }
        audit(null, "PARENT_PHONE_VERIFIED", registration.getId(), registration.getSchoolId(), "Code confirmed for self-registration");
        return new VerifyCodeResponse(expiresAt, toMatches(findStudents(registration.getSchoolId(), registration.getPhone())));
    }

    public TokenResponse complete(CompleteRegistrationRequest request) {
        String tokenHash = TokenHasher.sha256(request.token());
        // Rolled back with everything else if a later step refuses, so the parent can correct the form and send it again.
        if (registrationRepository.markCompleted(tokenHash, Instant.now()) != 1) {
            throw new GoneException("This sign-up has expired. Please start again.");
        }
        ParentRegistration registration = require(tokenHash);
        requireActiveSchool(registration.getSchoolId());
        List<Student> chosen = chosenStudents(registration, new HashSet<>(request.studentIds()));

        String email = request.email().trim();
        Long parentUserId = parentService.registerSelf(new NewParent(registration.getSchoolId(), email, request.password(),
                request.firstName().trim(), request.lastName().trim(), chosen.get(0).getGuardianPhone(), request.address().trim(),
                request.latitude(), request.longitude()));
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        for (Student student : chosen) {
            Long requestId = transportRequestService.createFromParent(student, parentUserId, email, note).getId();
            audit(parentUserId, "TRANSPORT_REQUESTED", requestId, student.getSchoolId(),
                    "studentId=" + student.getId() + " by parent, guardian consent given");
        }
        officeNotifier.notifyAdmins(registration.getSchoolId(), "transport.PARENT_REQUEST", "New bus request from a parent",
                "A parent has registered and asked for the school bus. Open Bus requests to choose a route.");
        return authService.login(new LoginRequest(email, request.password()));
    }

    // ------------------------------------------------------------------ helpers

    /** Exactly the chosen students, every one of them this number's and free to ask for the bus. */
    private List<Student> chosenStudents(ParentRegistration registration, Set<Long> wantedIds) {
        List<Student> chosen = findStudents(registration.getSchoolId(), registration.getPhone()).stream()
                .filter(s -> wantedIds.contains(s.getId())).toList();
        if (chosen.size() != wantedIds.size()) {
            throw new ResourceNotFoundException("One of the chosen children could not be found");
        }
        if (toMatches(chosen).stream().anyMatch(m -> !m.available())) {
            throw new ConflictException("One of the chosen children already uses the bus or has an open request");
        }
        return chosen;
    }

    private List<Student> findStudents(Long schoolId, String canonicalPhone) {
        List<Student> students = studentRepository
                .findByGuardianPhoneEnding(schoolId, PhoneNumbers.lastTenDigits(canonicalPhone)).stream()
                .filter(s -> PhoneNumbers.canonical(s.getGuardianPhone()).equals(canonicalPhone)).toList();
        return students.size() > MAX_CHILDREN ? List.of() : students;
    }

    private List<MatchedStudent> toMatches(List<Student> students) {
        Map<Long, String> classNames = classroomRepository
                .findAllById(students.stream().map(Student::getClassroomId).filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Classroom::getId, Classroom::displayName));
        Set<Long> requested = Set.copyOf(transportRequestRepository.findStudentIdsWithStatusIn(
                students.stream().map(Student::getId).toList(), TransportRequestStatus.OPEN));
        return students.stream().map(s -> new MatchedStudent(s.getId(), s.getFirstName(), s.getLastName(),
                s.getClassroomId() == null ? null : classNames.get(s.getClassroomId()),
                !s.isSubscribed() && !requested.contains(s.getId()))).toList();
    }

    /** By SMS, and also by email when every matched record names the same address (so no one learns of a child not theirs). */
    private void sendCode(List<Student> students, String code) {
        String text = "is your Sunju code. It works for " + CODE_TTL.toMinutes() + " minutes. Do not share it with anyone.";
        dispatchService.dispatchSmsToNumber(students.get(0).getGuardianPhone(), TEMPLATE, code + " " + text, "[code] " + text);
        List<String> emails = students.stream().map(Student::getGuardianEmail).map(e -> e == null ? "" : e.trim().toLowerCase())
                .distinct().toList();
        if (emails.size() == 1 && !emails.get(0).isEmpty()) {
            dispatchService.dispatchEmailToAddress(emails.get(0), TEMPLATE, "Your Sunju code", code + " " + text, "[code] " + text);
        }
    }

    private void requireActiveSchool(Long schoolId) {
        schoolRepository.findById(schoolId).map(School::getStatus).filter(s -> s == SchoolStatus.ACTIVE)
                .orElseThrow(() -> ResourceNotFoundException.of("School", schoolId));
    }

    private ParentRegistration require(String tokenHash) {
        return registrationRepository.findByTokenHash(tokenHash).orElseThrow(() -> new GoneException(GONE_MESSAGE));
    }

    /** Salted with the session token, which is never stored, so a leaked table cannot be searched for the million possible codes. */
    private static String hashCode(String token, String code) {
        return TokenHasher.sha256(token + ":" + code);
    }

    private static boolean sameHash(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    /** Nobody is signed in during registration, so the actor is written out by hand. */
    private void audit(Long actorUserId, String action, Long entityId, Long schoolId, String detail) {
        eventPublisher.publishEvent(new AuditEvent(actorUserId, "parent-self-registration", "PARENT", action,
                actorUserId == null ? "PARENT_REGISTRATION" : "TRANSPORT_REQUEST", entityId, schoolId, detail, Instant.now(),
                MDC.get(TraceIds.MDC_KEY)));
    }
}
