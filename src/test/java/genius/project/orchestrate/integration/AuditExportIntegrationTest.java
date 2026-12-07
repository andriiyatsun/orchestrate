package genius.project.orchestrate.integration;

import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class AuditExportIntegrationTest extends IntegrationTestBase {

    private static final String URL = "/api/v1/admin/audit-log/exports";
    private static final String BOUNDARY = "2020-01-01T00:00:00Z";

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void batchDirectory(DynamicPropertyRegistry registry) {
        registry.add("orchestrate.batch.directory", () -> directory.toString());
    }

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    @DisplayName("Експорт пише старі записи в CSV і видаляє саме їх")
    void export_WritesOldRowsAndDeletesOnlyThem() throws Exception {
        UUID first = record("2019-03-01T10:00:00Z", "name=\"Дім\", note=a,b\nдругий рядок");
        UUID second = record("2019-04-01T10:00:00Z", null);
        UUID recent = record("2021-01-01T10:00:00Z", "recent");

        call(post(URL).param("before", BOUNDARY), admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.read").value(2))
                .andExpect(jsonPath("$.exported").value(2))
                .andExpect(jsonPath("$.deleted").value(2))
                .andExpect(jsonPath("$.skipped").value(0));

        assertThat(db.count("audit_log", "id in (?, ?)", first, second)).isZero();
        assertThat(db.count("audit_log", "id = ?", recent)).isOne();
        String csv = Files.readString(exportedFile());
        assertThat(csv)
                .startsWith("id,occurred_at,user_id,action")
                .contains(first.toString(), second.toString(), "\"name=\"\"Дім\"\", note=a,b\nдругий рядок\"")
                .doesNotContain(recent.toString());
        assertThat(meterRegistry.get("orchestrate.batch.jobs")
                .tags("job", "auditExportJob", "status", "completed").counter().count()).isPositive();
    }

    @Test
    @DisplayName("Повторний експорт тієї самої межі відхиляється з 409")
    void export_SameBoundaryTwice_Conflicts() throws Exception {
        record("2019-03-01T10:00:00Z", null);
        String token = admin();
        call(post(URL).param("before", BOUNDARY), token).andExpect(status().isOk());

        call(post(URL).param("before", BOUNDARY), token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUDIT_EXPORT_ALREADY_DONE"));
    }

    @Test
    @DisplayName("Звичайний користувач не запускає експорт")
    void export_ByRegularUser_IsForbidden() throws Exception {
        UUID old = record("2019-03-01T10:00:00Z", null);
        db.user("user@example.com");

        call(post(URL).param("before", BOUNDARY), login("user@example.com"))
                .andExpect(status().isForbidden());

        assertThat(db.count("audit_log", "id = ?", old)).isOne();
    }

    private String admin() throws Exception {
        db.role(db.user("admin@example.com"), "ADMIN");
        return login("admin@example.com");
    }

    private UUID record(String occurredAt, String arguments) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into audit_log (id, occurred_at, action, method_name, arguments, success, duration_ms) "
                        + "values (?, cast(? as timestamptz), 'OLD_ACTION', 'Test.method', ?, true, 1)")
                .params(id, occurredAt, arguments).update();
        return id;
    }

    private Path exportedFile() throws IOException {
        try (var files = Files.list(directory.resolve("audit"))) {
            List<Path> found = files.toList();
            return found.getFirst();
        }
    }
}
