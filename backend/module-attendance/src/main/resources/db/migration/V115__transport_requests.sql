-- A student who is already on the school register asking to use the school bus.
-- Two approvals: the platform first (bus inspected, driver's papers verified), then the school.
CREATE TABLE transport_requests (
    id BIGSERIAL PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    school_id BIGINT NOT NULL REFERENCES schools (id) ON DELETE CASCADE,
    student_id BIGINT NOT NULL REFERENCES students (id) ON DELETE CASCADE,
    route_id BIGINT NOT NULL REFERENCES routes (id),
    route_stop_id BIGINT REFERENCES route_stops (id) ON DELETE SET NULL,
    guardian_email VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL,
    requested_by_user_id BIGINT NOT NULL REFERENCES users (id),
    platform_decided_by_user_id BIGINT REFERENCES users (id),
    platform_decided_at TIMESTAMPTZ,
    school_decided_by_user_id BIGINT REFERENCES users (id),
    school_decided_at TIMESTAMPTZ,
    rejection_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- At most one open request per student, whatever two people click at the same time.
CREATE UNIQUE INDEX uk_transport_requests_open_student ON transport_requests (student_id)
    WHERE status IN ('PENDING_PLATFORM', 'PENDING_SCHOOL');
CREATE INDEX idx_transport_requests_school_id_status ON transport_requests (school_id, status);
CREATE INDEX idx_transport_requests_status ON transport_requests (status);
