package com.projectx.notification.service;

import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.web.PageResponse;
import com.projectx.notification.domain.NotificationCategory;
import com.projectx.notification.domain.NotificationRecord;
import com.projectx.notification.dto.NotificationRecordResponse;
import com.projectx.notification.repo.NotificationRecordRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

/** The signed-in user's own notification history, newest first, optionally narrowed to one category. */
@Service
public class NotificationFeedService {

    static final int MAX_PAGE_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final NotificationRecordRepository notificationRecordRepository;

    public NotificationFeedService(NotificationRecordRepository notificationRecordRepository) {
        this.notificationRecordRepository = notificationRecordRepository;
    }

    /** @param category null for every notification */
    public PageResponse<NotificationRecordResponse> listMine(NotificationCategory category, Pageable pageable) {
        Specification<NotificationRecord> filter = sentTo(CurrentUserContext.get().userId());
        if (category != null) {
            filter = filter.and(inCategory(category));
        }
        PageRequest page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE), NEWEST_FIRST);
        return PageResponse.from(notificationRecordRepository.findAll(filter, page).map(NotificationRecordResponse::from));
    }

    private static Specification<NotificationRecord> sentTo(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("recipientUserId"), userId);
    }

    private static Specification<NotificationRecord> inCategory(NotificationCategory category) {
        return (root, query, cb) -> cb.or(category.templatePrefixes().stream()
                .map(prefix -> cb.like(root.get("templateKey"), prefix + "%"))
                .toArray(Predicate[]::new));
    }
}
