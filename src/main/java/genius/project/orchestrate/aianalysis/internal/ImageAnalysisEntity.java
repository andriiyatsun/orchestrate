package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "image_analyses")
public class ImageAnalysisEntity {

    static final int SUGGESTIONS_JSON_LENGTH = 8000;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private UUID householdId;

    @Column(name = "file_name", nullable = false, updatable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "photo_status", nullable = false, updatable = false, length = 20)
    private PhotoStatus photoStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "dominant_zone", nullable = false, updatable = false, length = 20)
    private RoomZone dominantZone;

    @Column(name = "summary", nullable = false, updatable = false, length = 500)
    private String summary;

    @Column(name = "suggestions_json", nullable = false, updatable = false, length = SUGGESTIONS_JSON_LENGTH)
    private String suggestionsJson;

    @Column(name = "model", nullable = false, updatable = false, length = 100)
    private String model;

    @Column(name = "fallback", nullable = false, updatable = false)
    private boolean fallback;

    @Column(name = "processing_time_ms", nullable = false, updatable = false)
    private long processingTimeMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ImageAnalysisEntity() {
    }

    ImageAnalysisEntity(UUID id, UUID householdId, String fileName, String contentType, PhotoStatus photoStatus,
                        RoomZone dominantZone, String summary, String suggestionsJson, String model,
                        boolean fallback, long processingTimeMs, Instant createdAt) {
        this.id = id;
        this.householdId = householdId;
        this.fileName = fileName;
        this.contentType = contentType;
        this.photoStatus = photoStatus;
        this.dominantZone = dominantZone;
        this.summary = summary;
        this.suggestionsJson = suggestionsJson;
        this.model = model;
        this.fallback = fallback;
        this.processingTimeMs = processingTimeMs;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getHouseholdId() {
        return householdId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public PhotoStatus getPhotoStatus() {
        return photoStatus;
    }

    public RoomZone getDominantZone() {
        return dominantZone;
    }

    public String getSummary() {
        return summary;
    }

    public String getSuggestionsJson() {
        return suggestionsJson;
    }

    public String getModel() {
        return model;
    }

    public boolean isFallback() {
        return fallback;
    }

    public long getProcessingTimeMs() {
        return processingTimeMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof 
ImageAnalysisEntity
 that)) {
            return false;
        }
        return 
id
 != null && 
id
.equals(that.
getId
());
    }

    @Override
    public int hashCode() {
        return 
ImageAnalysisEntity
.class.hashCode();
    }
}