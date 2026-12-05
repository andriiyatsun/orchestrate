package genius.project.orchestrate;

import genius.project.orchestrate.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Перевіряє, що контекст застосунку піднімається на PostgreSQL 17 (Testcontainers) без помилок.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OrchestrateApplicationTests {

    @Test
    void contextLoads() {
    }

}
