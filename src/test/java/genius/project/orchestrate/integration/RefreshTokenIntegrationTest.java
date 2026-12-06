package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.support.DbFixtures;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class RefreshTokenIntegrationTest extends IntegrationTestBase {

    private static final String EMAIL = "refresh@example.com";

    private UUID user;

    @BeforeEach
    void setUp() {
        user = db.user(EMAIL);
    }

    @Test
    @DisplayName("вхід видає refresh-токен, у БД зберігається лише його хеш")
    void login_IssuesRefreshTokenAndStoresHash() throws Exception {
        String refreshToken = JsonPath.read(loginBody(), "$.refreshToken");

        assertThat(db.count("refresh_tokens", "user_id = ? and revoked_at is null", user)).isEqualTo(1);
        assertThat(db.count("refresh_tokens", "token_hash = ?", refreshToken)).isZero();
    }

    @Test
    @DisplayName("оновлення видає нову пару, а новий токен доступу містить дім, створений після входу")
    void refresh_RotatesAndCarriesNewHousehold() throws Exception {
        String refreshToken = JsonPath.read(loginBody(), "$.refreshToken");
        UUID household = db.household(user);

        String body = refresh(refreshToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String newRefreshToken = JsonPath.read(body, "$.refreshToken");
        assertThat(newRefreshToken).isNotEqualTo(refreshToken);
        String accessToken = "Bearer " + JsonPath.<String>read(body, "$.accessToken");
        call(get("/api/v1/households/{id}", household), accessToken).andExpect(status().isOk());
        assertThat(db.count("refresh_tokens", "user_id = ? and revoked_at is null", user)).isEqualTo(1);
    }

    @Test
    @DisplayName("повторне використання старого токена відкликає й новий")
    void reuse_RevokesWholeFamily() throws Exception {
        String first = JsonPath.read(loginBody(), "$.refreshToken");
        String second = JsonPath.read(refresh(first).andReturn().getResponse().getContentAsString(), "$.refreshToken");

        refresh(first)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        refresh(second).andExpect(status().isUnauthorized());
        assertThat(db.count("refresh_tokens", "user_id = ? and revoked_at is null", user)).isZero();
    }

    @Test
    @DisplayName("після виходу refresh-токен більше не діє")
    void logout_RevokesToken() throws Exception {
        String refreshToken = JsonPath.read(loginBody(), "$.refreshToken");

        call(post("/api/v1/auth/logout"), null, """
                {"refreshToken":"%s"}
                """.formatted(refreshToken))
                .andExpect(status().isNoContent());

        refresh(refreshToken).andExpect(status().isUnauthorized());
    }

    private String loginBody() throws Exception {
        return call(post("/api/v1/auth/login"), null, """
                {"username":"%s","password":"%s"}
                """.formatted(EMAIL, DbFixtures.PASSWORD))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private org.springframework.test.web.servlet.ResultActions refresh(String refreshToken) throws Exception {
        return call(post("/api/v1/auth/refresh"), null, """
                {"refreshToken":"%s"}
                """.formatted(refreshToken));
    }
}
