package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ConfirmationStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA-сутність факту виконання обов'язку (таблиця {@code chore_completions}).
 * <p>{@code version} — лічильник оптимістичного блокування: {@code null} означає новий запис,
 * а зміна статусу підтвердження збільшує його на одиницю.
 */
@Entity
@Table(name = "chore_completions")
public class ChoreCompletionEntity {

    @Id
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "chore_id", nullable = false)
    private ChoreEntity chore;

    @Column(name = "completed_by_user_id", nullable = false)
    private UUID completedByUserId;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConfirmationStatus status;

    @Column(name = "confirmed_by_user_id")
    private UUID confirmedByUserId;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    /** Номер циклу ротації, у якому відмічено виконання; не змінюється після створення. */
    @Column(name = "cycle_number", updatable = false)
    private Integer cycleNumber;

    @Column(name = "rejection_comment", length = 500)
    private String rejectionComment;

    protected ChoreCompletionEntity() {}

    public ChoreCompletionEntity(UUID id, ChoreEntity chore, UUID completedByUserId, Instant completedAt,
                                 ConfirmationStatus status, UUID confirmedByUserId, Instant confirmedAt,
                                 Integer cycleNumber, Long version) {
        this.id = id;
        this.chore = chore;
        this.completedByUserId = completedByUserId;
        this.completedAt = completedAt;
        this.status = status;
        this.confirmedByUserId = confirmedByUserId;
        this.confirmedAt = confirmedAt;
        this.cycleNumber = cycleNumber;
        this.version = version;
    }

    public ChoreCompletionEntity(UUID id, ChoreEntity chore, UUID completedByUserId, Instant completedAt,
                                 ConfirmationStatus status, UUID confirmedByUserId, Instant confirmedAt,
                                 Integer cycleNumber, Long version, String rejectionComment) {
        this(id, chore, completedByUserId, completedAt, status, confirmedByUserId, confirmedAt, cycleNumber, version);
        this.rejectionComment = rejectionComment;
    }

    public UUID getId() { return id; }
    public Long getVersion() { return version; }
    public ChoreEntity getChore() { return chore; }
    public UUID getCompletedByUserId() { return completedByUserId; }
    public Instant getCompletedAt() { return completedAt; }
    public ConfirmationStatus getStatus() { return status; }
    public UUID getConfirmedByUserId() { return confirmedByUserId; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Integer getCycleNumber() { return cycleNumber; }
    public String getRejectionComment() { return rejectionComment; }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof 
ChoreCompletionEntity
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
ChoreCompletionEntity
.class.hashCode();
    }
}