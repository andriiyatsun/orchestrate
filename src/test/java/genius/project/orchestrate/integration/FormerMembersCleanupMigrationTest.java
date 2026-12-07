package genius.project.orchestrate.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє міграцію {@code V10__remove_former_members_from_rotations.sql} на окремому контейнері:
 * колишній учасник дому зникає з ротації, позиції перенумеровуються, відповідальний зберігається,
 * а відкладені обміни й незавершені запити колишнього учасника прибираються.
 */
@Tag("integration")
class FormerMembersCleanupMigrationTest {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17-alpine");

    private static final UUID HOUSEHOLD = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID MEMBER_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID FORMER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID MEMBER_C = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

    private static final UUID CHORE_RESPONSIBLE_KEPT = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID CHORE_RESPONSIBLE_REMOVED = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final UUID CHORE_ONLY_FORMER = UUID.fromString("00000000-0000-0000-0000-0000000000c3");

    private static final UUID SWAP_REQUEST = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    private static final UUID SCHEDULED_SWAP = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    @BeforeAll
    static void startContainer() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopContainer() {
        POSTGRES.stop();
    }

    @Test
    @DisplayName("колишній учасник прибирається з ротації, відповідальний зберігається, обміни й запити закриваються")
    void formerMemberIsRemovedFromRotations() throws Exception {
        migrateTo("9");
        insertFixture();
        migrateTo(null);

        try (Connection connection = connect()) {
            // Колишній учасник зник зі складу групи.
            assertThat(count(connection,
                    "select count(*) from chore_participants where user_id = '" + FORMER + "'")).isZero();

            // Позиції перенумеровані 0..1, відносний порядок збережено.
            assertThat(rotationUser(connection, CHORE_RESPONSIBLE_KEPT, 0)).isEqualTo(MEMBER_A);
            assertThat(rotationUser(connection, CHORE_RESPONSIBLE_KEPT, 1)).isEqualTo(MEMBER_C);
            assertThat(rotationUser(connection, CHORE_RESPONSIBLE_REMOVED, 0)).isEqualTo(MEMBER_A);
            assertThat(rotationUser(connection, CHORE_RESPONSIBLE_REMOVED, 1)).isEqualTo(MEMBER_C);
            assertThat(count(connection,
                    "select count(*) from rotation_order where chore_id = '" + CHORE_RESPONSIBLE_KEPT + "'"))
                    .isEqualTo(2);

            // Відповідальний лишився тим самим, якщо він не був колишнім учасником.
            assertThat(rotationIndex(connection, CHORE_RESPONSIBLE_KEPT)).isZero();
            // Колишній був відповідальним — відповідальним став наступний за ним (MEMBER_C) на позиції 1.
            assertThat(rotationIndex(connection, CHORE_RESPONSIBLE_REMOVED)).isEqualTo(1);
            // Коли в ротації був лише колишній учасник — група порожня, індекс 0.
            assertThat(count(connection,
                    "select count(*) from rotation_order where chore_id = '" + CHORE_ONLY_FORMER + "'")).isZero();
            assertThat(rotationIndex(connection, CHORE_ONLY_FORMER)).isZero();

            // Відкладені обміни й незавершені запити колишнього учасника прибрані.
            assertThat(count(connection,
                    "select count(*) from scheduled_swaps where id = '" + SCHEDULED_SWAP + "'")).isZero();
            assertThat(text(connection,
                    "select status from swap_requests where id = '" + SWAP_REQUEST + "'")).isEqualTo("REJECTED");

            // Версії зміненого розкладу й запиту збільшені на одиницю.
            assertThat(version(connection, "rotation_schedules", "chore_id", CHORE_RESPONSIBLE_KEPT))
                    .isEqualTo(1L);
            assertThat(version(connection, "swap_requests", "id", SWAP_REQUEST)).isEqualTo(1L);
            // Номер циклу не змінюється.
            assertThat(text(connection,
                    "select current_cycle_number from rotation_schedules where chore_id = '"
                            + CHORE_RESPONSIBLE_KEPT + "'")).isEqualTo("4");
        }
    }

    private void migrateTo(String version) {
        var configuration = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration");
        if (version != null) {
            configuration = configuration.target(MigrationVersion.fromVersion(version));
        }
        configuration.load().migrate();
    }

