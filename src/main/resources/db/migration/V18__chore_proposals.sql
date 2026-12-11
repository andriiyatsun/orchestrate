CREATE TABLE chore_proposals (
    id                    UUID                     NOT NULL,
    household_id          UUID                     NOT NULL,
    proposed_by_user_id   UUID                     NOT NULL,
    name                  VARCHAR(120)             NOT NULL,
    description           VARCHAR(1000),
    recurrence_days       INT                      NOT NULL,
    requires_confirmation BOOLEAN                  NOT NULL,
    difficulty            VARCHAR(10)              NOT NULL,
    status                VARCHAR(20)              NOT NULL,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    decided_by_user_id    UUID,
    decided_at            TIMESTAMP WITH TIME ZONE,
    chore_id              UUID,
    CONSTRAINT pk_chore_proposals PRIMARY KEY (id),
    CONSTRAINT chk_chore_proposals_recurrence CHECK (recurrence_days BETWEEN 1 AND 365),
    CONSTRAINT chk_chore_proposals_difficulty CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT chk_chore_proposals_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    CONSTRAINT fk_chore_proposals_household FOREIGN KEY (household_id)
        REFERENCES households (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_chore_proposals_proposer FOREIGN KEY (proposed_by_user_id)
        REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_chore_proposals_decider FOREIGN KEY (decided_by_user_id)
        REFERENCES users (id)
        ON DELETE SET NULL,
    CONSTRAINT fk_chore_proposals_chore FOREIGN KEY (chore_id)
        REFERENCES chores (id)
        ON DELETE SET NULL
);

CREATE INDEX idx_chore_proposals_household_status ON chore_proposals (household_id, status);
