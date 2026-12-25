-- is_self_registered: a private driver who signed up themselves; only the platform may verify their papers.
-- is_platform_verified: the current VERIFIED status was set by the platform, not by the driver's own school.
ALTER TABLE driver_profiles ADD COLUMN is_self_registered BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE driver_profiles ADD COLUMN is_platform_verified BOOLEAN NOT NULL DEFAULT FALSE;
-- Only drivers nobody has hired yet are certainly self-registered; for hired ones it was never recorded.
UPDATE driver_profiles SET is_self_registered = TRUE WHERE school_id IS NULL;
UPDATE driver_profiles d SET is_platform_verified = TRUE
FROM users u
WHERE d.verification_status = 'VERIFIED' AND u.id = d.verified_by_user_id AND u.role = 'PLATFORM_ADMIN';
