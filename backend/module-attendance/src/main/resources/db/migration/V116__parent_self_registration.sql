-- A parent whose child is already on the school register signs up by themselves, after proving with a code that the
-- mobile number on the school's record is theirs.

-- One row per code asked for, whether or not the number matched, so both cases behave the same to the outside.
-- Rows hold a phone number, so ParentRegistrationCleanupJob deletes them after two days.
CREATE TABLE parent_registrations (
    id BIGSERIAL PRIMARY KEY,
    school_id BIGINT NOT NULL REFERENCES schools (id) ON DELETE CASCADE,
    phone VARCHAR(32) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    code_hash VARCHAR(64),
    attempts INTEGER NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_parent_registrations_token_hash UNIQUE (token_hash)
);
CREATE INDEX idx_parent_registrations_phone_created_at ON parent_registrations (phone, created_at);
CREATE INDEX idx_parent_registrations_created_at ON parent_registrations (created_at);

-- "The school could not be matched to my number": a message for the school office, never answered with yes or no.
CREATE TABLE parent_help_requests (
    id BIGSERIAL PRIMARY KEY,
    school_id BIGINT NOT NULL REFERENCES schools (id) ON DELETE CASCADE,
    parent_name VARCHAR(100) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    child_name VARCHAR(100) NOT NULL,
    class_name VARCHAR(64),
    handled_at TIMESTAMPTZ,
    handled_by_user_id BIGINT REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_parent_help_requests_school_id_created_at ON parent_help_requests (school_id, created_at);

-- Finds a school's students by the last ten digits of the guardian's number.
CREATE INDEX idx_students_school_id_guardian_phone ON students (school_id, right(guardian_phone, 10));

-- A parent's own request has no route until the school picks one (NEEDS_ROUTE), and then goes through the same two approvals.
ALTER TABLE transport_requests ALTER COLUMN route_id DROP NOT NULL;
ALTER TABLE transport_requests ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'SCHOOL';
ALTER TABLE transport_requests ADD COLUMN parent_note VARCHAR(300);
ALTER TABLE transport_requests ADD COLUMN guardian_consent_at TIMESTAMPTZ;
ALTER TABLE transport_requests ADD COLUMN route_chosen_by_user_id BIGINT REFERENCES users (id);
ALTER TABLE transport_requests ADD CONSTRAINT ck_transport_requests_route
    CHECK (route_id IS NOT NULL OR status IN ('NEEDS_ROUTE', 'REJECTED', 'CANCELLED'));
CREATE INDEX idx_transport_requests_requested_by_user_id ON transport_requests (requested_by_user_id);
DROP INDEX uk_transport_requests_open_student;
CREATE UNIQUE INDEX uk_transport_requests_open_student ON transport_requests (student_id)
    WHERE status IN ('NEEDS_ROUTE', 'PENDING_PLATFORM', 'PENDING_SCHOOL');
