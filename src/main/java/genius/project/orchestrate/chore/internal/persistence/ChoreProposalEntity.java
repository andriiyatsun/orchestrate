package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreProposalStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chore_proposals")
public class ChoreProposalEntity {

    @Id
    private UUID id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private UUID householdId;

    @Column(name = "proposed_by_user_id", nullable = false, updatable = false)
    private UUID proposedByUserId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(name = "recurrence_days", nullable = false)
    private int recurrenceDays;

    @Column(name = "requires_confirmation", nullable = false)
    private boolean requiresConfirmation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ChoreDifficulty difficulty;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChoreProposalStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "decided_by_user_id")
    private UUID decidedByUserId;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "chore_id")
    private UUID choreId;

    protected ChoreProposalEntity() {
    }

    public ChoreProposalEntity(UUID id, UUID householdId, UUID proposedByUserId, String name, String description,
                               int recurrenceDays, boolean requiresConfirmation, ChoreDifficulty difficulty,
                               Instant createdAt) {
        this.id = id;
        this.householdId = householdId;
        this.proposedByUserId = proposedByUserId;
        this.name = name;
        this.description = description;
        this.recurrenceDays = recurrenceDays;
        this.requiresConfirmation = requiresConfirmation;
        this.difficulty = difficulty;
        this.status = ChoreProposalStatus.PENDING;
        this.createdAt = createdAt;
    }

    public void accept(UUID deciderId, Instant at, UUID createdChoreId) {
        decide(ChoreProposalStatus.ACCEPTED, deciderId, at);
        this.choreId = createdChoreId;
    }

    public void reject(UUID deciderId, Instant at) {
        decide(ChoreProposalStatus.REJECTED, deciderId, at);
    }

    private void decide(ChoreProposalStatus target, UUID deciderId, Instant at) {
        this.status = target;
        this.decidedByUserId = deciderId;
        this.decidedAt = at;
    }

    public UUID getId() { return id; }
    public UUID getHouseholdId() { return householdId; }
    public UUID getProposedByUserId() { return proposedByUserId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public int getRecurrenceDays() { return recurrenceDays; }
    public boolean isRequiresConfirmation() { return requiresConfirmation; }
    public ChoreDifficulty getDifficulty() { return difficulty; }
    public ChoreProposalStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getDecidedByUserId() { return decidedByUserId; }
    public Instant getDecidedAt() { return decidedAt; }
    public UUID getChoreId() { return choreId; }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ChoreProposalEntity that)) {
            return false;
        }
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return ChoreProposalEntity.class.hashCode();
    }
}
