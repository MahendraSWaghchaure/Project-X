package com.projectx.attendance.repo;

import com.projectx.attendance.domain.ParentHelpRequest;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParentHelpRequestRepository extends JpaRepository<ParentHelpRequest, Long> {

    Page<ParentHelpRequest> findBySchoolIdAndHandledAtIsNull(Long schoolId, Pageable pageable);

    Optional<ParentHelpRequest> findByIdAndSchoolId(Long id, Long schoolId);

    boolean existsBySchoolIdAndHandledAtIsNull(Long schoolId);

    long countBySchoolIdAndCreatedAtAfter(Long schoolId, Instant since);

    long countByPhoneAndCreatedAtAfter(String phone, Instant since);
}
