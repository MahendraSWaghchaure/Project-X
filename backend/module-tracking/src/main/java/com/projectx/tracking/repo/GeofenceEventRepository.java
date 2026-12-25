package com.projectx.tracking.repo;

import com.projectx.common.events.GeofenceEventType;
import com.projectx.tracking.domain.GeofenceEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GeofenceEventRepository extends JpaRepository<GeofenceEvent, Long> {

    /** School-wide events (APPROACHING_SCHOOL/ARRIVED_SCHOOL/END_OF_DAY_DELAY) - fire once per trip. */
    boolean existsByTripIdAndTypeAndChildIdIsNull(Long tripId, GeofenceEventType type);

    /** Per-stop events (APPROACHING_STOP/ARRIVED_STOP) - fire once per child per trip. */
    boolean existsByTripIdAndTypeAndChildId(Long tripId, GeofenceEventType type, Long childId);

    /** Distinct stops the vehicle has reached on a trip (any child's ARRIVED_STOP event marks the stop as served). */
    @Query("select distinct g.routeStopId from GeofenceEvent g where g.tripId = :tripId and g.type = :type and g.routeStopId is not null")
    List<Long> findReachedStopIds(@Param("tripId") Long tripId, @Param("type") GeofenceEventType type);
}
