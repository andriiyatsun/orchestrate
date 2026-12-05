package genius.project.orchestrate.integration;

import genius.project.orchestrate.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє, що застосунок працює саме з PostgreSQL 17 і що Flyway застосував усі наявні
 * версійні міграції. Кількість успішних записів у {@code flyway_schema_history} порівнюється
 * з кількістю ресурсів {@code classpath:db/migration/V*.sql}, тому тест не треба правити
 * після кожної нової міграції.
 */
@SuppressWarnings({"SqlResolve", "SqlNoDataSourceInspection"})
@IntegrationTest
class PostgresMigrationIntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("тести працюють із справжнім PostgreSQL 17")
    void usesRealPostgres() {
        String version = jdbc.sql("select version()").query(String.class).single();

        assertThat(version).startsWith("PostgreSQL 17");
    }

    @Test
    @DisplayName("усі версійні міграції Flyway успішно застосовані до PostgreSQL")
    void flywayMigrationsApplied() throws IOException {
        Long applied = jdbc.sql("select count(*) from flyway_schema_history where success")
                .query(Long.class).single();

        assertThat(applied).isEqualTo(numberOfVersionedMigrationResources());
    }

    private int numberOfVersionedMigrationResources() throws IOException {
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/V*.sql");
        return resources.length;
    }
}
