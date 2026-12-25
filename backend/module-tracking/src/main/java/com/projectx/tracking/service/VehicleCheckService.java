package com.projectx.tracking.service;

import com.projectx.common.security.CurrentUserContext;
import com.projectx.common.web.PageResponse;
import com.projectx.tracking.domain.Trip;
import com.projectx.tracking.domain.VehicleCheck;
import com.projectx.tracking.domain.VehicleCheckItem;
import com.projectx.tracking.dto.SubmitVehicleCheckRequest;
import com.projectx.tracking.dto.SubmitVehicleCheckRequest.ItemResult;
import com.projectx.tracking.dto.VehicleCheckResponse;
import com.projectx.tracking.repo.VehicleCheckRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The driver's pre-trip vehicle check. It is recorded and shown to the school, but deliberately does not block a
 * trip from starting: stopping a bus full of children from leaving is a business-rule decision for the school.
 */
@Service
@Transactional
public class VehicleCheckService {

    /** Same school-day zone as attendance's SchoolTime; tracking can't depend on the attendance module. */
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final TripService tripService;
    private final VehicleCheckRepository vehicleCheckRepository;

    public VehicleCheckService(TripService tripService, VehicleCheckRepository vehicleCheckRepository) {
        this.tripService = tripService;
        this.vehicleCheckRepository = vehicleCheckRepository;
    }

    public VehicleCheckResponse submit(Long tripId, SubmitVehicleCheckRequest request) {
        Trip trip = tripService.findAndAuthorizeAsDriverOrSchoolAdmin(tripId);
        Set<VehicleCheckItem> failed = failedItems(request.items());
        String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().strip();
        if (!failed.isEmpty() && notes == null) {
            throw new IllegalArgumentException("Describe what is wrong when an item fails the check");
        }
        LocalDate today = LocalDate.now(SCHOOL_ZONE);
        VehicleCheck check = vehicleCheckRepository.findByVehicleIdAndCheckDate(trip.getVehicleId(), today)
                .orElseGet(() -> new VehicleCheck(trip.getSchoolId(), trip.getVehicleId(), today));
        check.record(trip.getId(), CurrentUserContext.get().userId(), failed, notes);
        return VehicleCheckResponse.from(vehicleCheckRepository.saveAndFlush(check));
    }

    /** Today's check for the trip's vehicle, or null when nobody has done it yet. */
    @Transactional(readOnly = true)
    public VehicleCheckResponse todayForTrip(Long tripId) {
        Trip trip = tripService.findAndAuthorizeAsDriverOrSchoolAdmin(tripId);
        return vehicleCheckRepository.findByVehicleIdAndCheckDate(trip.getVehicleId(), LocalDate.now(SCHOOL_ZONE))
                .map(VehicleCheckResponse::from)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public PageResponse<VehicleCheckResponse> listForSchool(Long schoolId, LocalDate date, Integer page, Integer size) {
        CurrentUserContext.requireSchoolAccess(schoolId);
        LocalDate day = date != null ? date : LocalDate.now(SCHOOL_ZONE);
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : Math.clamp(size, 1, MAX_PAGE_SIZE);
        var pageable = PageRequest.of(page == null ? 0 : Math.max(page, 0), pageSize, Sort.by("vehicleId"));
        return PageResponse.from(vehicleCheckRepository.findBySchoolIdAndCheckDate(schoolId, day, pageable)
                .map(VehicleCheckResponse::from));
    }

    /** Requires every checklist item exactly once, so a half-filled check can't pass as complete. */
    private static Set<VehicleCheckItem> failedItems(List<ItemResult> items) {
        Set<VehicleCheckItem> seen = EnumSet.noneOf(VehicleCheckItem.class);
        Set<VehicleCheckItem> failed = EnumSet.noneOf(VehicleCheckItem.class);
        for (ItemResult result : items) {
            if (!seen.add(result.item())) {
                throw new IllegalArgumentException("Checklist item listed twice: " + result.item());
            }
            if (!result.passed()) {
                failed.add(result.item());
            }
        }
        if (seen.size() != VehicleCheckItem.values().length) {
            throw new IllegalArgumentException("Every checklist item must be answered");
        }
        return failed;
    }
}
