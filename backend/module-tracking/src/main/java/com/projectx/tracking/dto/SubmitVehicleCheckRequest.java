package com.projectx.tracking.dto;

import com.projectx.tracking.domain.VehicleCheckItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Every checklist item exactly once; a note is required whenever an item fails (checked in the service). */
public record SubmitVehicleCheckRequest(
        @NotEmpty @Size(max = 20) List<@Valid @NotNull ItemResult> items,
        @Size(max = 500) String notes) {

    public record ItemResult(@NotNull VehicleCheckItem item, @NotNull Boolean passed) {
    }
}
