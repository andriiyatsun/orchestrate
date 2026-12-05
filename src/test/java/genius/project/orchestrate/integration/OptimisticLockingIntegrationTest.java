package genius.project.orchestrate.integration;

import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Перевіряє оптимістичне блокування трьох агрегатів, зміни яких ідуть за схемою
 * «прочитати → перевірити → записати»: розкладу ротації, запиту на обмін і факту виконання.
 * Застаріла версія не дає записати стан, а зміна самого лише порядку ротації збільшує версію.
 */
@IntegrationTest
class OptimisticLockingIntegrationTest extends IntegrationTestBase {

    @Autowired
    private RotationRepository rotationRepository;

    @Autowired
    private SwapRequestRepository swapRequestRepository;

    @Autowired
    private ChoreCompletionRepository completionStore;

    @Autowired
    private RotationService rotationService;

    @Test
    @DisplayName("застаріла версія розкладу ротації → OptimisticLockingFailureException")
    void staleRotationVersion_IsRejected() {
        Fixture fixture = seedRotatedChore();
        RotationSchedule stale = rotationRepository.findByChoreId(fixture.choreId()).orElseThrow();

        bumpVersion("rotation_schedules", "chore_id", fixture.choreId());

        assertThatThrownBy(() -> rotationRepository.save(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("застаріла версія запиту на обмін → OptimisticLockingFailureException")
    void staleSwapRequestVersion_IsRejected() {
        Fixture fixture = seedRotatedChore();
        UUID requestId = seedPendingSwapRequest(fixture);
        SwapRequest stale = swapRequestRepository.findById(requestId).orElseThrow();

        bumpVersion("swap_requests", "id", requestId);

        assertThatThrownBy(() -> swapRequestRepository.save(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("застаріла версія факту виконання → OptimisticLockingFailureException")
    void staleCompletionVersion_IsRejected() {
        Fixture fixture = seedRotatedChore();
        UUID completionId = seedPendingCompletion(fixture);
        ChoreCompletion stale = completionStore.findById(completionId).orElseThrow();

        bumpVersion("chore_completions", "id", completionId);

        assertThatThrownBy(() -> completionStore.save(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("зміна лише порядку ротації збільшує version і не чіпає індекс та цикл")
    void changingOnlyRotationOrder_IncrementsVersion() {
        Fixture fixture = seedRotatedChore();
        long before = versionOf("rotation_schedules", "chore_id", fixture.choreId());
        int indexBefore = intColumn("rotation_schedules", "current_index", "chore_id", fixture.choreId());
        int cycleBefore = intColumn("rotation_schedules", "current_cycle_number", "chore_id", fixture.choreId());

        // Обмін двох учасників, які не є поточним відповідальним: змінюється лише rotation_order.
        rotationService.swap(fixture.choreId(), fixture.userB(), fixture.userC(), SwapType.PERMANENT, null);

        assertThat(versionOf("rotation_schedules", "chore_id", fixture.choreId())).isEqualTo(before + 1);
        assertThat(intColumn("rotation_schedules", "current_index", "chore_id", fixture.choreId()))
                .isEqualTo(indexBefore);
        assertThat(intColumn("rotation_schedules", "current_cycle_number", "chore_id", fixture.choreId()))
                .isEqualTo(cycleBefore);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 1 and user_id = ?",
                fixture.choreId(), fixture.userC())).isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 2 and user_id = ?",
                fixture.choreId(), fixture.userB())).isEqualTo(1);
    }

    // -------------------------------------------------------------------------
    // фікстура: дім, обов'язок і ротація з трьох учасників
    // -------------------------------------------------------------------------

    private record Fixture(UUID choreId, UUID userA, UUID userB, UUID userC) {}

    private Fixture seedRotatedChore() {
        UUID alice = db.user("owner@example.com");
        UUID bob = db.user("bob@example.com");
        UUID carol = db.user("carol@example.com");
        UUID household = db.household(alice);
        UUID chore = db.chore(household, "Сміття", true);
        // Порядок [Alice, Bob, Carol], відповідальний — Alice, цикл 1.
        jdbc.sql("insert into rotation_schedules (chore_id, current_index, current_cycle_number, cycle_started_at) "
                        + "values (?, 0, 1, current_timestamp)")
                .params(chore).update();
        jdbc.sql("insert into rotation_order (chore_id, position, user_id) values (?, 0, ?), (?, 1, ?), (?, 2, ?)")
                .params(chore, alice, chore, bob, chore, carol).update();
        return new Fixture(chore, alice, bob, carol);
    }

    private UUID seedPendingSwapRequest(Fixture fixture) {
        UUID requestId = UUID.randomUUID();
        jdbc.sql("insert into swap_requests (id, chore_id, initiator_user_id, receiver_user_id, status, "
                        + "swap_type, cycle_number, created_at) values (?, ?, ?, ?, 'PENDING', 'PERMANENT', null, current_timestamp)")
                .params(requestId, fixture.choreId(), fixture.userA(), fixture.userB())
                .update();
        return requestId;
    }

    private UUID seedPendingCompletion(Fixture fixture) {
        UUID completionId = UUID.randomUUID();
        jdbc.sql("insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status) "
                        + "values (?, ?, ?, current_timestamp, 'PENDING')")
                .params(completionId, fixture.choreId(), fixture.userA())
                .update();
        return completionId;
    }

    private void bumpVersion(String table, String keyColumn, UUID key) {
        jdbc.sql("update " + table + " set version = version + 1 where " + keyColumn + " = ?")
                .params(key).update();
    }

    private long versionOf(String table, String keyColumn, UUID key) {
        return jdbc.sql("select version from " + table + " where " + keyColumn + " = ?")
                .params(key).query(Long.class).single();
    }

    private int intColumn(String table, String column, String keyColumn, UUID key) {
        return jdbc.sql("select " + column + " from " + table + " where " + keyColumn + " = ?")
                .params(key).query(Integer.class).single();
    }
}
