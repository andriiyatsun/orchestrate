package genius.project.orchestrate.swap.internal.persistence;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.swap.SwapRequestStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA-сутність запиту на обмін чергою (таблиця {@code swap_requests}).
 * <p>{@code version} — лічильник оптимістичного блокування: {@code null} означає новий запит,
 * а зміна статусу або умов обміну збільшує його на одиницю. Це не дає двом одночасним
 * відповідям на один запит обом застосувати обмін.
 * <p>Ідентифікатор генерує застосунок ({@code UUID.randomUUID()}) і передає його в доменному
 * об'єкті: {@code @GeneratedValue} тут немає, тому вставка не залежить від генератора БД.
 */
@Entity
@Table(name = "swap_requests")
public class SwapRequestEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "chore_id", nullable = false, updatable = false)
    private UUID choreId;

    @Column(name = "initiator_user_id", nullable = false, updatable = false)
    private UUID initiatorUserId;

    @Column(name = "receiver_user_id", nullable = false, updatable = false)
    private UUID receiverUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SwapRequestStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "swap_type", nullable = false, length = 20)
    private SwapType swapType;

    @Column(name = "cycle_number")
    private Integer cycleNumber;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SwapRequestEntity() {
    }

    public UUID getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    /**
     * Заповнюється мапером із доменного об'єкта під час створення або оновлення запиту.
     * Далі версією керує Hibernate, тому в прикладному коді сетер не використовується.
     */
    public void setVersion(Long version) {
        this.version = version;
    }

    public UUID getChoreId() {
        return choreId;
    }

    public UUID getInitiatorUserId() {
        return initiatorUserId;
    }

    public UUID getReceiverUserId() {
        return receiverUserId;
    }

    public SwapRequestStatus getStatus() {
        return status;
    }

    public SwapType getSwapType() {
        return swapType;
    }

    public Integer getCycleNumber() {
        return cycleNumber;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public void setChoreId(UUID choreId) {
        this.choreId = choreId;
    }

    public void setInitiatorUserId(UUID initiatorUserId) {
        this.initiatorUserId = initiatorUserId;
    }

    public void setReceiverUserId(UUID receiverUserId) {
        this.receiverUserId = receiverUserId;
    }

    public void setStatus(SwapRequestStatus status) {
        this.status = status;
    }

    public void setSwapType(SwapType swapType) {
        this.swapType = swapType;
    }

    public void setCycleNumber(Integer cycleNumber) {
        this.cycleNumber = cycleNumber;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof 
SwapRequestEntity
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
SwapRequestEntity
.class.hashCode();
    }
}