    private void insertFixture() throws Exception {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("insert into users (id, display_name, email, created_at) values "
                    + "('" + MEMBER_A + "', 'Member A', 'a@example.com', current_timestamp), "
                    + "('" + FORMER + "', 'Former', 'former@example.com', current_timestamp), "
                    + "('" + MEMBER_C + "', 'Member C', 'c@example.com', current_timestamp)");
            statement.execute("insert into households (id, name, owner_id, created_at) values "
                    + "('" + HOUSEHOLD + "', 'Seed', '" + MEMBER_A + "', current_timestamp)");
            // Колишній учасник членства не має — саме це й означає «колишній».
            statement.execute("insert into memberships (household_id, user_id, joined_at) values "
                    + "('" + HOUSEHOLD + "', '" + MEMBER_A + "', current_timestamp), "
                    + "('" + HOUSEHOLD + "', '" + MEMBER_C + "', current_timestamp)");
            statement.execute("insert into chores (id, household_id, name, description, recurrence_days, "
                    + "requires_confirmation, created_at) values "
                    + "('" + CHORE_RESPONSIBLE_KEPT + "', '" + HOUSEHOLD + "', 'Kept', null, 7, true, current_timestamp), "
                    + "('" + CHORE_RESPONSIBLE_REMOVED + "', '" + HOUSEHOLD + "', 'Removed', null, 7, true, current_timestamp), "
                    + "('" + CHORE_ONLY_FORMER + "', '" + HOUSEHOLD + "', 'Only', null, 7, true, current_timestamp)");
            for (UUID chore : new UUID[]{CHORE_RESPONSIBLE_KEPT, CHORE_RESPONSIBLE_REMOVED, CHORE_ONLY_FORMER}) {
                statement.execute("insert into chore_participants (chore_id, user_id, joined_at) values "
                        + "('" + chore + "', '" + MEMBER_A + "', current_timestamp), "
                        + "('" + chore + "', '" + FORMER + "', current_timestamp), "
                        + "('" + chore + "', '" + MEMBER_C + "', current_timestamp)");
            }
            statement.execute("delete from chore_participants where chore_id = '" + CHORE_ONLY_FORMER + "' "
                    + "and user_id <> '" + FORMER + "'");

            statement.execute("insert into rotation_schedules (chore_id, current_index, current_cycle_number, "
                    + "cycle_started_at) values "
                    + "('" + CHORE_RESPONSIBLE_KEPT + "', 0, 4, current_timestamp), "
                    + "('" + CHORE_RESPONSIBLE_REMOVED + "', 1, 4, current_timestamp), "
                    + "('" + CHORE_ONLY_FORMER + "', 0, 4, current_timestamp)");
            for (UUID chore : new UUID[]{CHORE_RESPONSIBLE_KEPT, CHORE_RESPONSIBLE_REMOVED}) {
                statement.execute("insert into rotation_order (chore_id, position, user_id) values "
                        + "('" + chore + "', 0, '" + MEMBER_A + "'), "
                        + "('" + chore + "', 1, '" + FORMER + "'), "
                        + "('" + chore + "', 2, '" + MEMBER_C + "')");
            }
            statement.execute("insert into rotation_order (chore_id, position, user_id) values "
                    + "('" + CHORE_ONLY_FORMER + "', 0, '" + FORMER + "')");

            statement.execute("insert into scheduled_swaps (id, chore_id, from_user_id, to_user_id, "
                    + "cycle_number, created_at) values ('" + SCHEDULED_SWAP + "', '" + CHORE_RESPONSIBLE_KEPT
                    + "', '" + FORMER + "', '" + MEMBER_C + "', 5, current_timestamp)");
            statement.execute("insert into swap_requests (id, chore_id, initiator_user_id, receiver_user_id, "
                    + "status, swap_type, cycle_number, created_at) values ('" + SWAP_REQUEST + "', '"
                    + CHORE_RESPONSIBLE_KEPT + "', '" + FORMER + "', '" + MEMBER_C
                    + "', 'PENDING', 'PERMANENT', null, current_timestamp)");
        }
    }

    private long count(Connection connection, String sql) throws Exception {
        try (ResultSet row = connection.createStatement().executeQuery(sql)) {
            row.next();
            return row.getLong(1);
        }
    }

    private String text(Connection connection, String sql) throws Exception {
        try (ResultSet row = connection.createStatement().executeQuery(sql)) {
            row.next();
            return row.getString(1);
        }
    }

    private long rotationIndex(Connection connection, UUID choreId) throws Exception {
        return count(connection, "select current_index from rotation_schedules where chore_id = '" + choreId + "'");
    }

    private UUID rotationUser(Connection connection, UUID choreId, int position) throws Exception {
        return UUID.fromString(text(connection, "select user_id from rotation_order where chore_id = '" + choreId
                + "' and position = " + position));
    }

    private long version(Connection connection, String table, String keyColumn, UUID key) throws Exception {
        return count(connection, "select version from " + table + " where " + keyColumn + " = '" + key + "'");
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}