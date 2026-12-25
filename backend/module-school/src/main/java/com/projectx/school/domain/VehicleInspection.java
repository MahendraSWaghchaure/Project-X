package com.projectx.school.domain;

import com.projectx.common.domain.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** The platform's own inspection of a bus and its papers. Never edited: a new inspection replaces the old one by being newer. */
@Entity
@Table(name = "vehicle_inspections")
public class VehicleInspection extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @Column(name = "is_passed", nullable = false)
    private boolean passed;

    @Column(name = "is_documents_verified", nullable = false)
    private boolean documentsVerified;

    @Column(name = "inspected_on", nullable = false)
    private LocalDate inspectedOn;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "inspected_by_user_id", nullable = false)
    private Long inspectedByUserId;

    protected VehicleInspection() {
    }

    public VehicleInspection(Long vehicleId, boolean passed, boolean documentsVerified, LocalDate inspectedOn,
                             LocalDate validUntil, String notes, Long inspectedByUserId) {
        this.vehicleId = vehicleId;
        this.passed = passed;
        this.documentsVerified = documentsVerified;
        this.inspectedOn = inspectedOn;
        this.validUntil = validUntil;
        this.notes = notes;
        this.inspectedByUserId = inspectedByUserId;
    }

    public Long getId() {
        return id;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public boolean isPassed() {
        return passed;
    }

    public boolean isDocumentsVerified() {
        return documentsVerified;
    }

    public LocalDate getInspectedOn() {
        return inspectedOn;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public String getNotes() {
        return notes;
    }

    /** The validity date itself still counts as valid. */
    public boolean isExpiredOn(LocalDate day) {
        return validUntil != null && validUntil.isBefore(day);
    }
}
