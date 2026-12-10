package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.chore.CompletionRejectedEvent;
import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.notification.NotificationType;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class InboxNotificationListener {

    private final NotificationInbox inbox;

    InboxNotificationListener(NotificationInbox inbox) {
        this.inbox = inbox;
    }

    @ApplicationModuleListener
    void on(CompletionRejectedEvent event) {
        String reviewer = event.rejectedByName() == null ? "Перевіряючий" : event.rejectedByName();
        String message = event.comment() == null
                ? reviewer + " відхилив виконання без коментаря. Виконайте обов’язок ще раз."
                : reviewer + ": «" + event.comment() + "»";
        inbox.send(event.executorId(), event.householdId(), NotificationType.COMPLETION_REJECTED,
                "Потрібно переробити: " + event.choreName(),
                message,
                "/households/" + event.householdId() + "/chores/" + event.choreId());
    }
}
