DELETE FROM image_analyses;

ALTER TABLE image_analyses
    ADD COLUMN household_id UUID NOT NULL;

ALTER TABLE image_analyses
    ADD CONSTRAINT fk_image_analyses_household FOREIGN KEY (household_id)
        REFERENCES households (id)
        ON DELETE CASCADE;

CREATE INDEX idx_image_analyses_household_created_at ON image_analyses (household_id, created_at);
