package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє правила домогосподарства: код запрошення створюється разом із домом, дім можна
 * перейменувати, власник виходить із видаленням дому, а ручне додавання до групи виконання потребує
 * окремого права {@code ASSIGN_PARTICIPANTS}.
 */
@IntegrationTest
class HouseholdRulesIntegrationTest extends IntegrationTestBase {

    private UUID alice;
    private UUID bob;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
    }

    @Test
    @DisplayName("створення дому повертає код запрошення, яким можна приєднатися")
    void createHousehold_ReturnsUsableInviteCode() throws Exception {
        String body = call(post("/api/v1/households"), aliceToken, """
                {"name":"Квартира"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inviteCode").isNotEmpty())
                .andExpect(jsonPath("$.inviteCodeExpiresAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.inviteCode");

        call(post("/api/v1/households/join"), bobToken, """
                {"code":"%s"}
                """.formatted(code)).andExpect(status().isCreated());

        assertThat(db.count("memberships", "user_id = ?", bob)).isEqualTo(1);
    }

    @Test
    @DisplayName("власник перейменовує дім, не-власник — ні; некоректна назва відхиляється")
    void rename_rules() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");

        call(put("/api/v1/households/{id}", household), bobToken, """
                {"name":"Чужий дім"}
                """).andExpect(status().isForbidden());

        call(put("/api/v1/households/{id}", household), aliceToken, """
                {"name":"  Нова назва  "}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Нова назва"));

        call(put("/api/v1/households/{id}", household), aliceToken, """
                {"name":"   "}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(db.text("select name from households where id = cast(? as uuid)", household))
                .isEqualTo("Нова назва");
    }

    @Test
    @DisplayName("власник із іншими учасниками без deleteHousehold отримує 409, з прапорцем — видаляє дім")
    void ownerLeaving_rules() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        aliceToken = login("alice@example.com");

        call(delete("/api/v1/households/{h}/members/{u}", household, alice), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWNER_MUST_TRANSFER_OWNERSHIP"));
        assertThat(db.count("households", "id = ?", household)).isEqualTo(1);

        call(delete("/api/v1/households/{h}/members/{u}?deleteHousehold=true", household, alice), aliceToken)
                .andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isZero();
        assertThat(db.count("memberships", "household_id = ?", household)).isZero();
    }

    @Test
    @DisplayName("власник-одинак виходить без прапорця і дім зникає")
    void ownerAlone_LeavesAndDeletesHousehold() throws Exception {
        UUID household = db.household(alice);
        aliceToken = login("alice@example.com");

        call(delete("/api/v1/households/{h}/members/{u}", household, alice), aliceToken)
                .andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isZero();
    }

    @Test
    @DisplayName("не-власник виходить, прапорець ігнорується, дім лишається")
    void nonOwnerLeaving_IgnoresFlag() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        bobToken = login("bob@example.com");

        call(delete("/api/v1/households/{h}/members/{u}?deleteHousehold=true", household, bob), bobToken)
                .andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isEqualTo(1);
        assertThat(db.count("memberships", "household_id = ? and user_id = ?", household, bob)).isZero();
    }

    @Test
    @DisplayName("ручне додавання до групи виконання потребує ASSIGN_PARTICIPANTS, а не MANAGE_CHORES")
    void manualAddParticipant_RequiresAssignParticipants() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.MANAGE_CHORES);
        UUID chore = db.chore(household, "Сміття", false);
        UUID carol = db.user("carol@example.com");
        db.member(household, carol, MembershipPermission.CONFIRM_COMPLETIONS);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");

        // Bob має лише MANAGE_CHORES — цього недостатньо.
        call(put("/api/v1/households/{h}/chores/{c}/participants/{u}", household, chore, carol), bobToken)
                .andExpect(status().isForbidden());
        assertThat(db.count("chore_participants", "chore_id = ?", chore)).isZero();

        // Додаємо ASSIGN_PARTICIPANTS — тепер дія дозволена.
        call(put("/api/v1/households/{h}/members/{u}/permissions", household, bob), aliceToken, """
                {"permissions":["MANAGE_CHORES","ASSIGN_PARTICIPANTS"]}
                """).andExpect(status().isOk());
        bobToken = login("bob@example.com");

        call(put("/api/v1/households/{h}/chores/{c}/participants/{u}", household, chore, carol), bobToken)
                .andExpect(status().isCreated());
        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, carol)).isEqualTo(1);
    }

    @Test
    @DisplayName("власник має всі п'ять прав, новий мешканець — лише CONFIRM_COMPLETIONS")
    void permissionSets() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.defaultForNewMember().toArray(new MembershipPermission[0]));

        assertThat(db.count("membership_permissions", "household_id = ? and user_id = ?", household, alice))
                .isEqualTo(MembershipPermission.values().length);
        assertThat(db.count("membership_permissions",
                "household_id = ? and user_id = ? and permission = 'CONFIRM_COMPLETIONS'", household, bob))
                .isEqualTo(1);
        assertThat(db.count("membership_permissions",
                "household_id = ? and user_id = ? and permission = 'ASSIGN_PARTICIPANTS'", household, bob))
                .isZero();
        assertThat(MembershipPermission.values()).hasSize(5);
    }
}