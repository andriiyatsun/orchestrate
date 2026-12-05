package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.MemberRemovedFromHousehold;
import genius.project.orchestrate.user.UserDeletionRequested;
import genius.project.orchestrate.household.exception.HouseholdNotFoundException;
import genius.project.orchestrate.household.exception.OwnerMustTransferOwnershipException;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.repository.HouseholdRepository;
import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Прибирає користувача з усіх домів перед анонімізацією облікового запису.
 * <p>Слухач синхронний ({@link EventListener}) і працює в транзакції видалення користувача: будь-який
 * виняток відкочує видалення повністю, тому напіванонімізованих користувачів не буває.
 * <p>Правила для кожного дому:
 * <ul>
 *   <li>власник із іншими учасниками — видалення неможливе, поки не передано власність
 *       ({@link OwnerMustTransferOwnershipException});</li>
 *   <li>власник і єдиний учасник — дім видаляється разом із членствами й кодом запрошення;</li>
 *   <li>звичайний учасник — виходить, і публікується {@link MemberRemovedFromHousehold}, щоб модулі
 *       {@code chore} і {@code swap} прибрали його дані.</li>
 * </ul>
 * Модуль {@code user} про ці правила не знає: він лише публікує подію.
 */
@Component
class HouseholdUserDeletionListener {

    private static final Logger log = LoggerFactory.getLogger(HouseholdUserDeletionListener.class);

    private final HouseholdRepository householdRepository;
    private final MembershipRepository membershipRepository;
    private final InvitationCodeRepository invitationCodeRepository;
    private final ApplicationEventPublisher eventPublisher;

    HouseholdUserDeletionListener(HouseholdRepository householdRepository,
                                  MembershipRepository membershipRepository,
                                  InvitationCodeRepository invitationCodeRepository,
                                  ApplicationEventPublisher eventPublisher) {
        this.householdRepository = householdRepository;
        this.membershipRepository = membershipRepository;
        this.invitationCodeRepository = invitationCodeRepository;
        this.eventPublisher = eventPublisher;
    }

    @EventListener
    @Transactional
    void on(UserDeletionRequested event) {
        for (Membership membership : membershipRepository.findByUserId(event.userId())) {
            Household household = householdRepository.findById(membership.householdId())
                    .orElseThrow(() -> new HouseholdNotFoundException(membership.householdId()));

            if (household.isOwnedBy(event.userId())) {
                removeOwner(event, household);
            } else {
                membershipRepository.delete(household.id(), event.userId());
                eventPublisher.publishEvent(new MemberRemovedFromHousehold(household.id(), event.userId()));
                log.info("User left household before deletion: householdId={}, userId={}",
                        household.id(), event.userId());
            }
        }
    }

    private void removeOwner(UserDeletionRequested event, Household household) {
        if (membershipRepository.findByHouseholdId(household.id()).size() > 1) {
            throw new OwnerMustTransferOwnershipException(household.id());
        }
        invitationCodeRepository.deleteByHouseholdId(household.id());
        membershipRepository.deleteByHouseholdId(household.id());
        householdRepository.deleteById(household.id());
        log.info("Household deleted with its only member: householdId={}, userId={}",
                household.id(), event.userId());
    }
}