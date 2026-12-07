package genius.project.orchestrate.support;

import genius.project.orchestrate.TestcontainersConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

/**
 * Інтеграційний тест: піднімає повний Spring-контекст зі справжнім PostgreSQL у Testcontainers.
 * <p>Категорія позначена тегом {@code integration}, тому її можна запускати окремо задачею
 * {@code ./gradlew integrationTest}. Після кожного тесту база скидається скриптом {@code reset-data.sql}.
 * <p>Docker для таких тестів потрібен; юніт-тести без контексту його не потребують.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestPasswordEncoderConfiguration.class})
@Sql(scripts = "/sql/reset-data.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
        config = @SqlConfig(encoding = "UTF-8"))
public @interface IntegrationTest {
}