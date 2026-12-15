
BEGIN;

ALTER TABLE cv_profiles
    ADD COLUMN owner_id BIGINT;

UPDATE cv_profiles
SET owner_id = 1
WHERE owner_id IS NULL;

ALTER TABLE cv_profiles
    ALTER COLUMN owner_id SET NOT NULL;

ALTER TABLE cv_profiles
    ADD CONSTRAINT fk_cv_profiles_owner
        FOREIGN KEY (owner_id)
            REFERENCES app_users(id);

CREATE INDEX idx_cv_profiles_owner_id
    ON cv_profiles(owner_id);

COMMIT;
