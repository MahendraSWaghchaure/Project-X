package com.projectx.attendance.service;

import com.projectx.common.security.Role;
import com.projectx.identity.domain.UserAccount;
import com.projectx.identity.repo.UserAccountRepository;
import com.projectx.notification.service.NotificationDispatchService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** Tells a school's admins that something is waiting for them. */
@Component
class SchoolOfficeNotifier {

    private static final int MAX_ADMINS_NOTIFIED = 20;

    private final UserAccountRepository userAccountRepository;
    private final NotificationDispatchService dispatchService;

    SchoolOfficeNotifier(UserAccountRepository userAccountRepository, NotificationDispatchService dispatchService) {
        this.userAccountRepository = userAccountRepository;
        this.dispatchService = dispatchService;
    }

    void notifyAdmins(Long schoolId, String templateKey, String subject, String body) {
        userAccountRepository.findBySchoolIdAndRole(schoolId, Role.SCHOOL_ADMIN, PageRequest.of(0, MAX_ADMINS_NOTIFIED))
                .getContent().stream().filter(UserAccount::isActive)
                .forEach(admin -> dispatchService.dispatch(admin.getId(), templateKey, subject, body));
    }
}
