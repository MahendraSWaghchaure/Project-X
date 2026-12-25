package com.projectx.tracking.domain;

import com.projectx.common.domain.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** One vehicle's pre-trip safety check for one school day; a driver redoing it overwrites the results. */
@Entity
@Table(name = "vehicle_checks")
public class VehicleCheck extends Auditable {

    private static final String SEPARATOR = ",";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @Column(name = "trip_id")
    private Long tripId;

    @Column(name = "checked_by_user_id", nullable = false)
    private Long checkedByUserId;

    @Column(name = "check_date", nullable = false)
    private LocalDate checkDate;

    @Column(name = "is_all_passed", nullable = false)
    private boolean allPassed;

    /** Comma-separated {@link VehicleCheckItem} names; empty when everything passed. */
    @Column(name = "failed_items", nullable = false, length = 300)
    private String failedItems = "";

    @Column(name = "notes", length = 500)
    private String notes;

    protected VehicleCheck() {
    }

    public VehicleCheck(Long schoolId, Long vehicleId, LocalDate checkDate) {
        this.schoolId = schoolId;
        this.vehicleId = vehicleId;
        this.checkDate = checkDate;
    }

    public void record(Long tripId, Long checkedByUserId, Collection<VehicleCheckItem> failed, String notes) {
        this.tripId = tripId;
        this.checkedByUserId = checkedByUserId;
        this.allPassed = failed.isEmpty();
        this.failedItems = failed.stream().sorted().map(Enum::name).collect(Collectors.joining(SEPARATOR));
        this.notes = notes;
    }

    public Set<VehicleCheckItem> getFailedItems() {
        if (failedItems.isEmpty()) {
            return EnumSet.noneOf(VehicleCheckItem.class);
        }
        return Arrays.stream(failedItems.split(SEPARATOR)).map(VehicleCheckItem::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(VehicleCheckItem.class)));
    }

    public Long getId() {
        return id;
    }

    public Long getSchoolId() {
        return schoolId;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public Long getTripId() {
        return tripId;
    }

    public Long getCheckedByUserId() {
        return checkedByUserId;
    }

    public LocalDate getCheckDate() {
        return checkDate;
    }

    public boolean isAllPassed() {
        return allPassed;
    }

    public String getNotes() {
        return notes;
    }
}
