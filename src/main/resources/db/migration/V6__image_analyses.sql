-- Orchestrate — V6__image_analyses.sql
--
-- Історія AI-аналізів фото кімнат. Один рядок = один виклик мультимодальної моделі.
-- photo_status і dominant_zone винесені в окремі стовпці з індексами для фільтрації історії;
-- suggestions_json зберігає знімок списку пропозицій від моделі як JSON-рядок (список лише читається,
-- пошуку за його елементами немає).
-- fallback = TRUE, коли результат узято з резервного значення, а не від моделі.
-- Без FK на users і chores: запис історичний і не залежить від життєвого циклу цих сутностей.

CREATE TABLE image_analyses (
    id                 UUID                     NOT NULL,
    file_name          VARCHAR(255)             NOT NULL,
    content_type       VARCHAR(100)             NOT NULL,
    photo_status       VARCHAR(20)              NOT NULL,
    dominant_zone      VARCHAR(20)              NOT NULL,
    summary            VARCHAR(500)             NOT NULL,
    suggestions_json   VARCHAR(8000)            NOT NULL,
    model              VARCHAR(100)             NOT NULL,
    fallback           BOOLEAN                  NOT NULL DEFAULT FALSE,
    processing_time_ms BIGINT                   NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_image_analyses PRIMARY KEY (id),
    CONSTRAINT chk_image_analyses_photo_status
        CHECK (photo_status IN ('USABLE', 'POOR_QUALITY', 'NOT_A_ROOM')),
    CONSTRAINT chk_image_analyses_dominant_zone
        CHECK (dominant_zone IN ('KITCHEN', 'BATHROOM', 'LIVING_ROOM', 'BEDROOM', 'HALLWAY', 'BALCONY', 'OTHER')),
    CONSTRAINT chk_image_analyses_processing_time CHECK (processing_time_ms >= 0)
);

CREATE INDEX idx_image_analyses_created_at ON image_analyses (created_at);
CREATE INDEX idx_image_analyses_photo_status ON image_analyses (photo_status);
CREATE INDEX idx_image_analyses_dominant_zone ON image_analyses (dominant_zone);
