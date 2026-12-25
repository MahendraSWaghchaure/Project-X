package com.projectx.attendance.repo;

import com.projectx.attendance.domain.TransportRequest;
import com.projectx.attendance.domain.TransportRequestSource;
import com.projectx.attendance.domain.TransportRequestStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransportRequestRepository extends JpaRepository<TransportRequest, Long> {

    Optional<TransportRequest> findByIdAndSchoolId(Long id, Long schoolId);

    boolean existsByStudentIdAndStatusIn(Long studentId, Collection<TransportRequestStatus> statuses);

    Page<TransportRequest> findBySchoolId(Long schoolId, Pageable pageable);

    Page<TransportRequest> findBySchoolIdAndStatus(Long schoolId, TransportRequestStatus status, Pageable pageable);

    Page<TransportRequest> findBySchoolIdAndStudentId(Long schoolId, Long studentId, Pageable pageable);

    /** What a parent asked for themselves. */
    List<TransportRequest> findTop50ByRequestedByUserIdAndSourceOrderByIdDesc(Long userId, TransportRequestSource source);

    /** Students of this list that already have an open request. */
    @Query("select r.studentId from TransportRequest r where r.studentId in :studentIds and r.status in :statuses")
    List<Long> findStudentIdsWithStatusIn(@Param("studentIds") Collection<Long> studentIds,
                                          @Param("statuses") Collection<TransportRequestStatus> statuses);

    Page<TransportRequest> findByStatus(TransportRequestStatus status, Pageable pageable);
}
