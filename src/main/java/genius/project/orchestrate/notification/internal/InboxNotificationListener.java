package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.chore.ChoreProposalDecidedEvent;
import genius.project.orchestrate.chore.ChoreProposedEvent;
import genius.project.orchestrate.chore.CompletionRejectedEvent;
import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.notification.NotificationType;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
class InboxNotificationListener {

    private static final String HOUSEHOLDS_PATH = "/households/";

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
                choreLink(event.householdId(), event.choreId()));
    }

    @ApplicationModuleListener
    void on(ChoreProposedEvent event) {
        String author = event.proposedByName() == null ? "Мешканець" : event.proposedByName();
        for (var recipientId : event.recipientIds()) {
            inbox.send(recipientId, event.householdId(), NotificationType.CHORE_PROPOSED,
                    "Нова пропозиція обов’язку: " + event.choreName(),
                    author + " пропонує додати обов’язок «" + event.choreName() + "».",
                    boardLink(event.householdId()));
        }
    }

    @ApplicationModuleListener
    void on(ChoreProposalDecidedEvent event) {
        String reviewer = event.decidedByName() == null ? "Адміністратор" : event.decidedByName();
        if (event.accepted()) {
            inbox.send(event.proposedById(), event.householdId(), NotificationType.CHORE_PROPOSAL_DECIDED,
                    "Пропозицію прийнято: " + event.choreName(),
                    reviewer + " додав обов’язок «" + event.choreName() + "» на дошку.",
                    choreLink(event.householdId(), event.choreId()));
        } else {
            inbox.send(event.proposedById(), event.householdId(), NotificationType.CHORE_PROPOSAL_DECIDED,
                    "Пропозицію відхилено: " + event.choreName(),
                    reviewer + " відхилив пропозицію «" + event.choreName() + "».",
                    boardLink(event.householdId()));
        }
    }

    private static String choreLink(UUID householdId, UUID choreId) {
        return HOUSEHOLDS_PATH + householdId + "/chores/" + choreId;
    }

    private static String boardLink(UUID householdId) {
        return HOUSEHOLDS_PATH + householdId + "/board";
    }
}
