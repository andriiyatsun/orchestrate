package genius.project.orchestrate.aianalysis.web;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.common.exception.ServiceUnavailableException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Перевіряє гілки завантаження фото, які не покриває MockMvc-тест сторінки: обидві помилки сервісу
 * і запасні варіанти імені файлу.
 */
class ImageAnalysisUploadBranchesTest {

    private static final UUID HOUSEHOLD = UUID.randomUUID();
    private static final String REDIRECT = "redirect:/households/" + HOUSEHOLD + "/photos";

    private final ImageAnalysisService service = mock(ImageAnalysisService.class);
    private final ImageAnalysisWebController controller = new ImageAnalysisWebController(service);
    private final ImageAnalysisResponse response = mock(ImageAnalysisResponse.class);

    @Test
    @DisplayName("помилка валідації: повідомлення INVALID_INPUT і редірект")
    void analyze_ValidationError() throws Exception {
        when(service.analyzeRoomPhoto(eq(HOUSEHOLD), any(), any()))
                .thenThrow(new ValidationException("IMAGE_TOO_LARGE", "too large"));
        RedirectAttributesModelMap attributes = new RedirectAttributesModelMap();

        String view = controller.analyze(HOUSEHOLD, file("kitchen.jpg"), attributes);

        assertThat(view).isEqualTo(REDIRECT);
        assertThat((Map<String, Object>) attributes.getFlashAttributes()).containsEntry("errorMessage", WebErrorMessages.forCode("IMAGE_TOO_LARGE", WebErrorMessages.INVALID_INPUT));
    }

    @Test
    @DisplayName("сервіс недоступний: повідомлення STATE_CHANGED і редірект")
    void analyze_ServiceUnavailable() throws Exception {
        when(service.analyzeRoomPhoto(eq(HOUSEHOLD), any(), any()))
                .thenThrow(new ServiceUnavailableException("AI_UNAVAILABLE", "down"));
        RedirectAttributesModelMap attributes = new RedirectAttributesModelMap();

        String view = controller.analyze(HOUSEHOLD, file("kitchen.jpg"), attributes);

        assertThat(view).isEqualTo(REDIRECT);
        assertThat((Map<String, Object>) attributes.getFlashAttributes()).containsEntry("errorMessage", WebErrorMessages.forCode("AI_UNAVAILABLE", WebErrorMessages.STATE_CHANGED));
    }

    @Test
    @DisplayName("порожнє ім'я файлу замінюється на photo")
    void analyze_BlankFileName_UsesPlaceholder() throws Exception {
        when(service.analyzeRoomPhoto(eq(HOUSEHOLD), any(), any()))
                .thenReturn(response);

        controller.analyze(HOUSEHOLD, file("   "), new RedirectAttributesModelMap());

        verify(service).analyzeRoomPhoto(HOUSEHOLD, "photo", new byte[]{1, 2, 3});
    }

    @Test
    @DisplayName("ім'я довше за 255 символів обрізається")
    void analyze_LongFileName_IsTruncated() throws Exception {
        when(service.analyzeRoomPhoto(eq(HOUSEHOLD), any(), any()))
                .thenReturn(response);
        String longName = "a".repeat(300) + ".jpg";

        controller.analyze(HOUSEHOLD, file(longName), new RedirectAttributesModelMap());

        verify(service).analyzeRoomPhoto(HOUSEHOLD, longName.substring(0, 255), new byte[]{1, 2, 3});
    }

    private static MockMultipartFile file(String name) {
        return new MockMultipartFile("file", name, "image/jpeg", new byte[]{1, 2, 3});
    }
}