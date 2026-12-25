package com.projectx.school.repo;

import com.projectx.school.domain.VehicleInspection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VehicleInspectionRepository extends JpaRepository<VehicleInspection, Long> {

    Page<VehicleInspection> findByVehicleId(Long vehicleId, Pageable pageable);

    /** The newest inspection of each of these vehicles - one query for a whole page. */
    @Query("select i from VehicleInspection i where i.id in "
            + "(select max(x.id) from VehicleInspection x where x.vehicleId in :vehicleIds group by x.vehicleId)")
    List<VehicleInspection> findLatestForVehicles(@Param("vehicleIds") Collection<Long> vehicleIds);
}
