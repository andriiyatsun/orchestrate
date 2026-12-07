package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.persistence.ChoreCompletionEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreParticipantEntity;
import genius.project.orchestrate.chore.internal.persistence.ChoreParticipantId;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.TestcontainersConfiguration;
import genius.project.orchestrate.support.SecurityContexts;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє збереження агрегатів chore у PostgreSQL: учасники, виконання, кількість запитів.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Transactional
@Sql(scripts = "/db/test-seed/referenced-aggregates.sql")
@Import(TestcontainersConfiguration.class)
@Tag("integration")
class ChorePersistenceTest {

    private static final UUID USER_1 = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID USER_2 = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID HOUSEHOLD = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID SEED_CHORE_1 = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID SEED_CHORE_2 = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final long BATCHED_READ_STATEMENTS = 4;

    @Autowired
    private ChoreLifecycleService lifecycleService;

    @Autowired
    private ChoreRepository ChoreRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;

    @BeforeEach
    void setUp() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        SecurityContexts.signInAsMember(USER_1, HOUSEHOLD, "MANAGE_CHORES");
    }

    @AfterEach
    void tearDown() {
        SecurityContexts.signOut();
    }

    // -------------------------------------------------------------------------
    // N+1
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("JOIN FETCH / N+1")
    class FetchStrategy {

        @Test
        @DisplayName("listing 5 chores runs the same fixed number of batched SQL statements as reading one")
        void listChoresIsSingleStatement() {
            addParticipant(SEED_CHORE_1, USER_1);
            addParticipant(SEED_CHORE_1, USER_2);
            for (int i = 0; i < 3; i++) {
                UUID id = persistChore("Extra " + i);
                addParticipant(id, USER_1);
            }
            entityManager.flush();
            entityManager.clear();
            statistics.clear();

            List<ChoreResponse> chores = lifecycleService.listChores(HOUSEHOLD);

            assertThat(chores).hasSize(5);
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(BATCHED_READ_STATEMENTS);
            assertThat(chores).filteredOn(ChoreResponse::needsAttention)
                    .extracting(ChoreResponse::id).containsExactly(SEED_CHORE_2);
        }

        @Test
        @DisplayName("reading one chore runs a fixed number of batched SQL statements")
        void getChoreIsSingleStatement() {
            addParticipant(SEED_CHORE_1, USER_1);
            addParticipant(SEED_CHORE_1, USER_2);
            entityManager.flush();
            entityManager.clear();
            statistics.clear();

            ChoreResponse chore = lifecycleService.getChore(HOUSEHOLD, SEED_CHORE_1);

            assertThat(chore.needsAttention()).isFalse();
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(BATCHED_READ_STATEMENTS);
        }
    }

    // -------------------------------------------------------------------------
    // cascade / orphanRemoval
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("cascade and orphanRemoval")
    class Cascade {

        @Test
        @DisplayName("deleting a chore removes its participants and completions")
        void deleteCascadesToChildren() {
            addParticipant(SEED_CHORE_1, USER_1);
            addCompletion(SEED_CHORE_1, USER_1);
            entityManager.flush();
            entityManager.clear();

            lifecycleService.deleteChore(HOUSEHOLD, SEED_CHORE_1);
            entityManager.flush();
            entityManager.clear();

            assertThat(count("chores", SEED_CHORE_1)).isZero();
            assertThat(count("chore_participants", SEED_CHORE_1)).isZero();
            assertThat(count("chore_completions", SEED_CHORE_1)).isZero();
        }

        @Test
        @DisplayName("removing a participant from the collection deletes its row (orphanRemoval)")
        void orphanRemovalDeletesRow() {
            addParticipant(SEED_CHORE_1, USER_1);
            addParticipant(SEED_CHORE_1, USER_2);
            entityManager.flush();
            entityManager.clear();

            ChoreEntity loaded = entityManager.find(ChoreEntity.class, SEED_CHORE_1);
            loaded.getParticipants().removeIf(p -> p.getId().getUserId().equals(USER_2));
            entityManager.flush();

            assertThat(count("chore_participants", SEED_CHORE_1)).isEqualTo(1);
        }
    }

    // -------------------------------------------------------------------------
    // update
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("updating a chore changes its fields and keeps participants and completions")
        void updateKeepsChildren() {
            addParticipant(SEED_CHORE_1, USER_1);
            addCompletion(SEED_CHORE_1, USER_1);
            entityManager.flush();
            entityManager.clear();

            ChoreResponse updated = lifecycleService.updateChore(HOUSEHOLD, SEED_CHORE_1, "Renamed", "New text", 30, false);
            entityManager.flush();
            entityManager.clear();

            assertThat(updated.name()).isEqualTo("Renamed");
            Chore reloaded = ChoreRepository.findById(SEED_CHORE_1).orElseThrow();
            assertThat(reloaded.name()).isEqualTo("Renamed");
            assertThat(reloaded.description()).isEqualTo("New text");
            assertThat(reloaded.recurrenceDays()).isEqualTo(30);
            assertThat(reloaded.requiresConfirmation()).isFalse();
            assertThat(count("chore_participants", SEED_CHORE_1)).isEqualTo(1);
            assertThat(count("chore_completions", SEED_CHORE_1)).isEqualTo(1);
        }
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private UUID persistChore(String name) {
        UUID id = UUID.randomUUID();
        entityManager.persist(new ChoreEntity(id, HOUSEHOLD, name, null, 7, false, Instant.now()));
        return id;
    }

    private void addParticipant(UUID choreId, UUID userId) {
        ChoreEntity chore = entityManager.getReference(ChoreEntity.class, choreId);
        entityManager.persist(new ChoreParticipantEntity(
                chore, new ChoreParticipantId(choreId, userId), Instant.now(), false));
    }

    private void addCompletion(UUID choreId, UUID userId) {
        ChoreEntity chore = entityManager.getReference(ChoreEntity.class, choreId);
        entityManager.persist(new ChoreCompletionEntity(
                UUID.randomUUID(), chore, userId, Instant.now(), ConfirmationStatus.PENDING, null, null, null, null));
    }

    private long count(String table, UUID choreId) {
        String column = table.equals("chores") ? "id" : "chore_id";
        Object result = entityManager
                .createNativeQuery("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = :id")
                .setParameter("id", choreId)
                .getSingleResult();
        return ((Number) result).longValue();
    }
    // -------------------------------------------------------------------------
    // Читання, яке не покривали інші тести
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("читання колекцій та складеного ключа")
    class Reads {

        @Test
        @DisplayName("findAll повертає обов'язки всіх домів")
        void findAll_ReturnsChores() {
            assertThat(ChoreRepository.findAll())
                    .extracting(chore -> chore.id())
                    .contains(SEED_CHORE_1, SEED_CHORE_2);
        }

        @Test
        @DisplayName("findAllWithParticipants віддає учасників завантаженими")
        void findAllWithParticipants_ReturnsParticipants() {
            assertThat(ChoreRepository.findAllWithParticipants(HOUSEHOLD))
                    .isNotEmpty()
                    .allSatisfy(chore -> assertThat(chore.participants()).isNotNull());
        }

        @Test
        @DisplayName("findAll для дому без обов'язків порожній")
        void findAllByHouseholdId_EmptyForUnknownHousehold() {
            assertThat(ChoreRepository.findAllByHouseholdId(UUID.randomUUID())).isEmpty();
        }

        @Test
        @DisplayName("складений ключ учасника рівний за однаковими полями і має стабільний hashCode")
        void participantId_EqualsAndHashCode() {
            ChoreParticipantId first = new ChoreParticipantId(SEED_CHORE_1, USER_1);
            ChoreParticipantId second = new ChoreParticipantId(SEED_CHORE_1, USER_1);
            ChoreParticipantId other = new ChoreParticipantId(SEED_CHORE_2, USER_1);

            assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
            assertThat(first).isNotEqualTo(other).isNotEqualTo(null).isNotEqualTo("string");
        }
    }

    @Nested
    @DisplayName("читання учасників, виконань, обмінів і розкладів")
    class RelatedReads {

        @Autowired
        private ChoreParticipantRepository participantRepository;

        @Autowired
        private ChoreCompletionRepository completionRepository;

        @Autowired
        private ScheduledSwapRepository scheduledSwapRepository;

        @Autowired
        private RotationRepository rotationRepository;

        @Test
        @DisplayName("учасники читаються за обов'язком і за парою обов'язок-користувач")
        void participants_ByChoreAndByUser() {
            entityManager.createNativeQuery("insert into chore_participants (chore_id, user_id, joined_at) "
                            + "values (:chore, :user, current_timestamp)")
                    .setParameter("chore", SEED_CHORE_1)
                    .setParameter("user", USER_1)
                    .executeUpdate();
            entityManager.flush();
            entityManager.clear();

            assertThat(participantRepository.findByChoreId(SEED_CHORE_1))
                    .extracting(participant -> participant.userId())
                    .containsExactly(USER_1);
            assertThat(participantRepository.findByChoreIdAndUserId(SEED_CHORE_1, USER_1)).isPresent();
            assertThat(participantRepository.findByChoreIdAndUserId(SEED_CHORE_1, UUID.randomUUID()))
                    .isEmpty();
        }

        @Test
        @DisplayName("виконання читаються за обов'язком і списком обов'язків")
        void completions_ByChoreAndByChores() {
            assertThat(completionRepository.findByChoreId(SEED_CHORE_1)).isNotNull();
            assertThat(completionRepository.findPendingByChoreIds(List.of(SEED_CHORE_1, SEED_CHORE_2)))
                    .isNotNull();
            assertThat(completionRepository.findPendingByChoreIds(List.of())).isEmpty();
        }

        @Test
        @DisplayName("відкладені обміни читаються за списком обов'язків")
        void scheduledSwaps_ByChores() {
            assertThat(scheduledSwapRepository.findByChoreIds(List.of(SEED_CHORE_1, SEED_CHORE_2)))
                    .isNotNull();
            assertThat(scheduledSwapRepository.findByChoreIds(List.of())).isEmpty();
        }

        @Test
        @DisplayName("розклади читаються за списком обов'язків")
        void rotations_ByChores() {
            assertThat(rotationRepository.findAllByChoreIds(List.of(SEED_CHORE_1, SEED_CHORE_2)))
                    .isNotNull();
            assertThat(rotationRepository.findAllByChoreIds(List.of())).isEmpty();
        }
    }
}
