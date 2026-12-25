-- Pre-trip vehicle safety check a driver records once per vehicle per school day (a redo replaces it).
CREATE TABLE vehicle_checks (
    id BIGSERIAL PRIMARY KEY,
    school_id BIGINT NOT NULL REFERENCES schools (id) ON DELETE CASCADE,
    vehicle_id BIGINT NOT NULL REFERENCES vehicles (id) ON DELETE CASCADE,
    trip_id BIGINT REFERENCES trips (id) ON DELETE SET NULL,
    checked_by_user_id BIGINT NOT NULL REFERENCES users (id),
    check_date DATE NOT NULL,
    is_all_passed BOOLEAN NOT NULL,
    failed_items VARCHAR(300) NOT NULL DEFAULT '',
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_vehicle_checks_vehicle_id_check_date UNIQUE (vehicle_id, check_date)
);
CREATE INDEX idx_vehicle_checks_school_id_check_date ON vehicle_checks (school_id, check_date);
