package genius.project.orchestrate.integration;

import genius.project.orchestrate.chore.internal.persistence.ChoreCompletionEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreParticipantEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreParticipantId;
import genius.project.orchestrate.chore.internal.persistence.RotationScheduleEntity;
import genius.project.orchestrate.chore.internal.persistence.ScheduledSwapEntity;
import genius.project.orchestrate.household.internal.persistence.HouseholdEntity;
import genius.project.orchestrate.household.internal.persistence.InvitationCodeEntity;
import genius.project.orchestrate.household.internal.persistence.MembershipEntity;
import genius.project.orchestrate.household.internal.persistence.MembershipId;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;

import genius.project.orchestrate.user.internal.persistence.UserEntity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє правила рівності JPA-сутностей: рівність за непорожнім ідентифікатором, стабільний
 * {@code hashCode} на основі класу сутності та коректну роботу з проксі Hibernate.
 */
@IntegrationTest
class EntityEqualityTest extends IntegrationTestBase {

    private static final Instant AT = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("дві нові сутності без ідентифікатора не рівні")
    void newEntitiesWithoutId_AreNotEqual() {
        assertThat(new UserEntity(null, "A", "a@example.com", AT))
                .isNotEqualTo(new UserEntity(null, "B", "b@example.com", AT));
        assertThat(new HouseholdEntity(null, "A", null, AT))
                .isNotEqualTo(new HouseholdEntity(null, "B", null, AT));
        assertThat(new ChoreEntity(null, null, "A", null, 7, false, AT))
                .isNotEqualTo(new ChoreEntity(null, null, "B", null, 7, false, AT));
        assertThat(new ScheduledSwapEntity(null, null, null, null, 1, AT))
                .isNotEqualTo(new ScheduledSwapEntity(null, null, null, null, 1, AT));
        assertThat(new RotationScheduleEntity(null, java.util.List.of(), 0, 0, AT, null))
                .isNotEqualTo(new RotationScheduleEntity(null, java.util.List.of(), 0, 0, AT, null));
        assertThat(new InvitationCodeEntity("AAAA", null, null, AT, AT))
                .isNotEqualTo(new InvitationCodeEntity("BBBB", null, null, AT, AT));
    }

    @Test
    @DisplayName("сутність лишається в HashSet після присвоєння ідентифікатора")
    void entityStaysInHashSetAfterIdAssignment() {
        ChoreEntity chore = new ChoreEntity(null, null, "Сміття", null, 7, false, AT);
        Set<ChoreEntity> chores = new HashSet<>();
        chores.add(chore);

        chore.setId(UUID.randomUUID());

        assertThat(chores).contains(chore);
    }

    @Test
    @DisplayName("проксі Hibernate дорівнює завантаженій сутності й має той самий hashCode")
    void proxyEqualsLoadedEntity() {
        UUID owner = db.user("owner@example.com");
        UUID householdId = db.household(owner);
        UUID choreId = db.chore(householdId, "Сміття", false);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.execute(status -> {
            ChoreEntity loaded = entityManager.find(ChoreEntity.class, choreId);
            // Від'єднуємо завантажену сутність, щоб getReference створив окремий проксі.
            entityManager.detach(loaded);
            ChoreEntity proxy = entityManager.getReference(ChoreEntity.class, choreId);

            assertThat(proxy).isNotSameAs(loaded);
            assertThat(proxy).isEqualTo(loaded);
            assertThat(loaded).isEqualTo(proxy);
            assertThat(proxy.hashCode()).isEqualTo(loaded.hashCode());
            return null;
        });
    }

    @Test
    @DisplayName("сутності зі складеним ключем рівні за ключем і не рівні за різними ключами")
    void compositeKeyEntities_UseKeyAsIdentity() {
        UUID householdId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MembershipEntity first = new MembershipEntity(
                new HouseholdEntity(householdId, "Дім", userId, AT),
                new MembershipId(householdId, userId),
                Set.of(),
                AT);

        MembershipEntity sameKey = new MembershipEntity(
                new HouseholdEntity(householdId, "Дім", userId, AT),
                new MembershipId(householdId, userId),
                Set.of(),
                AT);

        assertThat(first).isEqualTo(sameKey).hasSameHashCodeAs(sameKey);
        assertThat(first).isNotEqualTo(new MembershipEntity(
                new HouseholdEntity(householdId, "Дім", userId, AT),
                new MembershipId(householdId, UUID.randomUUID()),
                Set.of(),
                AT));
        assertThat(new ChoreParticipantEntity(null, new ChoreParticipantId(householdId, userId), AT, false))
                .isNotEqualTo(new ChoreParticipantEntity(null, new ChoreParticipantId(householdId, UUID.randomUUID()), AT, false));
    }
}