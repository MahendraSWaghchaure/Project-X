package com.projectx.attendance.service;

import com.projectx.attendance.domain.ParentHelpRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpReceipt;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequest;
import com.projectx.attendance.dto.ParentRegistrationDtos.HelpRequestResponse;
import com.projectx.attendance.repo.ParentHelpRequestRepository;
import com.projectx.common.events.AuditEvent;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.exception.TooManyRequestsException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.validation.PhoneNumbers;
import com.projectx.common.web.PageResponse;
import com.projectx.school.domain.SchoolStatus;
import com.projectx.school.repo.SchoolRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Messages to the school office from parents whose number did not match. The sender is never told whether the child is there. */
@Service
@Transactional
public class ParentHelpService {

    static final int MAX_PER_PHONE_PER_DAY = 3;
    private static final int MAX_PER_SCHOOL_PER_DAY = 100;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final ParentHelpRequestRepository repository;
    private final SchoolRepository schoolRepository;
    private final SchoolOfficeNotifier officeNotifier;
    private final ApplicationEventPublisher eventPublisher;

    public ParentHelpService(ParentHelpRequestRepository repository, SchoolRepository schoolRepository,
                             SchoolOfficeNotifier officeNotifier, ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.schoolRepository = schoolRepository;
        this.officeNotifier = officeNotifier;
        this.eventPublisher = eventPublisher;
    }

    public HelpReceipt submit(HelpRequest request) {
        if (request.website() != null && !request.website().isBlank()) {
            return new HelpReceipt(true);
        }
        schoolRepository.findById(request.schoolId()).filter(s -> s.getStatus() == SchoolStatus.ACTIVE)
                .orElseThrow(() -> ResourceNotFoundException.of("School", request.schoolId()));
        String phone = PhoneNumbers.canonical(request.phone());
        Instant dayAgo = Instant.now().minus(Duration.ofDays(1));
        if (repository.countByPhoneAndCreatedAtAfter(phone, dayAgo) >= MAX_PER_PHONE_PER_DAY
                || repository.countBySchoolIdAndCreatedAtAfter(request.schoolId(), dayAgo) >= MAX_PER_SCHOOL_PER_DAY) {
            throw new TooManyRequestsException("Too many messages were sent today. Please call the school office.");
        }
        // One nudge per batch: while messages are already waiting, more of them do not send more notifications.
        boolean nothingWaiting = !repository.existsBySchoolIdAndHandledAtIsNull(request.schoolId());
        repository.save(new ParentHelpRequest(request.schoolId(), clean(request.parentName()), phone, clean(request.childName()),
                request.className() == null || request.className().isBlank() ? null : clean(request.className())));
        if (nothingWaiting) {
            // The text is written by a stranger, so it stays out of the notification.
            officeNotifier.notifyAdmins(request.schoolId(), "transport.PARENT_HELP", "A parent needs help registering",
                    "A parent could not be matched to a student record. Open Bus requests to see the message.");
        }
        return new HelpReceipt(true);
    }

    @Transactional(readOnly = true)
    public PageResponse<HelpRequestResponse> listWaiting(Long schoolId, Integer page, Integer size) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        return PageResponse.from(repository.findBySchoolIdAndHandledAtIsNull(schoolId, PageRequest.of(
                Math.max(page == null ? 0 : page, 0), Math.min(Math.max(size == null ? DEFAULT_PAGE_SIZE : size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.asc("id")))).map(HelpRequestResponse::from));
    }

    public HelpRequestResponse markHandled(Long schoolId, Long requestId) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        ParentHelpRequest request = repository.findByIdAndSchoolId(requestId, schoolId)
                .orElseThrow(() -> ResourceNotFoundException.of("Message", requestId));
        request.markHandled(CurrentUserContext.get().userId());
        eventPublisher.publishEvent(AuditEvent.of("PARENT_HELP_HANDLED", "PARENT_HELP_REQUEST", requestId, schoolId, "Marked as handled"));
        return HelpRequestResponse.from(request);
    }

    private static String clean(String text) {
        return text.replaceAll("\\p{Cntrl}", " ").trim();
    }
}
