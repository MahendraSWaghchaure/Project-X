package com.projectx.tracking.service;

import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.people.domain.Child;
import com.projectx.people.repo.ChildRepository;
import com.projectx.tracking.domain.Trip;
import com.projectx.tracking.dto.TripManifestEntry;
import com.projectx.tracking.repo.ChildAbsenceRepository;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the driver actually sees for a trip - the route's children, each flagged if their parent marked them absent for the trip's date. */
@Service
@Transactional(readOnly = true)
public class TripManifestService {

    private final TripService tripService;
    private final ChildRepository childRepository;
    private final ChildAbsenceRepository childAbsenceRepository;

    public TripManifestService(TripService tripService, ChildRepository childRepository,
                                ChildAbsenceRepository childAbsenceRepository) {
        this.tripService = tripService;
        this.childRepository = childRepository;
        this.childAbsenceRepository = childAbsenceRepository;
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
        return children.stream()
                .map(child -> new TripManifestEntry(child.getId(), child.getFirstName(), child.getLastName(),
                        absent.contains(child.getId())))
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
