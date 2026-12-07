package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import genius.project.starter.notification.Notification;
import genius.project.starter.notification.NotificationSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@IntegrationTest
class PendingCompletionReminderIntegrationTest extends IntegrationTestBase {

    @MockitoBean
    private NotificationSender notificationSender;

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("Прострочені виконання дають сповіщення тим, хто може їх підтвердити")
    void overdueCompletions_NotifyConfirmers() {
        UUID owner = db.user("owner@example.com");
        UUID performer = db.user("performer@example.com");
        UUID outsider = db.user("no-rights@example.com");
        UUID household = db.household(owner);
        db.member(household, performer, MembershipPermission.CONFIRM_COMPLETIONS);
        db.member(household, outsider);
        UUID chore = db.chore(household, "Посуд", true);
        completion(chore, performer, 1, "30");
        completion(chore, performer, 2, "1");
        unlock();

        run();

        ArgumentCaptor<Notification> sent = ArgumentCaptor.forClass(Notification.class);
        verify(notificationSender).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("chore.pending-completions");
        assertThat(sent.getValue().details())
                .containsEntry("householdId", household)
                .containsEntry("count", 1)
                .containsEntry("recipientUserIds", List.of(owner))
                .containsKey("oldestCompletedAt");
    }

    @Test
    @DisplayName("Свіжі виконання не дають сповіщень")
    void recentCompletions_NotifyNobody() {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Посуд", true);
        completion(chore, owner, 1, "1");
        unlock();

        run();

        verify(notificationSender, never()).send(any());
    }

    private void run() {
        ReflectionTestUtils.invokeMethod(context.getBean("pendingCompletionReminderJob"), "remindPendingCompletions");
    }

    private void unlock() {
        jdbc.sql("update shedlock set lock_until = timestamp '2000-01-01 00:00:00'").update();
    }

    private void completion(UUID chore, UUID performer, int cycle, String hoursAgo) {
        jdbc.sql("insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status, "
                        + "cycle_number, version) values (?, ?, ?, current_timestamp - interval '" + hoursAgo
                        + "' hour, 'PENDING', ?, 0)")
                .params(UUID.randomUUID(), chore, performer, cycle).update();
    }
}
