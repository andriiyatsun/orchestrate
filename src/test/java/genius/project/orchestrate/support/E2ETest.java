package genius.project.orchestrate.support;

import genius.project.orchestrate.TestcontainersConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

/**
 * Наскрізний тест: справжній браузер (Playwright) проти запущеного застосунку й справжній PostgreSQL.
 * <p>Категорія позначена тегом {@code e2e}, тому її можна запускати окремо задачею
 * {@code ./gradlew e2eTest}. Перед кожним тестом база скидається скриптом {@code reset-data.sql}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({TestcontainersConfiguration.class, TestPasswordEncoderConfiguration.class})
@Sql(scripts = "/sql/reset-data.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
        config = @SqlConfig(encoding = "UTF-8"))
public @interface E2ETest {
}