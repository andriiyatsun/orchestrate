package genius.project.orchestrate.chore.internal.domain;

import genius.project.orchestrate.chore.exception.SameUserSwapException;
import genius.project.orchestrate.chore.exception.UserNotInRotationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Перевіряє правила ротації на рівні доменного об'єкта: постійний обмін передає відповідальність
 * негайно, тимчасовий — замінює відповідального лише у своєму циклі й не змінює базовий порядок.
 */
class RotationScheduleTest {

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");

    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final UUID USER_C = UUID.randomUUID();

    @Test
    @DisplayName("постійний обмін відповідального: індекс не змінюється, відповідальність переходить")
    void swapParticipantsKeepsIndexAndHandsOverResponsibility() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 0, 1);

        RotationSchedule result = current.swapParticipants(USER_A, USER_B);

        assertThat(result.baseOrder()).containsExactly(USER_B, USER_A, USER_C);
        assertThat(result.currentIndex()).isZero();
        assertThat(result.currentResponsible()).isEqualTo(USER_B);
        assertThat(result.currentCycleNumber()).isEqualTo(1);
    }

    @Test
    @DisplayName("постійний обмін двох не-відповідальних: відповідальний не змінюється")
    void swapParticipantsWithoutResponsible() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 0, 1);

        RotationSchedule result = current.swapParticipants(USER_B, USER_C);

        assertThat(result.baseOrder()).containsExactly(USER_A, USER_C, USER_B);
        assertThat(result.currentResponsible()).isEqualTo(USER_A);
    }

    @Test
    @DisplayName("обмін із користувачем поза групою заборонений")
    void swapParticipantsRejectsStranger() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B), 0, 1);

        assertThatThrownBy(() -> current.swapParticipants(USER_A, UUID.randomUUID()))
                .isInstanceOf(UserNotInRotationException.class);
    }

    @Test
    @DisplayName("обмін користувача із самим собою заборонений")
    void swapParticipantsRejectsSameUser() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B), 0, 1);

        assertThatThrownBy(() -> current.swapParticipants(USER_A, USER_A))
                .isInstanceOf(SameUserSwapException.class);
    }

    @Test
    @DisplayName("без тимчасових обмінів відповідальний — базовий")
    void responsibleWithoutSwaps() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 1, 2);

        assertThat(current.responsibleWith(List.of())).isEqualTo(USER_B);
    }

    @Test
    @DisplayName("тимчасовий обмін замінює відповідального на другого учасника")
    void responsibleReplacedBySwap() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 1, 2);

        assertThat(current.responsibleWith(List.of(swap(USER_C, USER_B, 2)))).isEqualTo(USER_C);
        assertThat(current.responsibleWith(List.of(swap(USER_B, USER_C, 2)))).isEqualTo(USER_C);
    }

    @Test
    @DisplayName("тимчасовий обмін, що не стосується відповідального, нічого не змінює")
    void responsibleUnchangedByForeignSwap() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 1, 2);

        assertThat(current.responsibleWith(List.of(swap(USER_A, USER_C, 2)))).isEqualTo(USER_B);
    }

    @Test
    @DisplayName("заміна поза групою ігнорується")
    void replacementOutsideGroupIsIgnored() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B), 0, 2);

        assertThat(current.responsibleWith(List.of(swap(USER_A, UUID.randomUUID(), 2)))).isEqualTo(USER_A);
    }

    @Test
    @DisplayName("базовий відповідальний за циклом обчислюється зі зсувом і зацикленням")
    void baseResponsibleAtCycle() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B, USER_C), 1, 5);

        assertThat(current.baseResponsibleAtCycle(5)).isEqualTo(USER_B);
        assertThat(current.baseResponsibleAtCycle(6)).isEqualTo(USER_C);
        assertThat(current.baseResponsibleAtCycle(7)).isEqualTo(USER_A);
        assertThat(current.baseResponsibleAtCycle(4)).isEqualTo(USER_A);
        assertThat(current.baseResponsibleAtCycle(3)).isEqualTo(USER_C);
    }

    @Test
    @DisplayName("перехід на новий цикл збільшує номер і зсуває індекс, порядок не змінюється")
    void advancedMovesIndexAndCycle() {
        RotationSchedule current = schedule(List.of(USER_A, USER_B), 1, 3);

        RotationSchedule result = current.advanced(NOW);

        assertThat(result.currentIndex()).isZero();
        assertThat(result.currentCycleNumber()).isEqualTo(4);
        assertThat(result.baseOrder()).containsExactly(USER_A, USER_B);
    }

    private RotationSchedule schedule(List<UUID> order, int index, int cycle) {
        return new RotationSchedule(CHORE_ID, order, index, cycle, Instant.now(), null);
    }

    private ScheduledSwap swap(UUID from, UUID to, int cycle) {
        return new ScheduledSwap(UUID.randomUUID(), CHORE_ID, from, to, cycle, Instant.now());
    }
}