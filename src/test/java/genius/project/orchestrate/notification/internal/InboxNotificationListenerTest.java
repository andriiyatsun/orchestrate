package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.chore.CompletionRejectedEvent;
import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.notification.NotificationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class InboxNotificationListenerTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final UUID EXECUTOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID REVIEWER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private final NotificationInbox inbox = mock(NotificationInbox.class);
    private final InboxNotificationListener listener = new InboxNotificationListener(inbox);

    @Test
    @DisplayName("відхилене виконання дає виконавцю сповіщення з коментарем і посиланням на обов'язок")
    void rejection_WithComment_NotifiesExecutor() {
        listener.on(new CompletionRejectedEvent(HOUSEHOLD_ID, CHORE_ID, "Посуд", UUID.randomUUID(),
                EXECUTOR, REVIEWER, "Богдан", "Лишилася сковорідка"));

        verify(inbox).send(EXECUTOR, HOUSEHOLD_ID, NotificationType.COMPLETION_REJECTED,
                "Потрібно переробити: Посуд",
                "Богдан: «Лишилася сковорідка»",
                "/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID);
    }

    @Test
    @DisplayName("відхилення без коментаря все одно сповіщає виконавця")
    void rejection_WithoutComment_StillNotifies() {
        listener.on(new CompletionRejectedEvent(HOUSEHOLD_ID, CHORE_ID, "Посуд", UUID.randomUUID(),
                EXECUTOR, REVIEWER, null, null));

        verify(inbox).send(eq(EXECUTOR), eq(HOUSEHOLD_ID), eq(NotificationType.COMPLETION_REJECTED),
                eq("Потрібно переробити: Посуд"),
                eq("Перевіряючий відхилив виконання без коментаря. Виконайте обов’язок ще раз."),
                eq("/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID));
    }
}
