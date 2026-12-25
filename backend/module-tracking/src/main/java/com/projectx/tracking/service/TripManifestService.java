package com.projectx.tracking.service;

import com.projectx.common.events.GeofenceEventType;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.people.domain.Child;
import com.projectx.people.repo.ChildRepository;
import com.projectx.school.domain.RouteStop;
import com.projectx.school.repo.RouteStopRepository;
import com.projectx.tracking.domain.Trip;
import com.projectx.tracking.dto.TripManifestEntry;
import com.projectx.tracking.repo.ChildAbsenceRepository;
import com.projectx.tracking.repo.GeofenceEventRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the driver actually sees for a trip - the route's children, each flagged if their parent marked them absent for the trip's date. */
@Service
@Transactional(readOnly = true)
public class TripManifestService {

    private final TripService tripService;
    private final ChildRepository childRepository;
    private final ChildAbsenceRepository childAbsenceRepository;
    private final RouteStopRepository routeStopRepository;
    private final GeofenceEventRepository geofenceEventRepository;

    public TripManifestService(TripService tripService, ChildRepository childRepository,
                                ChildAbsenceRepository childAbsenceRepository, RouteStopRepository routeStopRepository,
                                GeofenceEventRepository geofenceEventRepository) {
        this.tripService = tripService;
        this.childRepository = childRepository;
        this.childAbsenceRepository = childAbsenceRepository;
        this.routeStopRepository = routeStopRepository;
        this.geofenceEventRepository = geofenceEventRepository;
    }

    public List<TripManifestEntry> getManifest(Long tripId) {
        Trip trip = tripService.findAndAuthorizeAsDriverOrSchoolAdmin(tripId);
        List<Child> children = childRepository.findByRouteId(trip.getRouteId());
        if (children.isEmpty()) {
            return List.of();
        }
        // One absence query for the whole route, not one per child.
        Set<Long> absent = Set.copyOf(childAbsenceRepository.findAbsentChildIds(
                children.stream().map(Child::getId).toList(), trip.getTripDate()));
        // One stops query and one "reached" query for the route, so the driver can work stop by stop.
        Map<Long, RouteStop> stops = routeStopRepository.findByRouteIdOrderBySequenceNumberAsc(trip.getRouteId()).stream()
                .collect(Collectors.toMap(RouteStop::getId, Function.identity()));
        Set<Long> reached = Set.copyOf(geofenceEventRepository.findReachedStopIds(trip.getId(), GeofenceEventType.ARRIVED_STOP));
        return children.stream()
                .map(child -> {
                    RouteStop stop = child.getRouteStopId() == null ? null : stops.get(child.getRouteStopId());
                    return new TripManifestEntry(child.getId(), child.getFirstName(), child.getLastName(),
                            absent.contains(child.getId()),
                            stop == null ? null : stop.getId(),
                            stop == null ? null : stop.getLabel(),
                            stop == null ? null : stop.getSequenceNumber(),
                            stop == null ? null : stop.getScheduledTime(),
                            stop != null && reached.contains(stop.getId()));
                })
                .toList();
    }

    /**
     * A driver viewing their own trip's manifest may fetch a child's photo to visually confirm
     * them at pickup - reuses the exact same authorization (findAndAuthorizeAsDriverOrSchoolAdmin)
     * and manifest scoping (child must be on this trip's route) as getManifest() above, rather
     * than inventing a new rule.
     */
    public Child getChildPhoto(Long tripId, Long childId) {
        Trip trip = tripService.findAndAuthorizeAsDriverOrSchoolAdmin(tripId);
        Child child = childRepository.findById(childId).orElseThrow(() -> ResourceNotFoundException.of("Child", childId));
        if (!Objects.equals(child.getRouteId(), trip.getRouteId())) {
            throw ResourceNotFoundException.of("Child", childId);
        }
        return child;
    }

}
