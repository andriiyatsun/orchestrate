package genius.project.orchestrate.aianalysis.web;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ImageAnalysisWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ImageAnalysisWebControllerTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ImageAnalysisService imageAnalysisService;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Сторінка має форму завантаження з CSRF і історію українською")
    void show_RendersUploadFormAndHistory() throws Exception {
        when(imageAnalysisService.findHistory(eq(HOUSEHOLD_ID), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(analysis("kitchen.jpg", false)), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/households/{h}/photos", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ImageAnalysisWebController.PHOTOS_VIEW))
                .andExpect(content().string(containsString("enctype=\"multipart/form-data\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("kitchen.jpg")))
                .andExpect(content().string(containsString("Кухня")))
                .andExpect(content().string(containsString("Придатне")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Історія читається сторінками по 10 від нових до старих")
    void show_RequestsPagedHistory() throws Exception {
        when(imageAnalysisService.findHistory(eq(HOUSEHOLD_ID), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(analysis("a.jpg", false)), PageRequest.of(1, 10), 25));

        mockMvc.perform(get("/households/{h}/photos", HOUSEHOLD_ID).param("page", "1"))
                .andExpect(content().string(containsString("Сторінка 2 з 3")))
                .andExpect(content().string(containsString("page=0")))
                .andExpect(content().string(containsString("page=2")));

        verify(imageAnalysisService).findHistory(HOUSEHOLD_ID, null, null, null, pageable(1));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Завантаження передає байти сервісу і показує результат після перенаправлення")
    void upload_ShowsResultAfterRedirect() throws Exception {
        ImageAnalysisResponse result = analysis("room.png", false);
        when(imageAnalysisService.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG)).thenReturn(result);
        when(imageAnalysisService.findHistory(eq(HOUSEHOLD_ID), any(), any(), any(), any())).thenReturn(Page.empty());

        mockMvc.perform(multipart("/households/{h}/photos", HOUSEHOLD_ID)
                        .file(new MockMultipartFile("file", "room.png", "image/png", PNG)).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/photos"))
                .andExpect(flash().attribute("result", result));

        mockMvc.perform(get("/households/{h}/photos", HOUSEHOLD_ID).flashAttr("result", result))
                .andExpect(content().string(containsString("Результат")))
                .andExpect(content().string(containsString("Помити посуд")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Резервний результат пояснюється користувачу")
    void fallbackResult_IsExplained() throws Exception {
        when(imageAnalysisService.findHistory(eq(HOUSEHOLD_ID), any(), any(), any(), any())).thenReturn(Page.empty());

        mockMvc.perform(get("/households/{h}/photos", HOUSEHOLD_ID).flashAttr("result", analysis("room.png", true)))
                .andExpect(content().string(containsString("Модель зараз недоступна")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Непідтримуваний формат повертає на сторінку з українською помилкою")
    void upload_Unsupported_ShowsError() throws Exception {
        when(imageAnalysisService.analyzeRoomPhoto(eq(HOUSEHOLD_ID), any(), any()))
                .thenThrow(new ValidationException("UNSUPPORTED_IMAGE_TYPE", "unsupported"));

        mockMvc.perform(multipart("/households/{h}/photos", HOUSEHOLD_ID)
                        .file(new MockMultipartFile("file", "a.gif", "image/gif", "GIF89a".getBytes())).with(csrf()))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/photos"))
                .andExpect(flash().attribute("errorMessage", "Підтримуються лише фото у форматах JPEG, PNG та WebP."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Не-мешканцю сервіс відмовляє, відповідь 403")
    void outsider_IsForbidden() throws Exception {
        when(imageAnalysisService.findHistory(eq(HOUSEHOLD_ID), any(), any(), any(), any()))
                .thenThrow(new AccessDeniedException("denied"));

        mockMvc.perform(get("/households/{h}/photos", HOUSEHOLD_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Завантаження без CSRF відхиляється")
    void upload_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(multipart("/households/{h}/photos", HOUSEHOLD_ID)
                        .file(new MockMultipartFile("file", "room.png", "image/png", PNG)))
                .andExpect(status().isForbidden());
        verify(imageAnalysisService, never()).analyzeRoomPhoto(any(), any(), any());
    }

    private static Pageable pageable(int page) {
        return PageRequest.of(page, ImageAnalysisWebController.PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    private static ImageAnalysisResponse analysis(String fileName, boolean fallback) {
        return new ImageAnalysisResponse(UUID.randomUUID(), fileName, "image/png",
                new RoomAnalysisResult(PhotoStatus.USABLE, RoomZone.KITCHEN, "Кухня з посудом у мийці",
                        List.of(new ChoreSuggestion("Помити посуд", "Помити посуд у мийці", 1, 15, RoomZone.KITCHEN))),
                "gemini-2.5-flash", fallback, 1200, Instant.now());
    }
}
