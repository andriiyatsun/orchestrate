package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.internal.InvitationCodeGenerator;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що збій генерації коду запрошення відкочує створення дому: дім без коду не потрібен.
 */
@IntegrationTest
class HouseholdCreationCodeFailureIntegrationTest extends IntegrationTestBase {

    @MockitoBean
    private InvitationCodeGenerator codeGenerator;

    @Test
    @DisplayName("помилка генерації коду відкочує створення дому")
    void codeGenerationFailure_RollsBackHousehold() throws Exception {
        db.user("alice@example.com");
        String token = login("alice@example.com");
        when(codeGenerator.generate()).thenThrow(new IllegalStateException("code generation failed"));

        call(post("/api/v1/households"), token, """
                {"name":"Дім без коду"}
                """).andExpect(status().isInternalServerError());

        assertThat(db.count("households", "name = ?", "Дім без коду")).isZero();
        assertThat(db.count("memberships")).isZero();
    }
}