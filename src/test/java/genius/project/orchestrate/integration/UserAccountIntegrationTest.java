package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.DbFixtures;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє керування обліковим записом: зміну профілю, зміну пароля і видалення (анонімізацію) разом
 * із прибиранням користувача з домів через подію {@code UserDeletionRequested}.
 */
@IntegrationTest
class UserAccountIntegrationTest extends IntegrationTestBase {

    private static final String USERS = "/api/v1/users";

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

    // -------------------------------------------------------------------------
    // профіль
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("користувач змінює власний профіль; email нормалізується")
    void updateOwnProfile() throws Exception {
        call(put(USERS + "/{id}", alice), aliceToken, """
                {"displayName":"  Аліса  ","email":"Alice.New@Example.COM"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Аліса"))
                .andExpect(jsonPath("$.email").value("alice.new@example.com"));
    }

    @Test
    @DisplayName("адміністратор змінює чужий профіль, звичайний користувач — ні")
    void updateOthersProfile() throws Exception {
        call(put(USERS + "/{id}", bob), aliceToken, """
                {"displayName":"Боб","email":"bob@example.com"}
                """).andExpect(status().isForbidden());

        db.role(alice, "ADMIN");
        aliceToken = login("alice@example.com");

        call(put(USERS + "/{id}", bob), aliceToken, """
                {"displayName":"Боб","email":"bob.new@example.com"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("bob.new@example.com"));
    }

    @Test
    @DisplayName("email іншого користувача відхиляється")
    void updateToTakenEmail() throws Exception {
        call(put(USERS + "/{id}", alice), aliceToken, """
                {"displayName":"Аліса","email":"bob@example.com"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_TAKEN"));
    }

    @Test
    @DisplayName("некоректний профіль відхиляється валідацією")
    void updateInvalid() throws Exception {
        call(put(USERS + "/{id}", alice), aliceToken, """
                {"displayName":"   ","email":"not-an-email"}
                """).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("після зміни email вхід за старим email відхиляється, а за новим — працює")
    void emailChange_LoginOnlyWithNewEmail() throws Exception {
        call(put(USERS + "/{id}", alice), aliceToken, """
                {"displayName":"Аліса","email":"alice.new@example.com"}
                """).andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/login").contentType(APPLICATION_JSON).content("""
                        {"username":"alice@example.com","password":"%s"}
                        """.formatted(DbFixtures.PASSWORD)))
                .andExpect(status().isUnauthorized());

        String newToken = login("alice.new@example.com");
        call(get(USERS + "/{id}", alice), newToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice.new@example.com"));
    }

    // -------------------------------------------------------------------------
    // пароль
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("зміна пароля: успіх, старий пароль більше не діє")
    void changePassword() throws Exception {
        call(post(USERS + "/{id}/password", alice), aliceToken, """
                {"oldPassword":"%s","newPassword":"brand-new-password-1"}
                """.formatted(DbFixtures.PASSWORD)).andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/auth/login").contentType(APPLICATION_JSON).content("""
                        {"username":"alice@example.com","password":"%s"}
                        """.formatted(DbFixtures.PASSWORD)))
                .andExpect(status().isUnauthorized());
        login("alice@example.com", "brand-new-password-1");
    }

    @Test
    @DisplayName("невірний старий пароль дає INVALID_OLD_PASSWORD")
    void changePassword_WrongOld() throws Exception {
        call(post(USERS + "/{id}/password", alice), aliceToken, """
                {"oldPassword":"wrong-password","newPassword":"brand-new-password-1"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_OLD_PASSWORD"));
    }

    @Test
    @DisplayName("чужий пароль не змінює ні користувач, ні адміністратор")
    void changePassword_OtherUserForbidden() throws Exception {
        call(post(USERS + "/{id}/password", bob), aliceToken, """
                {"oldPassword":"%s","newPassword":"brand-new-password-1"}
                """.formatted(DbFixtures.PASSWORD)).andExpect(status().isForbidden());

        db.role(alice, "ADMIN");
        aliceToken = login("alice@example.com");

        call(post(USERS + "/{id}/password", bob), aliceToken, """
                {"oldPassword":"%s","newPassword":"brand-new-password-1"}
                """.formatted(DbFixtures.PASSWORD)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("слабкий новий пароль відхиляється валідацією")
    void changePassword_Weak() throws Exception {
        call(post(USERS + "/{id}/password", alice), aliceToken, """
                {"oldPassword":"%s","newPassword":"short"}
                """.formatted(DbFixtures.PASSWORD)).andExpect(status().isBadRequest());
    }

    // -------------------------------------------------------------------------
    // видалення
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("видалення користувача без домів анонімізує його і закриває вхід")
    void deleteUserWithoutHouseholds() throws Exception {
        call(delete(USERS + "/{id}", bob), aliceToken).andExpect(status().isForbidden());

        call(delete(USERS + "/{id}", bob), bobToken).andExpect(status().isNoContent());

        assertThat(db.text("select display_name from users where id = cast(? as uuid)", bob))
                .isEqualTo("Видалений користувач");
        assertThat(db.text("select email from users where id = cast(? as uuid)", bob))
                .isEqualTo("deleted-" + bob + "@deleted.invalid");
        assertThat(db.count("users", "id = ? and password_hash is null", bob)).isEqualTo(1);
        assertThat(db.count("users", "id = ? and deleted_at is not null", bob)).isEqualTo(1);

        mvc.perform(post("/api/v1/auth/login").contentType(APPLICATION_JSON).content("""
                        {"username":"bob@example.com","password":"%s"}
                        """.formatted(DbFixtures.PASSWORD)))
                .andExpect(status().isUnauthorized());
        call(delete(USERS + "/{id}", bob), bobToken).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("видалення власника-одинака видаляє дім")
    void deleteUserOnlyMember_DeletesHousehold() throws Exception {
        UUID household = db.household(alice);
        bobToken = login("bob@example.com");

        call(delete(USERS + "/{id}", alice), aliceToken).andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isZero();
        assertThat(db.count("memberships", "household_id = ?", household)).isZero();
    }

    @Test
    @DisplayName("видалення учасника дому прибирає його з ротації та закриває його запити на обмін")
    void deleteUserMember_CleansParticipation() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        UUID chore = db.chore(household, "Сміття", false);
        bobToken = login("bob@example.com");
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), bobToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        UUID carol = db.user("carol@example.com");
        db.member(household, carol, MembershipPermission.CONFIRM_COMPLETIONS);
        String carolToken = login("carol@example.com");
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), carolToken)
                .andExpect(status().isCreated());

        String pendingBody = call(post("/api/v1/households/{h}/chores/{c}/swap-requests", household, chore), bobToken, """
                {"receiverUserId":"%s","swapType":"PERMANENT"}
                """.formatted(carol))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String pending = JsonPath.read(pendingBody, "$.id");

        call(delete(USERS + "/{id}", bob), bobToken).andExpect(status().isNoContent());

        assertThat(db.count("memberships", "household_id = ? and user_id = ?", household, bob)).isZero();
        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.count("rotation_order", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.text("select status from swap_requests where id = cast(? as uuid)", pending))
                .isEqualTo("REJECTED");
        assertThat(db.count("households", "id = ?", household)).isEqualTo(1);
    }

    @Test
    @DisplayName("власника дому з іншими учасниками видалити не можна, і нічого не змінюється")
    void deleteUserOwnerWithOthers_Rejected() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        UUID second = db.household(alice);

        call(delete(USERS + "/{id}", alice), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWNER_MUST_TRANSFER_OWNERSHIP"));

        assertThat(db.count("households", "id = ?", household)).isEqualTo(1);
        assertThat(db.count("households", "id = ?", second)).isEqualTo(1);
        assertThat(db.count("memberships", "household_id = ? and user_id = ?", household, alice)).isEqualTo(1);
        assertThat(db.text("select display_name from users where id = cast(? as uuid)", alice)).isEqualTo("User alice@example.com");
    }

    @Test
    @DisplayName("адміністратор видаляє користувача; повторне видалення — 404")
    void deleteUserByAdmin_ThenSecondDeleteNotFound() throws Exception {
        db.role(alice, "ADMIN");
        aliceToken = login("alice@example.com");

        call(delete(USERS + "/{id}", bob), aliceToken).andExpect(status().isNoContent());

        call(delete(USERS + "/{id}", bob), aliceToken).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("після видалення getUser показує анонімізовані дані, listUsers його не містить")
    void deletedUser_AnonymizedInReads() throws Exception {
        call(delete(USERS + "/{id}", bob), bobToken).andExpect(status().isNoContent());
        db.role(alice, "ADMIN");
        aliceToken = login("alice@example.com");

        call(get(USERS + "/{id}", bob), aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Видалений користувач"))
                .andExpect(jsonPath("$.email").value("deleted-" + bob + "@deleted.invalid"));

        String list = call(get(USERS), aliceToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain(bob.toString());
        assertThat(list).contains(alice.toString());
    }

    @Test
    @DisplayName("історія виконань видаленого користувача лишається читабельною")
    void deletedUser_HistoryResolves() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        UUID chore = db.chore(household, "Сміття", true);
        bobToken = login("bob@example.com");
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), bobToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        String completionBody = call(post("/api/v1/households/{h}/chores/{c}/completions", household, chore), bobToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completion = JsonPath.read(completionBody, "$.id");

        call(delete(USERS + "/{id}", bob), bobToken).andExpect(status().isNoContent());

        call(get("/api/v1/households/{h}/chores/{c}/completions/{id}", household, chore, completion), aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedBy.id").value(bob.toString()))
                .andExpect(jsonPath("$.completedBy.displayName").value("Видалений користувач"));
    }
}