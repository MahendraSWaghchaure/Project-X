package com.projectx.tracking.service;

import com.projectx.common.geo.GeoPoints;
import com.projectx.people.domain.Child;
import com.projectx.school.domain.Route;
import com.projectx.school.domain.RouteStop;
import com.projectx.school.repo.RouteRepository;
import com.projectx.school.repo.RouteStopRepository;
import com.projectx.tracking.cache.CachedLocation;
import com.projectx.tracking.cache.LocationCacheService;
import com.projectx.common.events.GeofenceEventType;
import com.projectx.tracking.domain.Trip;
import com.projectx.tracking.domain.TripDirection;
import com.projectx.tracking.domain.TripStatus;
import com.projectx.tracking.dto.RideEtaResponse;
import com.projectx.tracking.dto.RideEtaResponse.RideEtaStatus;
import com.projectx.tracking.repo.GeofenceEventRepository;
import com.projectx.tracking.repo.TripRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.locationtech.jts.geom.Point;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Bus reaches [child]'s stop in N minutes" for the parent home screen and Track bus.
 *
 * Travel order: a route's stop sequence is its morning pickup order, and the afternoon drop serves the same stops
 * in reverse. Stops the vehicle already reached on this trip (an ARRIVED_STOP geofence event exists) are skipped,
 * and the estimate is the straight-line path through the remaining stops - see {@link RideEtaCalculator}.
 */
@Service
@Transactional(readOnly = true)
@EnableConfigurationProperties(RideEtaProperties.class)
public class RideEtaService {

    private final GuardedChildLookup guardedChildLookup;
    private final RouteRepository routeRepository;
    private final RouteStopRepository routeStopRepository;
    private final TripRepository tripRepository;
    private final GeofenceEventRepository geofenceEventRepository;
    private final LocationCacheService locationCacheService;
    private final RideEtaProperties properties;

    public RideEtaService(GuardedChildLookup guardedChildLookup, RouteRepository routeRepository,
                          RouteStopRepository routeStopRepository, TripRepository tripRepository,
                          GeofenceEventRepository geofenceEventRepository, LocationCacheService locationCacheService,
                          RideEtaProperties properties) {
        this.guardedChildLookup = guardedChildLookup;
        this.routeRepository = routeRepository;
        this.routeStopRepository = routeStopRepository;
        this.tripRepository = tripRepository;
        this.geofenceEventRepository = geofenceEventRepository;
        this.locationCacheService = locationCacheService;
        this.properties = properties;
    }

    public RideEtaResponse getMyChildEta(Long childId) {
        Child child = guardedChildLookup.requireMyChild(childId);
        if (child.getRouteId() == null || child.getRouteStopId() == null) {
            return RideEtaResponse.of(RideEtaStatus.NO_ROUTE);
        }
        Optional<Route> route = routeRepository.findById(child.getRouteId());
        if (route.isEmpty()) {
            return RideEtaResponse.of(RideEtaStatus.NO_ROUTE);
        }
        List<RouteStop> stops = routeStopRepository.findByRouteIdOrderBySequenceNumberAsc(route.get().getId());
        RouteStop childStop = stops.stream().filter(s -> s.getId().equals(child.getRouteStopId())).findFirst().orElse(null);
        if (childStop == null) {
            return RideEtaResponse.of(RideEtaStatus.NO_ROUTE);
        }
        Optional<Trip> trip = runningTripOf(route.get());
        if (trip.isEmpty()) {
            return stopOnly(RideEtaStatus.NO_ACTIVE_TRIP, null, childStop);
        }
        return estimateFor(trip.get(), stops, childStop);
    }

    private Optional<Trip> runningTripOf(Route route) {
        if (route.getVehicleId() == null) {
            return Optional.empty();
        }
        return tripRepository.findByVehicleIdAndStatusIn(route.getVehicleId(), List.of(TripStatus.IN_PROGRESS, TripStatus.DELAYED))
                .filter(t -> t.getRouteId().equals(route.getId()));
    }

    private RideEtaResponse estimateFor(Trip trip, List<RouteStop> stopsBySequence, RouteStop childStop) {
        Set<Long> reached = Set.copyOf(geofenceEventRepository.findReachedStopIds(trip.getId(), GeofenceEventType.ARRIVED_STOP));
        if (reached.contains(childStop.getId())) {
            return stopOnly(RideEtaStatus.ARRIVED, trip, childStop);
        }
        Optional<CachedLocation> location = locationCacheService.get(trip.getVehicleId())
                .filter(l -> trip.getId().equals(l.tripId()));
        if (location.isEmpty()) {
            return stopOnly(RideEtaStatus.NO_LOCATION, trip, childStop);
        }
        List<Point> remaining = remainingStops(travelOrder(stopsBySequence, trip.getDirection()), childStop, reached);
        CachedLocation at = location.get();
        RideEtaCalculator.Estimate estimate = RideEtaCalculator.estimate(
                GeoPoints.toPoint(at.latitude(), at.longitude()), remaining, at.speedKmh(), properties);
        return new RideEtaResponse(RideEtaStatus.EN_ROUTE, trip.getId(), trip.getDirection(), childStop.getId(),
                childStop.getLabel(), childStop.getScheduledTime(), estimate.minutes(), estimate.stopsAway(),
                estimate.distanceMeters(), at.recordedAt());
    }

    private static List<RouteStop> travelOrder(List<RouteStop> stopsBySequence, TripDirection direction) {
        if (direction == TripDirection.AFTERNOON_DROP) {
            List<RouteStop> reversed = new ArrayList<>(stopsBySequence);
            Collections.reverse(reversed);
            return reversed;
        }
        return stopsBySequence;
    }

    /** Stops still to be served up to and including the child's, in travel order. */
    private static List<Point> remainingStops(List<RouteStop> inTravelOrder, RouteStop childStop, Set<Long> reached) {
        List<Point> remaining = new ArrayList<>();
        for (RouteStop stop : inTravelOrder) {
            if (!reached.contains(stop.getId())) {
                remaining.add(stop.getLocation());
            }
            if (stop.getId().equals(childStop.getId())) {
                break;
            }
        }
        return remaining;
    }

    private static RideEtaResponse stopOnly(RideEtaStatus status, Trip trip, RouteStop childStop) {
        return new RideEtaResponse(status, trip == null ? null : trip.getId(), trip == null ? null : trip.getDirection(),
                childStop.getId(), childStop.getLabel(), childStop.getScheduledTime(), null, null, null, null);
    }
}
