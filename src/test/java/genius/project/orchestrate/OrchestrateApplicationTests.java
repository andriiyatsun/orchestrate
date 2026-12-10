package genius.project.orchestrate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;


import genius.project.orchestrate.support.IntegrationTest;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє, що контекст застосунку піднімається на PostgreSQL 17 (Testcontainers) без помилок.
 */
@IntegrationTest
class OrchestrateApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
        assertThat(context).isNotNull();
        assertThat(context.getBeanDefinitionCount()).isPositive();
    }

}
