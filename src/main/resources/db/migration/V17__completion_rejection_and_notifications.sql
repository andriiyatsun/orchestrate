ALTER TABLE chore_completions ADD COLUMN rejection_comment VARCHAR(500);

CREATE TABLE user_notifications (
    id           UUID                     NOT NULL,
    user_id      UUID                     NOT NULL,
    household_id UUID,
    type         VARCHAR(40)              NOT NULL,
    title        VARCHAR(200)             NOT NULL,
    message      VARCHAR(1000),
    link         VARCHAR(300),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    read_at      TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_user_notifications PRIMARY KEY (id),
    CONSTRAINT fk_user_notifications_user FOREIGN KEY (user_id)
        REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_user_notifications_household FOREIGN KEY (household_id)
        REFERENCES households (id)
        ON DELETE CASCADE
);

CREATE INDEX idx_user_notifications_user_created_at ON user_notifications (user_id, created_at);
CREATE INDEX idx_user_notifications_user_unread ON user_notifications (user_id) WHERE read_at IS NULL;
