package com.projectx.attendance.service;

import com.projectx.attendance.domain.Classroom;
import com.projectx.attendance.domain.Student;
import com.projectx.attendance.domain.TransportBlocker;
import com.projectx.attendance.domain.TransportRequest;
import com.projectx.attendance.domain.TransportRequestSource;
import com.projectx.attendance.domain.TransportRequestStatus;
import com.projectx.attendance.dto.TransportRequestDtos.ChooseRouteRequest;
import com.projectx.attendance.dto.TransportRequestDtos.CreateTransportRequest;
import com.projectx.attendance.dto.TransportRequestDtos.MyTransportRequestResponse;
import com.projectx.attendance.dto.TransportRequestDtos.TransportApprovalResponse;
import com.projectx.attendance.dto.TransportRequestDtos.TransportRequestResponse;
import com.projectx.attendance.repo.ClassroomRepository;
import com.projectx.attendance.repo.StudentRepository;
import com.projectx.attendance.repo.TransportRequestRepository;
import com.projectx.attendance.service.RouteReadinessService.RouteReadiness;
import com.projectx.common.events.AuditEvent;
import com.projectx.common.exception.ConflictException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.web.PageResponse;
import com.projectx.notification.service.NotificationDispatchService;
import com.projectx.people.domain.ParentProfile;
import com.projectx.people.dto.AssignChildRouteStopRequest;
import com.projectx.people.dto.CreateChildRequest;
import com.projectx.people.repo.ParentProfileRepository;
import com.projectx.people.service.ChildService;
import com.projectx.people.service.ParentService;
import com.projectx.school.domain.Route;
import com.projectx.school.domain.RouteStop;
import com.projectx.school.domain.School;
import com.projectx.school.repo.RouteRepository;
import com.projectx.school.repo.RouteStopRepository;
import com.projectx.school.repo.SchoolRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Point;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts a student the school already knows on the school bus, without anyone typing the child's details again.
 * Every request needs two approvals: the platform (bus inspected, driver's papers verified), then the school. Only the
 * school's approval creates the bus record, invites the parent and links the two.
 */
@Service
@Transactional
public class TransportRequestService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    /** Length of children.class_section; a classroom's name and section together can be longer. */
    private static final int MAX_CLASS_SECTION = 64;
    private static final RouteReadiness NO_ROUTE = new RouteReadiness(null, null, null, null, List.of());

    private final TransportRequestRepository requestRepository;
    private final StudentRepository studentRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolRepository schoolRepository;
    private final RouteRepository routeRepository;
    private final RouteStopRepository routeStopRepository;
    private final RouteReadinessService readinessService;
    private final StudentService studentService;
    private final ParentService parentService;
    private final ParentProfileRepository parentProfileRepository;
    private final ChildService childService;
    private final NotificationDispatchService dispatchService;
    private final ApplicationEventPublisher eventPublisher;

    public TransportRequestService(TransportRequestRepository requestRepository, StudentRepository studentRepository,
                                   ClassroomRepository classroomRepository, SchoolRepository schoolRepository,
                                   RouteRepository routeRepository, RouteStopRepository routeStopRepository,
                                   RouteReadinessService readinessService, StudentService studentService,
                                   ParentService parentService, ParentProfileRepository parentProfileRepository,
                                   ChildService childService,
                                   NotificationDispatchService dispatchService, ApplicationEventPublisher eventPublisher) {
        this.requestRepository = requestRepository;
        this.studentRepository = studentRepository;
        this.classroomRepository = classroomRepository;
        this.schoolRepository = schoolRepository;
        this.routeRepository = routeRepository;
        this.routeStopRepository = routeStopRepository;
        this.readinessService = readinessService;
        this.studentService = studentService;
        this.parentService = parentService;
        this.parentProfileRepository = parentProfileRepository;
        this.childService = childService;
        this.dispatchService = dispatchService;
        this.eventPublisher = eventPublisher;
    }

    // ------------------------------------------------------------------ school side

    public TransportRequestResponse create(Long schoolId, CreateTransportRequest request) {
        Student student = studentService.requireStudent(schoolId, request.studentId());
        if (student.isSubscribed()) {
            throw new ConflictException("This student already uses school transport");
        }
        if (requestRepository.existsByStudentIdAndStatusIn(student.getId(), TransportRequestStatus.OPEN)) {
            throw openRequestExists();
        }
        requireStopOnSchoolRoute(schoolId, request.routeId(), request.routeStopId());
        TransportRequest saved = saveNew(new TransportRequest(schoolId, student.getId(), request.routeId(),
                request.routeStopId(), guardianEmail(request, student), CurrentUserContext.get().userId()));
        audit("TRANSPORT_REQUESTED", saved, "studentId=" + student.getId() + " routeId=" + saved.getRouteId());
        return toResponse(saved);
    }

    /** The school answers a parent's request with a route; from here it is checked and approved like any other. */
    public TransportRequestResponse chooseRoute(Long schoolId, Long requestId, ChooseRouteRequest choice) {
        TransportRequest request = requireForSchool(schoolId, requestId);
        requireStopOnSchoolRoute(schoolId, choice.routeId(), choice.routeStopId());
        request.chooseRoute(CurrentUserContext.get().userId(), choice.routeId(), choice.routeStopId());
        audit("TRANSPORT_ROUTE_CHOSEN", request, "routeId=" + choice.routeId());
        return toResponse(request);
    }

    @Transactional(readOnly = true)
    public PageResponse<TransportRequestResponse> listForSchool(Long schoolId, TransportRequestStatus status, Long studentId,
                                                                Integer page, Integer size) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        Pageable pageable = pageable(page, size);
        if (studentId != null) {
            return toPage(requestRepository.findBySchoolIdAndStudentId(schoolId, studentId, pageable));
        }
        return toPage(status == null ? requestRepository.findBySchoolId(schoolId, pageable)
                : requestRepository.findBySchoolIdAndStatus(schoolId, status, pageable));
    }

    /** Second and final approval. Checks the bus and driver again, because either may have changed since the platform approved. */
    public TransportApprovalResponse approveAsSchool(Long schoolId, Long requestId) {
        TransportRequest request = requireForSchool(schoolId, requestId);
        request.approveAsSchool(CurrentUserContext.get().userId());
        requireReady(request);
        if (request.getRouteStopId() == null) {
            throw new ConflictException("The chosen stop is no longer on this route - reject this request and make a new one");
        }

        Student student = studentService.requireStudent(schoolId, request.getStudentId());
        if (student.isSubscribed()) {
            throw new ConflictException("This student already uses school transport");
        }
        ParentService.SchoolParent parent =
                parentService.findOrInviteForSchool(schoolId, request.getGuardianEmail(), student.getGuardianPhone());
        Long childId = childService.createChildAsSchoolAdmin(schoolId, new CreateChildRequest(student.getFirstName(),
                student.getLastName(), student.getDateOfBirth(), classSection(student), parent.parentProfileId(),
                null, student.getGuardianName(), student.getGuardianPhone(), null)).id();
        childService.assignRouteStop(schoolId, childId, new AssignChildRouteStopRequest(request.getRouteId(), request.getRouteStopId()));
        studentService.linkChild(schoolId, student.getId(), childId);
        audit("TRANSPORT_APPROVED_BY_SCHOOL", request, "studentId=" + student.getId() + " childId=" + childId);
        if (request.isFromParent()) {
            dispatchService.dispatch(request.getRequestedByUserId(), "transport.APPROVED", "Your bus request is approved",
                    student.getFirstName() + " can now use the school bus. Open Sunju to see the bus, driver and stop.");
        }
        return new TransportApprovalResponse(toResponse(request), childId, parent.inviteToken());
    }

    public TransportRequestResponse rejectAsSchool(Long schoolId, Long requestId, String reason) {
        TransportRequest request = requireForSchool(schoolId, requestId);
        request.rejectAsSchool(CurrentUserContext.get().userId(), reason.trim());
        audit("TRANSPORT_REJECTED_BY_SCHOOL", request, reason.trim());
        TransportRequestResponse response = toResponse(request);
        if (request.isFromParent()) {
            dispatchService.dispatch(request.getRequestedByUserId(), "transport.REJECTED", "Your bus request was not approved",
                    "The school did not approve the bus request for " + response.studentName() + ": " + reason.trim());
        }
        return response;
    }

    // ------------------------------------------------------------------ parent side

    /**
     * A parent who has just proved they are this student's guardian asks for the bus. The caller must have checked that, and
     * that they agreed; nobody is signed in yet at that point.
     */
    TransportRequest createFromParent(Student student, Long parentUserId, String parentEmail, String note) {
        return saveNew(TransportRequest.fromParent(student.getSchoolId(), student.getId(), parentUserId, parentEmail, note));
    }

    @Transactional(readOnly = true)
    public List<MyTransportRequestResponse> listMine() {
        return toMine(requestRepository.findTop50ByRequestedByUserIdAndSourceOrderByIdDesc(
                CurrentUserContext.get().userId(), TransportRequestSource.PARENT));
    }

    public MyTransportRequestResponse cancelMine(Long requestId) {
        TransportRequest request = requestRepository.findById(requestId)
                .filter(r -> r.isFromParent() && r.getRequestedByUserId().equals(CurrentUserContext.get().userId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Transport request", requestId));
        request.cancelAsParent();
        audit("TRANSPORT_CANCELLED_BY_PARENT", request, "studentId=" + request.getStudentId());
        return toMine(List.of(request)).get(0);
    }

    private List<MyTransportRequestResponse> toMine(List<TransportRequest> requests) {
        Map<Long, Student> students = byId(studentRepository, requests.stream().map(TransportRequest::getStudentId).toList(), Student::getId);
        Map<Long, School> schools = byId(schoolRepository, requests.stream().map(TransportRequest::getSchoolId).toList(), School::getId);
        return requests.stream().map(r -> new MyTransportRequestResponse(r.getId(), r.getStatus(),
                fullName(students.get(r.getStudentId())), schools.get(r.getSchoolId()).getName(),
                // A platform "no" sends the request back to the school; that note is for the school.
                r.getStatus() == TransportRequestStatus.REJECTED ? r.getRejectionReason() : null, r.getCreatedAt())).toList();
    }

    // ------------------------------------------------------------------ platform side (platform-admin only, see the controller)

    @Transactional(readOnly = true)
    public PageResponse<TransportRequestResponse> listForPlatform(TransportRequestStatus status, Integer page, Integer size) {
        Pageable pageable = pageable(page, size);
        return toPage(status == null ? requestRepository.findAll(pageable) : requestRepository.findByStatus(status, pageable), false);
    }

    public TransportRequestResponse approveAsPlatform(Long requestId) {
        TransportRequest request = requireForPlatform(requestId);
        request.approveAsPlatform(CurrentUserContext.get().userId());
        requireReady(request);
        audit("TRANSPORT_APPROVED_BY_PLATFORM", request, "routeId=" + request.getRouteId());
        TransportRequestResponse response = toPlatformResponse(request);
        dispatchService.dispatch(request.getRouteChosenByUserId(), "transport.PLATFORM_APPROVED", "Bus request ready for your approval",
                "Sunju has approved the bus and driver for " + response.studentName() + ". Your approval is needed next.");
        return response;
    }

    public TransportRequestResponse rejectAsPlatform(Long requestId, String reason) {
        TransportRequest request = requireForPlatform(requestId);
        request.rejectAsPlatform(CurrentUserContext.get().userId(), reason.trim());
        audit("TRANSPORT_REJECTED_BY_PLATFORM", request, reason.trim());
        TransportRequestResponse response = toPlatformResponse(request);
        dispatchService.dispatch(request.getRouteChosenByUserId(), "transport.PLATFORM_REJECTED", "Bus request not approved",
                "Sunju could not approve the bus request for " + response.studentName() + ": " + reason.trim());
        return response;
    }

    // ------------------------------------------------------------------ helpers

    private TransportRequest saveNew(TransportRequest request) {
        try {
            return requestRepository.saveAndFlush(request);
        } catch (DataIntegrityViolationException e) {
            throw openRequestExists();
        }
    }

    private static String guardianEmail(CreateTransportRequest request, Student student) {
        String email = request.guardianEmail() == null || request.guardianEmail().isBlank()
                ? student.getGuardianEmail() : request.guardianEmail();
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Add the parent's email address so they can be invited");
        }
        return email.trim();
    }

    private void requireStopOnSchoolRoute(Long schoolId, Long routeId, Long routeStopId) {
        Route route = routeRepository.findById(routeId).filter(r -> schoolId.equals(r.getSchoolId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Route", routeId));
        if (!route.isActive()) {
            throw new ConflictException("This route is not running at the moment");
        }
        routeStopRepository.findById(routeStopId).filter(s -> routeId.equals(s.getRouteId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Route stop", routeStopId));
    }

    private void requireReady(TransportRequest request) {
        RouteReadiness readiness = readinessService.forRoutes(List.of(request.getRouteId())).get(request.getRouteId());
        if (readiness == null) {
            throw new ConflictException("The chosen route no longer exists");
        }
        if (!readiness.blockers().isEmpty()) {
            throw new ConflictException("The bus or driver has not passed the safety checks: "
                    + readiness.blockers().stream().map(b -> b.name().toLowerCase().replace('_', ' ')).collect(Collectors.joining(", ")));
        }
    }

    private TransportRequest requireForSchool(Long schoolId, Long requestId) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        return requestRepository.findByIdAndSchoolId(requestId, schoolId)
                .orElseThrow(() -> ResourceNotFoundException.of("Transport request", requestId));
    }

    private TransportRequest requireForPlatform(Long requestId) {
        return requestRepository.findById(requestId)
                .orElseThrow(() -> ResourceNotFoundException.of("Transport request", requestId));
    }

    private static ConflictException openRequestExists() {
        return new ConflictException("There is already an open bus request for this student");
    }

    private void audit(String action, TransportRequest request, String detail) {
        eventPublisher.publishEvent(AuditEvent.of(action, "TRANSPORT_REQUEST", request.getId(), request.getSchoolId(), detail));
    }

    private String classSection(Student student) {
        return student.getClassroomId() == null ? null
                : classroomRepository.findById(student.getClassroomId()).map(Classroom::displayName)
                        .map(name -> name.length() <= MAX_CLASS_SECTION ? name : name.substring(0, MAX_CLASS_SECTION)).orElse(null);
    }

    private static String fullName(Student student) {
        return (student.getFirstName() + " " + student.getLastName()).trim();
    }

    private static Pageable pageable(Integer page, Integer size) {
        return PageRequest.of(Math.max(page == null ? 0 : page, 0),
                Math.min(Math.max(size == null ? DEFAULT_PAGE_SIZE : size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Order.desc("id")));
    }

    private TransportRequestResponse toResponse(TransportRequest request) {
        return toResponses(List.of(request), true).get(0);
    }

    private TransportRequestResponse toPlatformResponse(TransportRequest request) {
        return toResponses(List.of(request), false).get(0);
    }

    private PageResponse<TransportRequestResponse> toPage(Page<TransportRequest> page) {
        return toPage(page, true);
    }

    private PageResponse<TransportRequestResponse> toPage(Page<TransportRequest> page, boolean withHome) {
        Map<Long, TransportRequestResponse> byId = toResponses(page.getContent(), withHome).stream()
                .collect(Collectors.toMap(TransportRequestResponse::id, Function.identity()));
        return PageResponse.from(page.map(r -> byId.get(r.getId())));
    }

    /** Names for a whole page in a fixed number of queries. */
    private List<TransportRequestResponse> toResponses(List<TransportRequest> requests, boolean withHome) {
        Map<Long, Student> students = byId(studentRepository, requests.stream().map(TransportRequest::getStudentId).toList(), Student::getId);
        Map<Long, Classroom> classrooms = byId(classroomRepository, students.values().stream().map(Student::getClassroomId).toList(), Classroom::getId);
        Map<Long, School> schools = byId(schoolRepository, requests.stream().map(TransportRequest::getSchoolId).toList(), School::getId);
        Map<Long, RouteStop> stops = byId(routeStopRepository, requests.stream().map(TransportRequest::getRouteStopId).toList(), RouteStop::getId);
        Map<Long, RouteReadiness> readiness = readinessService.forRoutes(
                requests.stream().map(TransportRequest::getRouteId).filter(Objects::nonNull).distinct().toList());
        Map<Long, ParentProfile> homes = !withHome ? Map.of() : parentProfileRepository.findByUserIdIn(requests.stream()
                        .filter(TransportRequest::isFromParent).map(TransportRequest::getRequestedByUserId).distinct().toList()).stream()
                .collect(Collectors.toMap(ParentProfile::getUserId, Function.identity()));
        return requests.stream().map(r -> {
            Student student = students.get(r.getStudentId());
            Classroom classroom = classrooms.get(student.getClassroomId());
            RouteStop stop = stops.get(r.getRouteStopId());
            RouteReadiness ready = r.getRouteId() == null ? NO_ROUTE : readiness.get(r.getRouteId());
            Route route = ready.route();
            List<TransportBlocker> blockers = TransportRequestStatus.OPEN.contains(r.getStatus()) ? ready.blockers() : List.of();
            ParentProfile home = r.isFromParent() ? homes.get(r.getRequestedByUserId()) : null;
            Point position = home == null ? null : home.getHomeLocation();
            return new TransportRequestResponse(r.getId(), r.getStatus(), r.getSchoolId(), schools.get(r.getSchoolId()).getName(),
                    student.getId(), fullName(student), classroom == null ? null : classroom.displayName(),
                    student.getGuardianName(), r.getGuardianEmail(),
                    r.getRouteId(), route == null ? null : route.getName(), stop == null ? null : stop.getLabel(),
                    route == null ? null : route.getVehicleId(), ready.vehicle() == null ? null : ready.vehicle().getRegistrationNumber(),
                    ready.inspection() == null ? null : ready.inspection().getValidUntil(),
                    route == null ? null : route.getDriverId(),
                    ready.driver() == null ? null : (ready.driver().getFirstName() + " " + ready.driver().getLastName()).trim(),
                    ready.driver() == null ? null : ready.driver().getLicenseExpiry(),
                    blockers, r.getRejectionReason(), r.getCreatedAt(), r.getPlatformDecidedAt(), r.getSchoolDecidedAt(),
                    r.getSource(), r.getParentNote(), home == null ? null : home.getAddress(),
                    position == null ? null : position.getY(), position == null ? null : position.getX());
        }).toList();
    }

    /** A HashMap-backed lookup, so looking up a null id (no classroom, deleted stop) is simply a miss. */
    private static <T> Map<Long, T> byId(JpaRepository<T, Long> repository, Collection<Long> ids, Function<T, Long> idOf) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        return repository.findAllById(wanted).stream().collect(Collectors.toMap(idOf, Function.identity()));
    }
}
