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
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Перевіряє міграцію {@code V11__assign_participants_permission.sql} на окремому контейнері:
 * членство з {@code MANAGE_CHORES} отримує нове право {@code ASSIGN_PARTICIPANTS}, членство без нього —
 * ні, а CHECK приймає нове значення і далі відхиляє невідоме.
 */
@Tag("integration")
class AssignParticipantsMigrationTest {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17-alpine");

    private static final UUID HOUSEHOLD = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID ADMIN_MEMBER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID PLAIN_MEMBER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

    @BeforeAll
    static void startContainer() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopContainer() {
        POSTGRES.stop();
    }

    @Test
    @DisplayName("MANAGE_CHORES отримує ASSIGN_PARTICIPANTS; без нього — ні; CHECK приймає нове значення")
    void assignParticipantsInheritedFromManageChores() throws Exception {
        migrateTo("10");
        insertFixture();
        migrateTo(null);

        try (Connection connection = connect()) {
            assertThat(hasPermission(connection, ADMIN_MEMBER, "ASSIGN_PARTICIPANTS")).isTrue();
            assertThat(hasPermission(connection, ADMIN_MEMBER, "MANAGE_CHORES")).isTrue();
            assertThat(hasPermission(connection, PLAIN_MEMBER, "ASSIGN_PARTICIPANTS")).isFalse();
            assertThat(hasPermission(connection, PLAIN_MEMBER, "CONFIRM_COMPLETIONS")).isTrue();

            // Нове значення приймається CHECK-ом.
            try (Statement statement = connection.createStatement()) {
                statement.execute("insert into membership_permissions (household_id, user_id, permission) values "
                        + "('" + HOUSEHOLD + "', '" + PLAIN_MEMBER + "', 'ASSIGN_PARTICIPANTS')");
            }
            assertThat(hasPermission(connection, PLAIN_MEMBER, "ASSIGN_PARTICIPANTS")).isTrue();

            // Невідоме значення так само відхиляється.
            assertThatThrownBy(() -> insertPermission(connection, PLAIN_MEMBER, "SUPER_ADMIN"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("chk_membership_permissions_permission");
        }
    }

    private static void insertPermission(Connection connection, UUID member, String permission) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("insert into membership_permissions (household_id, user_id, permission) values "
                    + "('" + HOUSEHOLD + "', '" + member + "', '" + permission + "')");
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
                    + "('" + ADMIN_MEMBER + "', 'Admin', 'admin@example.com', current_timestamp), "
                    + "('" + PLAIN_MEMBER + "', 'Member', 'member@example.com', current_timestamp)");
            statement.execute("insert into households (id, name, owner_id, created_at) values "
                    + "('" + HOUSEHOLD + "', 'Seed', '" + ADMIN_MEMBER + "', current_timestamp)");
            statement.execute("insert into memberships (household_id, user_id, joined_at) values "
                    + "('" + HOUSEHOLD + "', '" + ADMIN_MEMBER + "', current_timestamp), "
                    + "('" + HOUSEHOLD + "', '" + PLAIN_MEMBER + "', current_timestamp)");
            statement.execute("insert into membership_permissions (household_id, user_id, permission) values "
                    + "('" + HOUSEHOLD + "', '" + ADMIN_MEMBER + "', 'MANAGE_CHORES'), "
                    + "('" + HOUSEHOLD + "', '" + ADMIN_MEMBER + "', 'INVITE_MEMBERS'), "
                    + "('" + HOUSEHOLD + "', '" + PLAIN_MEMBER + "', 'CONFIRM_COMPLETIONS')");
        }
    }

    private boolean hasPermission(Connection connection, UUID userId, String permission) throws Exception {
        try (ResultSet row = connection.createStatement().executeQuery(
                "select count(*) from membership_permissions where household_id = '" + HOUSEHOLD
                        + "' and user_id = '" + userId + "' and permission = '" + permission + "'")) {
            row.next();
            return row.getLong(1) > 0;
        }
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}