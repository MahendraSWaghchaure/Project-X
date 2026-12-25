package com.projectx.school.dto;

import com.projectx.school.domain.VehicleInspection;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public final class VehicleInspectionDtos {

    private VehicleInspectionDtos() {
    }

    /** {@code documentsVerified}: registration, permit, fitness, insurance and pollution papers were all seen and valid. */
    public record RecordInspectionRequest(@NotNull Boolean passed, @NotNull Boolean documentsVerified,
                                          @NotNull LocalDate inspectedOn, LocalDate validUntil, @Size(max = 500) String notes) {
    }

    public record VehicleInspectionResponse(Long id, Long vehicleId, boolean passed, boolean documentsVerified,
                                            LocalDate inspectedOn, LocalDate validUntil, String notes) {

        public static VehicleInspectionResponse from(VehicleInspection i) {
            return new VehicleInspectionResponse(i.getId(), i.getVehicleId(), i.isPassed(), i.isDocumentsVerified(),
                    i.getInspectedOn(), i.getValidUntil(), i.getNotes());
        }
    }
}
