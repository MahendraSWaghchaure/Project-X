package com.projectx.school.service;

import com.projectx.common.events.AuditEvent;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.web.PageResponse;
import com.projectx.school.domain.Vehicle;
import com.projectx.school.domain.VehicleInspection;
import com.projectx.school.dto.VehicleInspectionDtos.RecordInspectionRequest;
import com.projectx.school.dto.VehicleInspectionDtos.VehicleInspectionResponse;
import com.projectx.school.repo.VehicleInspectionRepository;
import com.projectx.school.repo.VehicleRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Platform-only (see PlatformVehicleInspectionController): inspections cover buses of every school and of private drivers. */
@Service
@Transactional
public class VehicleInspectionService {

    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final VehicleInspectionRepository inspectionRepository;
    private final VehicleRepository vehicleRepository;
    private final ApplicationEventPublisher eventPublisher;

    public VehicleInspectionService(VehicleInspectionRepository inspectionRepository, VehicleRepository vehicleRepository,
                                    ApplicationEventPublisher eventPublisher) {
        this.inspectionRepository = inspectionRepository;
        this.vehicleRepository = vehicleRepository;
        this.eventPublisher = eventPublisher;
    }

    public VehicleInspectionResponse record(Long vehicleId, RecordInspectionRequest request) {
        Vehicle vehicle = requireVehicle(vehicleId);
        String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().trim();
        validate(request, notes);
        VehicleInspection saved = inspectionRepository.save(new VehicleInspection(vehicleId, request.passed(),
                request.documentsVerified(), request.inspectedOn(), request.validUntil(), notes,
                CurrentUserContext.get().userId()));
        eventPublisher.publishEvent(AuditEvent.of("VEHICLE_INSPECTED", "VEHICLE", vehicleId, vehicle.getSchoolId(),
                (request.passed() ? "passed, valid until " + request.validUntil() : "failed")));
        return VehicleInspectionResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<VehicleInspectionResponse> history(Long vehicleId, Integer page, Integer size) {
        requireVehicle(vehicleId);
        var pageable = PageRequest.of(Math.max(page == null ? 0 : page, 0),
                Math.min(Math.max(size == null ? DEFAULT_PAGE_SIZE : size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Order.desc("id")));
        return PageResponse.from(inspectionRepository.findByVehicleId(vehicleId, pageable).map(VehicleInspectionResponse::from));
    }

    /** Newest inspection by vehicle id; vehicles never inspected are absent. For other modules' services, which do their own access check. */
    @Transactional(readOnly = true)
    public Map<Long, VehicleInspection> latestFor(Collection<Long> vehicleIds) {
        if (vehicleIds.isEmpty()) {
            return Map.of();
        }
        return inspectionRepository.findLatestForVehicles(vehicleIds).stream()
                .collect(Collectors.toMap(VehicleInspection::getVehicleId, Function.identity()));
    }

    private static void validate(RecordInspectionRequest request, String notes) {
        LocalDate today = LocalDate.now(SCHOOL_ZONE);
        if (request.inspectedOn().isAfter(today)) {
            throw new IllegalArgumentException("The inspection date cannot be in the future");
        }
        if (!request.passed()) {
            if (notes == null) {
                throw new IllegalArgumentException("Add a note saying why the vehicle failed");
            }
            return;
        }
        if (!request.documentsVerified()) {
            throw new IllegalArgumentException("A vehicle cannot pass until its documents are verified");
        }
        if (request.validUntil() == null || request.validUntil().isBefore(today)) {
            throw new IllegalArgumentException("A passed inspection needs a valid-until date that is not in the past");
        }
    }

    private Vehicle requireVehicle(Long vehicleId) {
        return vehicleRepository.findById(vehicleId).orElseThrow(() -> ResourceNotFoundException.of("Vehicle", vehicleId));
    }
}
