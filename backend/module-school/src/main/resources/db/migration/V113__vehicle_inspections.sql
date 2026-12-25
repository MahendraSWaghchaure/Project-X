-- The platform's own check of a bus and its papers. One row per inspection; the newest one counts.
-- Separate from vehicle_checks, which is the driver's quick daily check before a trip.
CREATE TABLE vehicle_inspections (
    id BIGSERIAL PRIMARY KEY,
    vehicle_id BIGINT NOT NULL REFERENCES vehicles (id) ON DELETE CASCADE,
    is_passed BOOLEAN NOT NULL,
    is_documents_verified BOOLEAN NOT NULL,
    inspected_on DATE NOT NULL,
    valid_until DATE,
    notes VARCHAR(500),
    inspected_by_user_id BIGINT NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_vehicle_inspections_pass CHECK (NOT is_passed OR (is_documents_verified AND valid_until IS NOT NULL))
);
CREATE INDEX idx_vehicle_inspections_vehicle_id ON vehicle_inspections (vehicle_id, id DESC);
