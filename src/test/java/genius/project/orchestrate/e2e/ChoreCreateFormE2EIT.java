package genius.project.orchestrate.e2e;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import genius.project.orchestrate.e2e.pages.ChorePages;
import genius.project.orchestrate.e2e.pages.LoginPage;
import genius.project.orchestrate.support.DbFixtures;
import genius.project.orchestrate.support.E2ETest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє прапорець «потребує підтвердження» у справжній формі створення обов'язку.
 * <p>Форма рендерить {@code <input type="checkbox" id="requiresConfirmation">} без прихованого
 * супутнього поля, а {@code CreateChoreForm.requiresConfirmation} — це {@code Boolean}, який у
 * конструкторі перетворюється на {@code false}, коли параметра немає. Тому знятий прапорець має
 * зберегти {@code requires_confirmation = false}.
 */
@E2ETest
@ExtendWith(BrowserTestSupport.class)
class ChoreCreateFormE2EIT extends BrowserE2ETestBase {

    private static final String OWNER_EMAIL = "owner.chore.form.e2e@orchestrate.test";
    private static final String WITHOUT_CONFIRMATION = "Без підтвердження E2E";
    private static final String WITH_CONFIRMATION = "З підтвердженням E2E";

    @Test
    @DisplayName("Знятий прапорець зберігає requires_confirmation = false")
    void uncheckedCheckbox_StoresFalse(Page page) {
        UUID householdId = seedHousehold();

        createChoreThroughForm(page, householdId, WITHOUT_CONFIRMATION, false);

        assertThat(savedRequiresConfirmation(householdId, WITHOUT_CONFIRMATION)).isFalse();
    }

    @Test
    @DisplayName("Поставлений прапорець зберігає requires_confirmation = true")
    void checkedCheckbox_StoresTrue(Page page) {
        UUID householdId = seedHousehold();

        createChoreThroughForm(page, householdId, WITH_CONFIRMATION, true);

        assertThat(savedRequiresConfirmation(householdId, WITH_CONFIRMATION)).isTrue();
    }

    private UUID seedHousehold() {
        DbFixtures fixtures = fixtures();
        return fixtures.household(fixtures.user(OWNER_EMAIL));
    }

    private void createChoreThroughForm(Page page, UUID householdId, String name, boolean requiresConfirmation) {
        String baseUrl = baseUrl();
        new LoginPage(page, baseUrl).loginAs(OWNER_EMAIL, DbFixtures.PASSWORD);
        new ChorePages(page, baseUrl).openBoard(householdId);
        page.navigate(baseUrl + "/households/" + householdId + "/chores/new");

        page.locator("#name").fill(name);
        page.locator("#recurrenceDays").fill("7");
        page.locator("#requiresConfirmation").setChecked(requiresConfirmation);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Створити")).click();
    }

    private boolean savedRequiresConfirmation(UUID householdId, String name) {
        return jdbc.sql("select requires_confirmation from chores "
                        + "where household_id = :household and name = :name")
                .param("household", householdId)
                .param("name", name)
                .query(Boolean.class)
                .single();
    }
}