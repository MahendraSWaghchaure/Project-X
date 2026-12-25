package com.projectx.tracking.service;

import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.people.domain.Child;
import com.projectx.school.domain.Route;
import com.projectx.school.domain.Vehicle;
import com.projectx.school.repo.RouteRepository;
import com.projectx.school.repo.VehicleRepository;
import com.projectx.tracking.cache.CachedLocation;
import com.projectx.tracking.cache.LocationCacheService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LiveLocationQueryService {

    private final LocationCacheService locationCacheService;
    private final VehicleRepository vehicleRepository;
    private final RouteRepository routeRepository;
    private final GuardedChildLookup guardedChildLookup;

    public LiveLocationQueryService(LocationCacheService locationCacheService, VehicleRepository vehicleRepository,
                                     RouteRepository routeRepository, GuardedChildLookup guardedChildLookup) {
        this.locationCacheService = locationCacheService;
        this.vehicleRepository = vehicleRepository;
        this.routeRepository = routeRepository;
        this.guardedChildLookup = guardedChildLookup;
    }

    public CachedLocation getVehicleLocation(Long schoolId, Long vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> ResourceNotFoundException.of("Vehicle", vehicleId));
        if (!vehicle.getSchoolId().equals(schoolId)) {
            throw ResourceNotFoundException.of("Vehicle", vehicleId);
        }
        CurrentUserContext.requireSchoolAccess(schoolId);
        return locationCacheService.get(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("No live location yet for vehicle " + vehicleId));
    }

    public CachedLocation getMyChildVehicleLocation(Long childId) {
        Child child = guardedChildLookup.requireMyChild(childId);
        if (child.getRouteId() == null) {
            throw new ResourceNotFoundException("Child is not assigned to a route yet");
        }
        Route route = routeRepository.findById(child.getRouteId())
                .orElseThrow(() -> new ResourceNotFoundException("Child's route no longer exists"));
        if (route.getVehicleId() == null) {
            throw new ResourceNotFoundException("Child's route has no vehicle assigned yet");
        }

        return locationCacheService.get(route.getVehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("No live location yet"));
    }
}
