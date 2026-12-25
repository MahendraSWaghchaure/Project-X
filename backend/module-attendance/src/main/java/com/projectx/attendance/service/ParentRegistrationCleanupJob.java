package com.projectx.attendance.service;

import com.projectx.attendance.repo.ParentRegistrationRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes sign-up attempts once they are too old to count towards the daily limit, so phone numbers are not kept. */
@Component
public class ParentRegistrationCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ParentRegistrationCleanupJob.class);
    private static final Duration KEEP_FOR = Duration.ofDays(2);

    private final ParentRegistrationRepository repository;

    public ParentRegistrationCleanupJob(ParentRegistrationRepository repository) {
        this.repository = repository;
    }

    @Scheduled(cron = "${projectx.parent-registration.cleanup-cron:0 45 2 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void deleteOld() {
        int deleted = repository.deleteCreatedBefore(Instant.now().minus(KEEP_FOR));
        if (deleted > 0) {
            log.info("Deleted {} old parent sign-up attempts", deleted);
        }
    }
}
