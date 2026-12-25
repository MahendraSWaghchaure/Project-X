package com.projectx.tracking.repo;

import com.projectx.tracking.domain.VehicleCheck;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleCheckRepository extends JpaRepository<VehicleCheck, Long> {

    Optional<VehicleCheck> findByVehicleIdAndCheckDate(Long vehicleId, LocalDate checkDate);

    Page<VehicleCheck> findBySchoolIdAndCheckDate(Long schoolId, LocalDate checkDate, Pageable pageable);
}
