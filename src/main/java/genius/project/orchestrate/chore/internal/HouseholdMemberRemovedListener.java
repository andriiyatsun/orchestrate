package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.internal.service.FormerMemberCleanup;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.household.MemberRemovedFromHousehold;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Прибирає колишнього учасника дому з усіх ротацій цього дому.
 * <p>Слухач синхронний ({@link EventListener}) і працює в транзакції видалення членства: якщо
 * прибирання впаде, відкотиться й видалення членства. Учасник видаляється тим самим шляхом, що й
 * ручне видалення ({@link ChoreParticipantService#removeMember}) — це переобирає відповідального
 * або лишає порожню групу, як і раніше. Відкладені обміни з цим користувачем видаляються.
 * <p>Обов'язки беруться як ідентифікатори: завантажувати колекцію учасників не можна, інакше
 * керована колекція з {@code orphanRemoval} поверне щойно видалений рядок.
 */
@Component
class HouseholdMemberRemovedListener {

    private static final Logger log = LoggerFactory.getLogger(HouseholdMemberRemovedListener.class);

    private final ChoreRepository choreRepository;
    private final FormerMemberCleanup formerMemberCleanup;
    private final ScheduledSwapRepository scheduledSwapRepository;

    HouseholdMemberRemovedListener(ChoreRepository choreRepository,
                                   FormerMemberCleanup formerMemberCleanup,
                                   ScheduledSwapRepository scheduledSwapRepository) {
        this.choreRepository = choreRepository;
        this.formerMemberCleanup = formerMemberCleanup;
        this.scheduledSwapRepository = scheduledSwapRepository;
    }

    @EventListener
    void on(MemberRemovedFromHousehold event) {
        for (var choreId : choreRepository.findChoreIdsByHouseholdIdAndParticipant(
                event.householdId(), event.userId())) {
            formerMemberCleanup.removeFormerMember(choreId, event.userId());
            scheduledSwapRepository.deleteInvolving(choreId, event.userId());
            log.info("Former member removed from rotation: choreId={}, userId={}", choreId, event.userId());
        }
    }
}