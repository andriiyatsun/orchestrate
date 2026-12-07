package genius.project.orchestrate.integration;

import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє доступ до REST і веб-ендпоінтів через справжній ланцюг Spring Security.
 * <p>Очікування беруться з правил: REST без автентифікації — 401, веб-сторінка — редірект на
 * {@code /login}, автентифікований користувач без членства в домі — 403.
 */
@IntegrationTest
class AccessControlIntegrationTest extends IntegrationTestBase {

    private UUID household;
    private UUID member;
    private String memberToken;

    @BeforeEach
    void setUp() throws Exception {
        UUID owner = db.user("owner@example.com");
        household = db.household(owner);
        member = db.user("member@example.com");
        db.member(household, member);
        memberToken = login("member@example.com");
    }

    @ParameterizedTest(name = "REST без токена: {0} → 401")
    @ValueSource(strings = {"/api/v1/households", "/api/v1/users", "/api/v1/chores/%s/assignment"})
    @DisplayName("REST-ендпоінти без автентифікації відповідають 401")
    void restEndpoints_WithoutToken_Return401(String path) throws Exception {
        mvc.perform(get(path.formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "веб-сторінка без сесії: {0} → редірект на /login")
    @ValueSource(strings = {"/households", "/households/%s/board", "/households/%s/chores/new"})
    @DisplayName("Веб-сторінки без сесії перенаправляють на сторінку входу")
    void webPages_WithoutSession_RedirectToLogin(String path) throws Exception {
        mvc.perform(get(path.formatted(household)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("Користувач без членства в домі отримує 403 на даних дому")
    void nonMember_ReadsHousehold_Returns403() throws Exception {
        UUID stranger = db.user("stranger@example.com");
        String strangerToken = login("stranger@example.com");
        UUID strangerHousehold = db.household(stranger);

        call(get("/api/v1/households/{id}", household), strangerToken)
                .andExpect(status().isForbidden());
        call(get("/api/v1/households/{id}/members", household), strangerToken)
                .andExpect(status().isForbidden());
        call(get("/api/v1/households/{id}/statistics", household)
                .param("from", "2026-01-01T00:00:00Z")
                .param("to", "2026-02-01T00:00:00Z"), strangerToken)
                .andExpect(status().isForbidden());
        // Власний дім доступний: 403 вище — саме через членство, а не через токен.
        call(get("/api/v1/households/{id}", strangerHousehold), strangerToken)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Учасник без MANAGE_MEMBERS може вийти з дому сам")
    void memberWithoutManageMembers_LeavesOwnHousehold() throws Exception {
        call(delete("/api/v1/households/{h}/members/{u}", household, member), memberToken)
                .andExpect(status().isNoContent());
    }
}