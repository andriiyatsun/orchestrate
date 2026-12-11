package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

import java.util.List;

/**
 * MapStruct-мапер модуля {@code chore} між доменними об'єктами та JPA-сутностями.
 * <p>Прості відповідності (зокрема {@link Chore}) генеруються MapStruct. Нетривіальна збірка —
 * ротація зі списком порядку, прив'язка виконання й учасника до свого обов'язку, складений ключ
 * учасника — реалізована {@code default}-методами: сутність будується конструктором, а посилання
 * на обов'язок надає адаптер через {@code getReferenceById}.
 * <p>{@code version} переноситься в обидва боки, тому оптимістичне блокування працює на всьому шляху
 * «читання → домен → запис».
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ChorePersistenceMapper {

    /** Доменний обов'язок без колекцій учасників і виконань. */
    Chore toDomain(ChoreEntity entity);

    /**
     * Сутність для нового обов'язку. Колекції керуються окремо (каскад і orphanRemoval),
     * тому мапер їх не торкається.
     */
    @Mapping(target = "participants", ignore = true)
    @Mapping(target = "completions", ignore = true)
    ChoreEntity toEntity(Chore chore);

    /** Копіює редаговані поля в наявну керовану сутність, не чіпаючи ідентифікатор і дату створення. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "recurrenceDays", source = "recurrenceDays")
    @Mapping(target = "requiresConfirmation", source = "requiresConfirmation")
    @Mapping(target = "difficulty", source = "difficulty")
    @Mapping(target = "householdId", source = "householdId")
    void copyScalarsInto(Chore source, @MappingTarget ChoreEntity target);

    /** Обов'язок разом з учасниками — для сторінок і списків. */
    default ChoreWithParticipants toDomainWithParticipants(ChoreEntity entity) {
        List<ChoreParticipant> participants = entity.getParticipants().stream()
                .map(this::toDomain)
                .toList();
        return new ChoreWithParticipants(toDomain(entity), participants);
    }

    /** Учасник ротації: ідентифікатор береться зі складеного ключа. */
    default ChoreParticipant toDomain(ChoreParticipantEntity entity) {
        return new ChoreParticipant(
                entity.getId().getChoreId(),
                entity.getId().getUserId(),
                entity.getJoinedAt(),
                entity.isAddedByAdmin());
    }

    /** Сутність учасника; обов'язок передає адаптер як посилання, id складається з ключа. */
    default ChoreParticipantEntity toEntity(ChoreParticipant participant, ChoreEntity chore) {
        return new ChoreParticipantEntity(
                chore,
                new ChoreParticipantId(participant.choreId(), participant.userId()),
                participant.joinedAt(),
                participant.addedByAdmin());
    }

    /** Факт виконання; обов'язок читається через проксі без ініціалізації. */
    default ChoreCompletion toDomain(ChoreCompletionEntity entity) {
        return new ChoreCompletion(
                entity.getId(),
                entity.getChore().getId(),
                entity.getCompletedByUserId(),
                entity.getCompletedAt(),
                entity.getStatus(),
                entity.getConfirmedByUserId(),
                entity.getConfirmedAt(),
                entity.getCycleNumber(),
                entity.getVersion(),
                entity.getRejectionComment());
    }

    /** Сутність виконання; обов'язок передає адаптер як посилання. */
    default ChoreCompletionEntity toEntity(ChoreCompletion completion, ChoreEntity chore) {
        return new ChoreCompletionEntity(
                completion.id(),
                chore,
                completion.completedByUserId(),
                completion.completedAt(),
                completion.status(),
                completion.confirmedByUserId(),
                completion.confirmedAt(),
                completion.cycleNumber(),
                completion.version(),
                completion.rejectionComment());
    }

    /** Ротація: порядок учасників — впорядкована колекція {@code rotation_order}. */
    default RotationSchedule toDomain(RotationScheduleEntity entity) {
        return new RotationSchedule(
                entity.getChoreId(),
                entity.getBaseOrder(),
                entity.getCurrentIndex(),
                entity.getCurrentCycleNumber(),
                entity.getCycleStartedAt(),
                entity.getVersion());
    }

    /** Сутність ротації для нового розкладу. */
    default RotationScheduleEntity toEntity(RotationSchedule schedule) {
        return new RotationScheduleEntity(
                schedule.choreId(),
                schedule.baseOrder(),
                schedule.currentIndex(),
                schedule.currentCycleNumber(),
                schedule.cycleStartedAt(),
                schedule.version());
    }

    /** Відкладений обмін. */
    default ScheduledSwap toDomain(ScheduledSwapEntity entity) {
        return new ScheduledSwap(
                entity.getId(),
                entity.getChoreId(),
                entity.getFromUserId(),
                entity.getToUserId(),
                entity.getCycleNumber(),
                entity.getCreatedAt());
    }

    /** Сутність відкладеного обміну. */
    default ScheduledSwapEntity toEntity(ScheduledSwap swap) {
        return new ScheduledSwapEntity(
                swap.id(),
                swap.choreId(),
                swap.fromUserId(),
                swap.toUserId(),
                swap.cycleNumber(),
                swap.createdAt());
    }
}
