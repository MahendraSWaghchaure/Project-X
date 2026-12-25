package com.projectx.attendance.service;

import com.projectx.attendance.domain.TransportBlocker;
import com.projectx.people.domain.DriverEmploymentStatus;
import com.projectx.people.domain.DriverProfile;
import com.projectx.people.repo.DriverProfileRepository;
import com.projectx.school.domain.Route;
import com.projectx.school.domain.Vehicle;
import com.projectx.school.domain.VehicleInspection;
import com.projectx.school.domain.VehicleStatus;
import com.projectx.school.repo.RouteRepository;
import com.projectx.school.repo.VehicleRepository;
import com.projectx.school.service.VehicleInspectionService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decides whether a route's bus and driver have passed the platform's checks, so a child may be put on it. */
@Service
@Transactional(readOnly = true)
public class RouteReadinessService {

    private final RouteRepository routeRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final VehicleInspectionService inspectionService;

    public RouteReadinessService(RouteRepository routeRepository, VehicleRepository vehicleRepository,
                                 DriverProfileRepository driverProfileRepository, VehicleInspectionService inspectionService) {
        this.routeRepository = routeRepository;
        this.vehicleRepository = vehicleRepository;
        this.driverProfileRepository = driverProfileRepository;
        this.inspectionService = inspectionService;
    }

    /** vehicle, driver and inspection are null when the route has none. */
    public record RouteReadiness(Route route, Vehicle vehicle, DriverProfile driver, VehicleInspection inspection,
                                 List<TransportBlocker> blockers) {
    }

    /** Four queries for any number of routes. */
    public Map<Long, RouteReadiness> forRoutes(Collection<Long> routeIds) {
        if (routeIds.isEmpty()) {
            return Map.of();
        }
        List<Route> routes = routeRepository.findAllById(routeIds);
        List<Long> vehicleIds = routes.stream().map(Route::getVehicleId).filter(Objects::nonNull).distinct().toList();
        List<Long> driverIds = routes.stream().map(Route::getDriverId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Vehicle> vehicles = vehicleRepository.findAllById(vehicleIds).stream()
                .collect(Collectors.toMap(Vehicle::getId, Function.identity()));
        Map<Long, DriverProfile> drivers = driverProfileRepository.findAllById(driverIds).stream()
                .collect(Collectors.toMap(DriverProfile::getId, Function.identity()));
        Map<Long, VehicleInspection> inspections = inspectionService.latestFor(vehicleIds);
        LocalDate today = SchoolTime.today();
        Map<Long, RouteReadiness> out = new HashMap<>();
        for (Route route : routes) {
            Vehicle vehicle = route.getVehicleId() == null ? null : vehicles.get(route.getVehicleId());
            DriverProfile driver = route.getDriverId() == null ? null : drivers.get(route.getDriverId());
            VehicleInspection inspection = vehicle == null ? null : inspections.get(vehicle.getId());
            List<TransportBlocker> blockers = new ArrayList<>();
            if (!route.isActive()) {
                blockers.add(TransportBlocker.ROUTE_INACTIVE);
            }
            addVehicleBlockers(vehicle, inspection, today, blockers);
            addDriverBlockers(driver, today, blockers);
            out.put(route.getId(), new RouteReadiness(route, vehicle, driver, inspection, List.copyOf(blockers)));
        }
        return out;
    }

    private static void addVehicleBlockers(Vehicle vehicle, VehicleInspection inspection, LocalDate today, List<TransportBlocker> out) {
        if (vehicle == null) {
            out.add(TransportBlocker.NO_VEHICLE);
            return;
        }
        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            out.add(TransportBlocker.VEHICLE_NOT_ACTIVE);
        }
        if (inspection == null) {
            out.add(TransportBlocker.VEHICLE_NOT_INSPECTED);
        } else if (!inspection.isPassed()) {
            out.add(TransportBlocker.VEHICLE_FAILED_INSPECTION);
        } else if (inspection.isExpiredOn(today)) {
            out.add(TransportBlocker.VEHICLE_INSPECTION_EXPIRED);
        }
    }

    private static void addDriverBlockers(DriverProfile driver, LocalDate today, List<TransportBlocker> out) {
        if (driver == null) {
            out.add(TransportBlocker.NO_DRIVER);
            return;
        }
        if (driver.getEmploymentStatus() == DriverEmploymentStatus.SUSPENDED
                || driver.getEmploymentStatus() == DriverEmploymentStatus.TERMINATED) {
            out.add(TransportBlocker.DRIVER_NOT_WORKING);
        }
        if (driver.getLicenseExpiry() != null && driver.getLicenseExpiry().isBefore(today)) {
            out.add(TransportBlocker.DRIVER_LICENSE_EXPIRED);
        }
        if (!driver.isPlatformVerified()) {
            out.add(TransportBlocker.DRIVER_NOT_VERIFIED);
        }
    }
}
