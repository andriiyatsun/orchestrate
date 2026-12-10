ALTER TABLE chores ADD COLUMN difficulty VARCHAR(10) NOT NULL DEFAULT 'MEDIUM';

ALTER TABLE chores ADD CONSTRAINT chk_chores_difficulty
    CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD'));
