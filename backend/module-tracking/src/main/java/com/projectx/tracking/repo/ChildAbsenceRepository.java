package com.projectx.tracking.repo;

import com.projectx.tracking.domain.ChildAbsence;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChildAbsenceRepository extends JpaRepository<ChildAbsence, Long> {

    Optional<ChildAbsence> findByChildIdAndAbsenceDate(Long childId, LocalDate absenceDate);

    boolean existsByChildIdAndAbsenceDate(Long childId, LocalDate absenceDate);

    /** Which of these children are marked absent on this date - one query for a whole trip manifest. */
    @Query("select a.childId from ChildAbsence a where a.childId in :childIds and a.absenceDate = :absenceDate")
    List<Long> findAbsentChildIds(@Param("childIds") Collection<Long> childIds, @Param("absenceDate") LocalDate absenceDate);
}
