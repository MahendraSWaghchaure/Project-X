package com.projectx.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A note to the school office from someone whose number did not match a student. Unverified: anyone can send one. */
@Entity
@Table(name = "parent_help_requests")
public class ParentHelpRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "parent_name", nullable = false, length = 100)
    private String parentName;

    @Column(nullable = false, length = 32)
    private String phone;

    @Column(name = "child_name", nullable = false, length = 100)
    private String childName;

    @Column(name = "class_name", length = 64)
    private String className;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column(name = "handled_by_user_id")
    private Long handledByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ParentHelpRequest() {
    }

    public ParentHelpRequest(Long schoolId, String parentName, String phone, String childName, String className) {
        this.schoolId = schoolId;
        this.parentName = parentName;
        this.phone = phone;
        this.childName = childName;
        this.className = className;
    }

    /** Keeps the first person's name on it if two people tick it off. */
    public void markHandled(Long userId) {
        if (handledAt == null) {
            handledAt = Instant.now();
            handledByUserId = userId;
        }
    }

    public Long getId() {
        return id;
    }

    public String getParentName() {
        return parentName;
    }

    public String getPhone() {
        return phone;
    }

    public String getChildName() {
        return childName;
    }

    public String getClassName() {
        return className;
    }

    public Instant getHandledAt() {
        return handledAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
