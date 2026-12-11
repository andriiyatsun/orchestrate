package genius.project.orchestrate.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

@Component
@Profile("dev")
class DemoHouseholdSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoHouseholdSeeder.class);

    static final UUID HOUSEHOLD_ID = UUID.fromString("de000000-0000-0000-0000-000000000001");
    static final String HOUSEHOLD_NAME = "Велика квартира (демо)";
    static final int HISTORY_DAYS = 180;

    record DemoUser(UUID id, String displayName, String email, Set<String> permissions) {
    }

    record DemoChore(String name, String description, int recurrenceDays, boolean requiresConfirmation,
                     String difficulty, List<Integer> participants, Integer currentResponsible, boolean pendingNow) {
    }

    private static final String CONFIRM_COMPLETIONS = "CONFIRM_COMPLETIONS";
    private static final String MEDIUM = "MEDIUM";

    private static final Set<String> ALL_PERMISSIONS = Set.of("MANAGE_CHORES", CONFIRM_COMPLETIONS,
            "ASSIGN_PARTICIPANTS", "INVITE_MEMBERS", "MANAGE_MEMBERS");

    static final List<DemoUser> USERS = List.of(
            user(1, "Олена Коваль", "demo.olena@orchestrate.test", ALL_PERMISSIONS),
            user(2, "Андрій Мельник", "demo.andrii@orchestrate.test",
                    Set.of("MANAGE_CHORES", CONFIRM_COMPLETIONS, "ASSIGN_PARTICIPANTS")),
            user(3, "Ірина Шевчук", "demo.iryna@orchestrate.test", Set.of(CONFIRM_COMPLETIONS)),
            user(4, "Тарас Бондаренко", "demo.taras@orchestrate.test", Set.of()),
            user(5, "Марія Ткаченко", "demo.mariia@orchestrate.test", Set.of("INVITE_MEMBERS")),
            user(6, "Богдан Кравчук", "demo.bohdan@orchestrate.test", Set.of()),
            user(7, "Софія Олійник", "demo.sofiia@orchestrate.test", Set.of()),
            user(8, "Дмитро Лисенко", "demo.dmytro@orchestrate.test", Set.of()));

    static final List<DemoChore> CHORES = List.of(
            new DemoChore("Помити посуд", "Посуд після вечері, протерти стільницю й мийку", 1, false, "EASY",
                    List.of(0, 1, 2, 3, 4, 5, 6, 7), null, false),
            new DemoChore("Винести сміття", "Сортоване сміття — у відповідні контейнери біля під’їзду", 2, false,
                    "EASY", List.of(0, 3, 5, 7), 0, false),
            new DemoChore("Прибрати ванну кімнату", "Раковина, ванна, дзеркало, підлога", 7, true, "HARD",
                    List.of(0, 1, 2, 4), 0, true),
            new DemoChore("Пропилососити вітальню", "Килим, диван і під столом", 4, true, MEDIUM,
                    List.of(1, 3, 4, 6), 3, true),
            new DemoChore("Помити підлогу на кухні", "Мокре прибирання з засобом", 5, true, MEDIUM,
                    List.of(0, 2, 5, 6), 2, false),
            new DemoChore("Купити продукти", "За спільним списком у нотатках", 3, false, MEDIUM,
                    List.of(1, 2, 3, 4, 5), null, false),
            new DemoChore("Полити рослини", "Монстера і фікус — помірно, кактуси — раз на місяць", 3, false,
                    "EASY", List.of(4, 6, 7), null, false),
            new DemoChore("Помити холодильник", "Викинути прострочене, вимити полиці", 30, true, "HARD",
                    List.of(0, 1, 3, 5), 1, false),
            new DemoChore("Прибрати коридор", "Взуття на полицю, протерти підлогу", 7, false, "EASY",
                    List.of(2, 3, 6, 7), 3, false),
            new DemoChore("Помити вікна", "Зсередини і зовні, разом з підвіконнями", 45, true, "HARD",
                    List.of(0, 1, 4), 0, false),
            new DemoChore("Розібрати пральню", "Розвішати й скласти чисту білизну", 2, false, MEDIUM,
                    List.of(0, 2, 4, 6), null, false),
            new DemoChore("Почистити плиту", "Конфорки, ручки й витяжка", 10, true, MEDIUM,
                    List.of(1, 5, 6, 7), 5, true));

    private static final List<String> REJECTION_COMMENTS = List.of(
            "Лишилися плями на дзеркалі, перероби, будь ласка",
            "Під диваном не пропилососено",
            "Забули протерти полиці всередині",
            "Підлога ще липка біля плити",
            "Не винесено скло — переробіть, будь ласка");

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String password;

    DemoHouseholdSeeder(JdbcTemplate jdbc,
                        TransactionTemplate transactionTemplate,
                        PasswordEncoder passwordEncoder,
                        Clock clock,
                        @Value("${orchestrate.demo-seed.password:Demo-pass-2026!}") String password) {
        this.jdbc = jdbc;
        this.transactionTemplate = transactionTemplate;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
    }

    boolean seed() {
        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM households WHERE id = ?", Integer.class,
                HOUSEHOLD_ID);
        if (existing != null && existing > 0) {
            log.debug("Demo household already exists: householdId={}", HOUSEHOLD_ID);
            return false;
        }
        String passwordHash = passwordEncoder.encode(password);
        Integer completions = transactionTemplate.execute(status -> insertAll(passwordHash));
        log.info("Demo household created: householdId={}, members={}, chores={}, completions={}",
                HOUSEHOLD_ID, USERS.size(), CHORES.size(), completions);
        return true;
    }

    private int insertAll(String passwordHash) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant start = now.minus(HISTORY_DAYS, ChronoUnit.DAYS);
        Random random = new Random(20261210L);

        for (DemoUser user : USERS) {
            if (count("SELECT COUNT(*) FROM users WHERE email = ?", user.email()) == 0) {
                jdbc.update("INSERT INTO users (id, display_name, email, created_at, password_hash, enabled, role) "
                                + "VALUES (?, ?, ?, ?, ?, TRUE, 'USER')",
                        user.id(), user.displayName(), user.email(), ts(start.minus(5, ChronoUnit.DAYS)), passwordHash);
            }
        }
        DemoUser owner = USERS.getFirst();
        jdbc.update("INSERT INTO households (id, name, owner_id, created_at) VALUES (?, ?, ?, ?)",
                HOUSEHOLD_ID, HOUSEHOLD_NAME, owner.id(), ts(start.minus(3, ChronoUnit.DAYS)));
        for (DemoUser user : USERS) {
            jdbc.update("INSERT INTO memberships (household_id, user_id, joined_at) VALUES (?, ?, ?)",
                    HOUSEHOLD_ID, user.id(), ts(start.minus(2, ChronoUnit.DAYS)));
            for (String permission : user.permissions()) {
                jdbc.update("INSERT INTO membership_permissions (household_id, user_id, permission) VALUES (?, ?, ?)",
                        HOUSEHOLD_ID, user.id(), permission);
            }
        }

        int completions = 0;
        for (DemoChore chore : CHORES) {
            completions += insertChore(chore, start, now, random);
        }
        insertProposals(now);
        return completions;
    }

    private int insertChore(DemoChore chore, Instant start, Instant now, Random random) {
        UUID choreId = UUID.randomUUID();
        jdbc.update("INSERT INTO chores (id, household_id, name, description, recurrence_days, requires_confirmation, "
                        + "difficulty, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                choreId, HOUSEHOLD_ID, chore.name(), chore.description(), chore.recurrenceDays(),
                chore.requiresConfirmation(), chore.difficulty(), ts(start.minus(1, ChronoUnit.DAYS)));
        for (Integer index : chore.participants()) {
            jdbc.update("INSERT INTO chore_participants (chore_id, user_id, joined_at, added_by_admin) VALUES (?, ?, ?, ?)",
                    choreId, USERS.get(index).id(), ts(start.minus(1, ChronoUnit.DAYS)), random.nextInt(4) == 0);
        }

        List<Instant> completedAt = new ArrayList<>();
        Instant cycleStart = start.plus(random.nextInt(Math.max(1, chore.recurrenceDays())) * 6L, ChronoUnit.HOURS);
        while (true) {
            double lateness = 0.6 + random.nextDouble() * 0.7;
            Instant done = cycleStart.plus(Duration.ofMinutes((long) (chore.recurrenceDays() * 1440 * lateness)));
            if (!done.isBefore(now.minus(2, ChronoUnit.HOURS))) {
                break;
            }
            completedAt.add(done);
            cycleStart = done;
        }

        List<UUID> order = new ArrayList<>(chore.participants().stream().map(index -> USERS.get(index).id()).toList());
        Collections.shuffle(order, random);
        int cycles = completedAt.size();
        int currentIndex = cycles % order.size();
        if (chore.currentResponsible() != null) {
            UUID target = USERS.get(chore.currentResponsible()).id();
            Collections.rotate(order, currentIndex - order.indexOf(target));
        }

        List<UUID> confirmers = USERS.stream()
                .filter(user -> user.permissions().contains(CONFIRM_COMPLETIONS))
                .map(DemoUser::id)
                .toList();
        int inserted = 0;
        for (int cycle = 0; cycle < cycles; cycle++) {
            UUID executor = order.get(cycle % order.size());
            Instant done = completedAt.get(cycle);
            if (!chore.requiresConfirmation()) {
                insertCompletion(choreId, executor, done, "NOT_REQUIRED", null, null, cycle, null);
                inserted++;
                continue;
            }
            UUID confirmer = pickOther(confirmers, executor, random);
            if (random.nextInt(100) < 9) {
                String comment = REJECTION_COMMENTS.get(random.nextInt(REJECTION_COMMENTS.size()));
                Instant firstAttempt = done.minus(Duration.ofMinutes(Math.max(180, chore.recurrenceDays() * 360L)));
                Instant rejectedAt = firstAttempt.plus(2, ChronoUnit.HOURS);
                insertCompletion(choreId, executor, firstAttempt, "REJECTED", confirmer, rejectedAt, cycle, comment);
                insertNotification(executor, chore.name(), choreId, confirmer, comment, rejectedAt, now);
                inserted++;
            }
            insertCompletion(choreId, executor, done, "CONFIRMED", confirmer,
                    done.plus(1 + random.nextInt(10), ChronoUnit.HOURS), cycle, null);
            inserted++;
        }

        Instant lastCycleStart = cycles == 0 ? start : completedAt.getLast();
        jdbc.update("INSERT INTO rotation_schedules (chore_id, current_index, current_cycle_number, cycle_started_at, "
                + "version) VALUES (?, ?, ?, ?, 0)", choreId, currentIndex, cycles, ts(lastCycleStart));
        for (int position = 0; position < order.size(); position++) {
            jdbc.update("INSERT INTO rotation_order (chore_id, position, user_id) VALUES (?, ?, ?)",
                    choreId, position, order.get(position));
        }
        if (chore.pendingNow() && chore.requiresConfirmation()) {
            insertCompletion(choreId, order.get(currentIndex), now.minus(5, ChronoUnit.HOURS), "PENDING", null, null,
                    cycles, null);
            inserted++;
        }
        return inserted;
    }

    private void insertCompletion(UUID choreId, UUID executor, Instant completedAt, String status, UUID confirmer,
                                  Instant confirmedAt, int cycle, String rejectionComment) {
        jdbc.update("INSERT INTO chore_completions (id, chore_id, completed_by_user_id, completed_at, status, "
                        + "confirmed_by_user_id, confirmed_at, cycle_number, version, rejection_comment) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
                UUID.randomUUID(), choreId, executor, ts(completedAt), status, confirmer,
                confirmedAt == null ? null : ts(confirmedAt), cycle, rejectionComment);
    }

    private void insertNotification(UUID executor, String choreName, UUID choreId, UUID reviewer, String comment,
                                    Instant at, Instant now) {
        String reviewerName = USERS.stream().filter(user -> user.id().equals(reviewer)).findFirst()
                .map(DemoUser::displayName).orElse("Перевіряючий");
        Instant readAt = at.isBefore(now.minus(3, ChronoUnit.DAYS)) ? at.plus(2, ChronoUnit.HOURS) : null;
        jdbc.update("INSERT INTO user_notifications (id, user_id, household_id, type, title, message, link, created_at, "
                        + "read_at) VALUES (?, ?, ?, 'COMPLETION_REJECTED', ?, ?, ?, ?, ?)",
                UUID.randomUUID(), executor, HOUSEHOLD_ID, "Потрібно переробити: " + choreName,
                reviewerName + ": «" + comment + "»", "/households/" + HOUSEHOLD_ID + "/chores/" + choreId,
                ts(at), readAt == null ? null : ts(readAt));
    }

    private void insertProposals(Instant now) {
        insertProposal(USERS.get(3), "Розморозити морозилку", "Раз на два місяці, поки лід не наріс", 60, true,
                "HARD", now.minus(1, ChronoUnit.DAYS));
        insertProposal(USERS.get(6), "Протерти пил на полицях", "Книжкові полиці й телевізор", 7, false,
                "EASY", now.minus(5, ChronoUnit.HOURS));
    }

    private void insertProposal(DemoUser author, String name, String description, int recurrenceDays,
                                boolean requiresConfirmation, String difficulty, Instant createdAt) {
        jdbc.update("INSERT INTO chore_proposals (id, household_id, proposed_by_user_id, name, description, "
                        + "recurrence_days, requires_confirmation, difficulty, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?)",
                UUID.randomUUID(), HOUSEHOLD_ID, author.id(), name, description, recurrenceDays,
                requiresConfirmation, difficulty, ts(createdAt));
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private static UUID pickOther(List<UUID> candidates, UUID excluded, Random random) {
        List<UUID> others = candidates.stream().filter(candidate -> !candidate.equals(excluded)).toList();
        return others.get(random.nextInt(others.size()));
    }

    private static DemoUser user(int number, String displayName, String email, Set<String> permissions) {
        return new DemoUser(UUID.fromString("de000000-0000-0000-0000-0000000001%02d".formatted(number)),
                displayName, email, permissions);
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
