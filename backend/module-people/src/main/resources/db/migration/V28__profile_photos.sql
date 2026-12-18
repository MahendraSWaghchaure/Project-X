-- Profile photos for parents and children, stored as bytea in Postgres (not a disk volume or
-- external object store) - consistent with the single-free-tier-VM "no new infra" constraint and
-- simplest to keep in the existing pg_dump backup story. Nullable throughout: no photo is the
-- default state for every existing and new row.
ALTER TABLE parent_profiles
    ADD COLUMN photo_data bytea,
    ADD COLUMN photo_content_type varchar(32),
    ADD COLUMN photo_updated_at timestamptz;

ALTER TABLE children
    ADD COLUMN photo_data bytea,
    ADD COLUMN photo_content_type varchar(32),
    ADD COLUMN photo_updated_at timestamptz;
