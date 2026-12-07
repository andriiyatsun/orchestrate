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
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє міграцію {@code V9__swap_requests_created_at_timestamptz.sql} на окремому контейнері:
 * значення, записане до міграції, позначає той самий момент часу в UTC і після неї, навіть коли
 * часова зона сесії не UTC.
 */
@Tag("integration")
class SwapRequestCreatedAtMigrationTest {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17-alpine");

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID CHORE_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

    /** Момент, записаний до міграції без часової зони; після неї має означати 12:00 UTC. */
    private static final Instant EXPECTED = Instant.parse("2026-01-01T12:00:00Z");

    @BeforeAll
    static void startContainer() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopContainer() {
        POSTGRES.stop();
    }

    @Test
    @DisplayName("значення до V9 позначає той самий момент UTC і після міграції")
    void localValueBecomesUtcInstant() throws Exception {
        migrateTo("8");
        insertRequestBeforeMigration();
        migrateTo(null);

        try (Connection connection = connect()) {
            // Сесія не в UTC: результат не має від неї залежати.
            connection.createStatement().execute("SET TIME ZONE 'Europe/Kyiv'");

            try (ResultSet row = connection.createStatement().executeQuery(
                    "select created_at from swap_requests where id = '" + REQUEST_ID + "'")) {
                assertThat(row.next()).isTrue();
                assertThat(row.getObject(1, OffsetDateTime.class).toInstant()).isEqualTo(EXPECTED);
            }

            try (ResultSet column = connection.createStatement().executeQuery(
                    "select data_type from information_schema.columns "
                            + "where table_name = 'swap_requests' and column_name = 'created_at'")) {
                assertThat(column.next()).isTrue();
                assertThat(column.getString(1)).isEqualTo("timestamp with time zone");
            }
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

    private void insertRequestBeforeMigration() throws Exception {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("insert into users (id, display_name, email, created_at) values "
                    + "('" + USER_ID + "', 'Initiator', 'initiator@example.com', current_timestamp), "
                    + "('" + OTHER_USER_ID + "', 'Receiver', 'receiver@example.com', current_timestamp)");
            statement.execute("insert into households (id, name, owner_id, created_at) values "
                    + "('" + HOUSEHOLD_ID + "', 'Seed', '" + USER_ID + "', current_timestamp)");
            statement.execute("insert into chores (id, household_id, name, description, recurrence_days, "
                    + "requires_confirmation, created_at) values "
                    + "('" + CHORE_ID + "', '" + HOUSEHOLD_ID + "', 'Seed chore', null, 7, true, current_timestamp)");
            // Локальне значення без зони — саме такий вигляд мали дані до V9.
            statement.execute("insert into swap_requests (id, chore_id, initiator_user_id, receiver_user_id, "
                    + "status, swap_type, cycle_number, created_at) values "
                    + "('" + REQUEST_ID + "', '" + CHORE_ID + "', '" + USER_ID + "', '" + OTHER_USER_ID + "', "
                    + "'PENDING', 'PERMANENT', null, TIMESTAMP '2026-01-01 12:00:00')");
        }
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
