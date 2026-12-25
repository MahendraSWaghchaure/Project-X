package com.projectx.attendance.repo;

import com.projectx.attendance.domain.TransportRequest;
import com.projectx.attendance.domain.TransportRequestStatus;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransportRequestRepository extends JpaRepository<TransportRequest, Long> {

    Optional<TransportRequest> findByIdAndSchoolId(Long id, Long schoolId);

    boolean existsByStudentIdAndStatusIn(Long studentId, Collection<TransportRequestStatus> statuses);

    Page<TransportRequest> findBySchoolId(Long schoolId, Pageable pageable);

    Page<TransportRequest> findBySchoolIdAndStatus(Long schoolId, TransportRequestStatus status, Pageable pageable);

    Page<TransportRequest> findBySchoolIdAndStudentId(Long schoolId, Long studentId, Pageable pageable);

    Page<TransportRequest> findByStatus(TransportRequestStatus status, Pageable pageable);
}
