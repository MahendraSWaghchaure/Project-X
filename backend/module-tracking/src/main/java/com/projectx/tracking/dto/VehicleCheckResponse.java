package com.projectx.tracking.dto;

import com.projectx.tracking.domain.VehicleCheck;
import com.projectx.tracking.domain.VehicleCheckItem;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record VehicleCheckResponse(
        Long id, Long schoolId, Long vehicleId, Long tripId, LocalDate checkDate, boolean allPassed,
        List<VehicleCheckItem> failedItems, String notes, Instant checkedAt) {

    public static VehicleCheckResponse from(VehicleCheck check) {
        return new VehicleCheckResponse(check.getId(), check.getSchoolId(), check.getVehicleId(), check.getTripId(),
                check.getCheckDate(), check.isAllPassed(), List.copyOf(check.getFailedItems()), check.getNotes(),
                check.getUpdatedAt());
    }
}
