package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.MimeTypeUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class ImageAnalysisApiIntegrationTest extends IntegrationTestBase {

    private static final String URL = "/api/v1/households/{h}/image-analyses";
    private static final String EMAIL = "photo@example.com";
    private static final String FALLBACK_SUMMARY = "Аналіз тимчасово недоступний, спробуйте пізніше";

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 4, 0, 0, 0, 'W', 'E', 'B', 'P', 1, 2, 3};

    private static final String KITCHEN_ANSWER = """
            {"photoStatus":"USABLE","dominantZone":"KITCHEN","summary":"Кухня з невимитим посудом",
             "suggestions":[{"name":"Помити посуд","description":"Помити посуд у мийці",
             "recurrenceDays":1,"estimatedMinutes":20,"zone":"KITCHEN"}]}
            """;

    private static final String NOT_A_ROOM_ANSWER = """
            {"photoStatus":"NOT_A_ROOM","dominantZone":"OTHER","summary":"На фото кіт","suggestions":[]}
            """;

    @MockitoBean
    private ChatModel chatModel;

    private String token;
    private UUID household;

    @BeforeEach
    void setUp() throws Exception {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        household = db.household(db.user(EMAIL));
        token = login(EMAIL);
    }

    @Test
    @DisplayName("Не учасник дому не завантажує фото і не бачить історії: 403, модель не викликається")
    void stranger_ShouldGet403AndNothingSaved() throws Exception {
        db.user("stranger@example.com");
        String strangerToken = login("stranger@example.com");

        send("kitchen.png", MediaType.IMAGE_PNG_VALUE, PNG, strangerToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        call(get(URL, household), strangerToken)
                .andExpect(status().isForbidden());

        assertThat(db.count("image_analyses")).isZero();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("Історія показує лише аналізи свого дому")
    void history_ShouldContainOnlyOwnHousehold() throws Exception {
        modelAnswers(KITCHEN_ANSWER);
        uploadPng("own.png");
        UUID otherOwner = db.user("other@example.com");
        UUID otherHousehold = db.household(otherOwner);
        String otherToken = login("other@example.com");
        mvc.perform(multipart(URL, otherHousehold)
                        .file(new MockMultipartFile("file", "foreign.png", MediaType.IMAGE_PNG_VALUE, PNG))
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isCreated());

        assertHistory(Map.of(), "own.png");
        assertThat(db.count("image_analyses", "household_id = ?", household)).isEqualTo(1);
    }

    @Test
    @DisplayName("POST фото → 201, структурований результат у відповіді та один рядок у image_analyses")
    void upload_ShouldReturnResultAndPersistRow() throws Exception {
        modelAnswers(KITCHEN_ANSWER);

        String body = send("kitchen.png", MediaType.IMAGE_PNG_VALUE, PNG, token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("kitchen.png"))
                .andExpect(jsonPath("$.contentType").value(MediaType.IMAGE_PNG_VALUE))
                .andExpect(jsonPath("$.fallback").value(false))
                .andExpect(jsonPath("$.model").value("gemini-2.5-flash"))
                .andExpect(jsonPath("$.result.photoStatus").value("USABLE"))
                .andExpect(jsonPath("$.result.dominantZone").value("KITCHEN"))
                .andExpect(jsonPath("$.result.suggestions[0].name").value("Помити посуд"))
                .andReturn().getResponse().getContentAsString();

        assertThat(db.count("image_analyses")).isEqualTo(1);
        Map<String, Object> row = jdbc.sql("select * from image_analyses where id = ?")
                .param(UUID.fromString(JsonPath.read(body, "$.id")))
                .query().singleRow();
        assertThat(row)
                .containsEntry("file_name", "kitchen.png")
                .containsEntry("content_type", MediaType.IMAGE_PNG_VALUE)
                .containsEntry("photo_status", "USABLE")
                .containsEntry("dominant_zone", "KITCHEN")
                .containsEntry("summary", "Кухня з невимитим посудом")
                .containsEntry("model", "gemini-2.5-flash")
                .containsEntry("fallback", false);
        assertThat((String) row.get("suggestions_json")).contains("Помити посуд", "\"estimatedMinutes\":20");
        assertThat((Long) row.get("processing_time_ms")).isNotNegative();
        assertThat(db.text("select arguments from audit_log where action = 'ANALYZE_ROOM_PHOTO' and success"))
                .isEqualTo("householdId=" + household + ", fileName=kitchen.png, sizeBytes=" + PNG.length);
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    @DisplayName("Модель отримує системний промпт, JSON-схему і саме зображення; тип визначено за вмістом файлу")
    void upload_ShouldSendSystemPromptSchemaAndImageToModel() throws Exception {
        modelAnswers(KITCHEN_ANSWER);

        send("photo.bin", MediaType.APPLICATION_OCTET_STREAM_VALUE, JPEG, token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value(MediaType.IMAGE_JPEG_VALUE));

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        Prompt prompt = captor.getValue();
        assertThat(prompt.getSystemMessage().getText()).contains("household chore management application");
        UserMessage userMessage = prompt.getUserMessage();
        assertThat(userMessage.getText()).contains("Analyze this room photo");
        assertThat(prompt.getContents()).contains("photoStatus", "dominantZone", "estimatedMinutes");
        assertThat(userMessage.getMedia()).singleElement().satisfies(media -> {
            assertThat(media.getMimeType()).isEqualTo(MimeTypeUtils.IMAGE_JPEG);
            assertThat(media.getDataAsByteArray()).isEqualTo(JPEG);
        });
    }

    @Test
    @DisplayName("WebP приймається")
    void upload_Webp_ShouldBeAccepted() throws Exception {
        modelAnswers(KITCHEN_ANSWER);

        send("room.webp", "image/webp", WEBP, token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/webp"));

        assertThat(db.count("image_analyses", "content_type = ?", "image/webp")).isEqualTo(1);
    }

    @Test
    @DisplayName("Виняток моделі (недоступність, тайм-аут, 429) → 201 з fallback, а не 500; запис збережено")
    void upload_WhenModelThrows_ShouldPersistFallback() throws Exception {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("model unavailable"));

        send("kitchen.png", MediaType.IMAGE_PNG_VALUE, PNG, token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fallback").value(true))
                .andExpect(jsonPath("$.result.photoStatus").value("POOR_QUALITY"))
                .andExpect(jsonPath("$.result.dominantZone").value("OTHER"))
                .andExpect(jsonPath("$.result.summary").value(FALLBACK_SUMMARY))
                .andExpect(jsonPath("$.result.suggestions").isEmpty());

        assertFallbackRowSaved();
    }

    @Test
    @DisplayName("Фільтр fallback відділяє збої моделі від справді поганих фото")
    void history_ShouldFilterByFallback() throws Exception {
        modelAnswers("""
                {"photoStatus":"POOR_QUALITY","dominantZone":"OTHER","summary":"Фото розмите","suggestions":[]}
                """);
        uploadPng("blurry.png");
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("model unavailable"));
        send("outage.png", MediaType.IMAGE_PNG_VALUE, new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 9}, token)
                .andExpect(status().isCreated());

        call(get(URL, household).param("photoStatus", "POOR_QUALITY").param("fallback", "true"), token)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].fileName").value("outage.png"));
        call(get(URL, household).param("photoStatus", "POOR_QUALITY").param("fallback", "false"), token)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].fileName").value("blurry.png"));
    }

    @Test
    @DisplayName("Повторне фото того самого дому береться з кешу, але запис в історії створюється")
    void sameBytes_ShouldBeAnalyzedOnceAndSavedTwice() throws Exception {
        modelAnswers(KITCHEN_ANSWER);

        uploadPng("first.png");
        uploadPng("second.png");

        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(db.count("image_analyses", "household_id = ? and not fallback", household)).isEqualTo(2);
    }

    @Test
    @DisplayName("Резервний результат не кешується: наступне завантаження знову викликає модель")
    void fallback_ShouldNotBeCached() throws Exception {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("model unavailable"));

        uploadPng("first.png");
        uploadPng("second.png");

        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Звичайний текст замість JSON",
            "{\"photoStatus\":\"CLEAN\",\"dominantZone\":\"KITCHEN\",\"summary\":\"ok\",\"suggestions\":[]}",
            "{\"photoStatus\":\"USABLE\",\"dominantZone\":\"KITCHEN\",\"summary\":\"\",\"suggestions\":[]}",
            "{\"photoStatus\":\"USABLE\",\"dominantZone\":\"KITCHEN\",\"summary\":\"ok\",\"suggestions\":"
                    + "[{\"name\":\"a\",\"description\":\"b\",\"recurrenceDays\":0,\"estimatedMinutes\":5,"
                    + "\"zone\":\"KITCHEN\"}]}"
    })
    @DisplayName("Некоректна відповідь моделі (не JSON, невідомий enum, порушення обмежень) → fallback")
    void upload_WhenModelAnswerIsInvalid_ShouldPersistFallback(String answer) throws Exception {
        modelAnswers(answer);

        send("kitchen.png", MediaType.IMAGE_PNG_VALUE, PNG, token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fallback").value(true))
                .andExpect(jsonPath("$.result.summary").value(FALLBACK_SUMMARY));

        assertFallbackRowSaved();
    }

    @Test
    @DisplayName("Файл з непідтримуваним вмістом, але з заголовком image/jpeg → 400, модель не викликається")
    void upload_UnsupportedContent_ShouldReturn400() throws Exception {
        send("fake.jpg", MediaType.IMAGE_JPEG_VALUE,
                "це звичайний текст".getBytes(StandardCharsets.UTF_8), token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE_TYPE"));

        assertThat(db.count("image_analyses")).isZero();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("Порожній файл → 400, модель не викликається")
    void upload_EmptyFile_ShouldReturn400() throws Exception {
        send("empty.png", MediaType.IMAGE_PNG_VALUE, new byte[0], token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMPTY_FILE"));

        assertThat(db.count("image_analyses")).isZero();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("Без токена обидва ендпоінти повертають 401, нічого не зберігається")
    void endpoints_WithoutToken_ShouldReturn401() throws Exception {
        send("kitchen.png", MediaType.IMAGE_PNG_VALUE, PNG, null)
                .andExpect(status().isUnauthorized());
        call(get(URL, household), null)
                .andExpect(status().isUnauthorized());

        assertThat(db.count("image_analyses")).isZero();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("GET історії: пагінація, нові записи спочатку, фільтри zone і photoStatus")
    void history_ShouldPaginateSortAndFilter() throws Exception {
        modelAnswers(KITCHEN_ANSWER);
        uploadPng("first.png");
        uploadPng("second.png");
        modelAnswers(NOT_A_ROOM_ANSWER);
        send("cat.png", MediaType.IMAGE_JPEG_VALUE, JPEG, token).andExpect(status().isCreated());

        call(get(URL, household).param("size", "2"), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].fileName").value("cat.png"))
                .andExpect(jsonPath("$.content[1].fileName").value("second.png"))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        call(get(URL, household).param("size", "2").param("page", "1"), token)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].fileName").value("first.png"))
                .andExpect(jsonPath("$.content[0].result.suggestions[0].name").value("Помити посуд"));

        assertHistory(Map.of("zone", "KITCHEN"), "second.png", "first.png");
        assertHistory(Map.of("photoStatus", "NOT_A_ROOM"), "cat.png");
        assertHistory(Map.of("zone", "KITCHEN", "photoStatus", "USABLE"), "second.png", "first.png");
        assertHistory(Map.of("zone", "KITCHEN", "photoStatus", "NOT_A_ROOM"));
    }

    @ParameterizedTest(name = "zone={0}")
    @ValueSource(strings = {"", "KITCHEN"})
    @DisplayName("GET історії з невідомим полем сортування → 400, а не 500; з фільтром і без нього")
    void history_UnknownSortProperty_ShouldReturn400(String zone) throws Exception {
        var request = get(URL, household).param("sort", "unknown,desc");
        if (!zone.isEmpty()) {
            request.param("zone", zone);
        }

        call(request, token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT_PROPERTY"))
                .andExpect(jsonPath("$.detail").value("Unknown sort property: unknown"));
    }

    private void modelAnswers(String text) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
    }

    private ResultActions send(String fileName, String declaredType, byte[] content, String authorization)
            throws Exception {
        var request = multipart(URL, household).file(new MockMultipartFile("file", fileName, declaredType, content));
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mvc.perform(request);
    }

    private void uploadPng(String fileName) throws Exception {
        send(fileName, MediaType.IMAGE_PNG_VALUE, PNG, token).andExpect(status().isCreated());
    }

    private void assertFallbackRowSaved() {
        assertThat(db.count("image_analyses")).isEqualTo(1);
        assertThat(db.count("image_analyses",
                "fallback = true and photo_status = 'POOR_QUALITY' and dominant_zone = 'OTHER' "
                        + "and summary = ? and suggestions_json = '[]'", FALLBACK_SUMMARY))
                .isEqualTo(1);
    }

    private void assertHistory(Map<String, String> filters, String... expectedFileNames) throws Exception {
        var request = get(URL, household);
        filters.forEach(request::param);
        String body = call(request, token)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.content[*].fileName")).containsExactly(expectedFileNames);
    }
}
