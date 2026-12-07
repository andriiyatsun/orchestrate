package genius.project.orchestrate.integration;

import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class ChoreImportIntegrationTest extends IntegrationTestBase {

    private static final String HEADER = "name,description,recurrenceDays,requiresConfirmation\n";

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void batchDirectory(DynamicPropertyRegistry registry) {
        registry.add("orchestrate.batch.directory", () -> directory.toString());
    }

    private UUID household;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        household = db.household(db.user("owner@example.com"));
        token = login("owner@example.com");
    }

    @Test
    @DisplayName("Правильні рядки стають обов'язками, помилкові пропускаються і потрапляють у звіт")
    void import_CreatesValidRowsAndReportsSkippedOnes() throws Exception {
        upload(HEADER
                + "Посуд,\"Помити, витерти\",1,true\n"
                + ",Без назви,3,false\n"
                + "Підлога,,0,false\n"
                + "Сміття,,два,false\n"
                + "Квіти,,2,так\n"
                + "лише,два\n"
                + "Пил,,7,false\n", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.read").value(7))
                .andExpect(jsonPath("$.imported").value(2))
                .andExpect(jsonPath("$.skipped").value(5))
                .andExpect(jsonPath("$.skippedRows.length()").value(5))
                .andExpect(jsonPath("$.skippedRows[?(@.line == 3)].reason").value("name must not be blank"))
                .andExpect(jsonPath("$.skippedRows[?(@.line == 7)].reason")
                        .value("the row does not have four CSV fields"));

        assertThat(db.count("chores", "household_id = ?", household)).isEqualTo(2);
        assertThat(db.count("chores", "name = 'Посуд' and description = 'Помити, витерти' "
                + "and requires_confirmation")).isOne();
        try (var files = Files.list(directory.resolve("import"))) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    @DisplayName("Неправильний заголовок відхиляється з INVALID_IMPORT_HEADER")
    void import_WrongHeader_IsRejected() throws Exception {
        upload("title,days\nПосуд,1\n", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMPORT_HEADER"));

        assertThat(db.count("chores")).isZero();
    }

    @Test
    @DisplayName("Мешканець без права MANAGE_CHORES не імпортує обов'язки")
    void import_WithoutPermission_IsForbidden() throws Exception {
        db.member(household, db.user("member@example.com"));

        upload(HEADER + "Посуд,,1,false\n", login("member@example.com"))
                .andExpect(status().isForbidden());

        assertThat(db.count("chores")).isZero();
    }

    private ResultActions upload(String csv, String authorization) throws Exception {
        return mvc.perform(multipart("/api/v1/households/{h}/chores/imports", household)
                .file(new MockMultipartFile("file", "chores.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .header(HttpHeaders.AUTHORIZATION, authorization));
    }
}
