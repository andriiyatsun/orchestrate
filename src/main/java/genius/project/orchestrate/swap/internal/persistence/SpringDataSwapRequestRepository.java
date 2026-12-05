package genius.project.orchestrate.swap.internal.persistence;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.swap.SwapRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data-репозиторій запитів на обмін.
 * <p>Два окремі запити {@code existsPending...} замість одного з параметром {@code null} у
 * {@code is null}: так тип параметра завжди відомий, а постійний і тимчасовий обмін перевіряються
 * різними умовами.
 */
public interface SpringDataSwapRequestRepository extends JpaRepository<SwapRequestEntity, UUID> {

    List<SwapRequestEntity> findByChoreIdOrderByCreatedAtDesc(UUID choreId);

    long countByChoreIdAndStatus(UUID choreId, SwapRequestStatus status);

    long countByStatus(SwapRequestStatus status);

    /** Дубль постійного обміну: та сама пара в будь-якому напрямку, {@code cycle_number = NULL}. */
    @Query("""
            select count(r) > 0 from SwapRequestEntity r
            where r.choreId = :choreId
              and r.status = genius.project.orchestrate.swap.SwapRequestStatus.PENDING
              and r.swapType = :swapType
              and r.cycleNumber is null
              and ((r.initiatorUserId = :first and r.receiverUserId = :second)
                or (r.initiatorUserId = :second and r.receiverUserId = :first))
            """)
    boolean existsPendingWithoutCycle(
            @Param("choreId") UUID choreId,
            @Param("first") UUID firstUserId,
            @Param("second") UUID secondUserId,
            @Param("swapType") SwapType swapType);

    /** Дубль тимчасового обміну: та сама пара в будь-якому напрямку і той самий цикл. */
    @Query("""
            select count(r) > 0 from SwapRequestEntity r
            where r.choreId = :choreId
              and r.status = genius.project.orchestrate.swap.SwapRequestStatus.PENDING
              and r.swapType = :swapType
              and r.cycleNumber = :cycleNumber
              and ((r.initiatorUserId = :first and r.receiverUserId = :second)
                or (r.initiatorUserId = :second and r.receiverUserId = :first))
            """)
    boolean existsPendingForCycle(
            @Param("choreId") UUID choreId,
            @Param("first") UUID firstUserId,
            @Param("second") UUID secondUserId,
            @Param("swapType") SwapType swapType,
            @Param("cycleNumber") Integer cycleNumber);

    /** Запити в стані {@code PENDING}, де користувач є ініціатором або отримувачем. */
    @Query("""
            select r from SwapRequestEntity r
            where r.status = genius.project.orchestrate.swap.SwapRequestStatus.PENDING
              and (r.initiatorUserId = :userId or r.receiverUserId = :userId)
            """)
    List<SwapRequestEntity> findPendingInvolving(@Param("userId") UUID userId);

    @Query("""
            select r from SwapRequestEntity r
            where r.choreId = :choreId
              and r.status = :status
            order by r.createdAt desc
            """)
    List<SwapRequestEntity> findByChoreIdAndStatusOrdered(
            @Param("choreId") UUID choreId,
            @Param("status") SwapRequestStatus status);

    @Query("""
            select distinct r from SwapRequestEntity r
            where r.choreId = :choreId
              and (r.initiatorUserId = :userId or r.receiverUserId = :userId)
            order by r.createdAt desc
            """)
    List<SwapRequestEntity> findInvolvingUser(
            @Param("choreId") UUID choreId,
            @Param("userId") UUID userId);

    @Query(value = """
            select status as status, count(*) as total
            from swap_requests
            where chore_id = :choreId
            group by status
            order by status
            """, nativeQuery = true)
    List<StatusCount> countByStatusNative(@Param("choreId") UUID choreId);

    interface StatusCount {

        String getStatus();

        long getTotal();
    }
}