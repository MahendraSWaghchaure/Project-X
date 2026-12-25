package com.projectx.notification.repo;

import com.projectx.notification.domain.NotificationRecord;
import com.projectx.notification.domain.NotificationStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface NotificationRecordRepository extends JpaRepository<NotificationRecord, Long>, JpaSpecificationExecutor<NotificationRecord> {

    List<NotificationRecord> findByRecipientUserIdOrderByCreatedAtDesc(Long recipientUserId);

    List<NotificationRecord> findByStatus(NotificationStatus status);
}
