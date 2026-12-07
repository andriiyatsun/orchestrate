package genius.project.orchestrate;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import genius.project.orchestrate.support.IntegrationTest;

/**
 * Перевіряє, що контекст застосунку піднімається на PostgreSQL 17 (Testcontainers) без помилок.
 */
@IntegrationTest
class OrchestrateApplicationTests {

    @Test
    void contextLoads() {
    }

}
