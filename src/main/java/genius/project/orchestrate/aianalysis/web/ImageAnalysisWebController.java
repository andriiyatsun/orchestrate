package genius.project.orchestrate.aianalysis.web;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.common.exception.ServiceUnavailableException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}/photos")
class ImageAnalysisWebController {

    static final String PHOTOS_VIEW = "photos/list";
    static final String DETAIL_VIEW = "photos/detail";
    static final int PAGE_SIZE = 10;

    static final Map<PhotoStatus, String> STATUS_LABELS = Map.of(
            PhotoStatus.USABLE, "Придатне",
            PhotoStatus.POOR_QUALITY, "Погана якість",
            PhotoStatus.NOT_A_ROOM, "Не кімната");

    static final Map<RoomZone, String> ZONE_LABELS = Map.of(
            RoomZone.KITCHEN, "Кухня",
            RoomZone.BATHROOM, "Ванна",
            RoomZone.LIVING_ROOM, "Вітальня",
            RoomZone.BEDROOM, "Спальня",
            RoomZone.HALLWAY, "Коридор",
            RoomZone.BALCONY, "Балкон",
            RoomZone.OTHER, "Інше");

    private final ImageAnalysisService imageAnalysisService;

    ImageAnalysisWebController(ImageAnalysisService imageAnalysisService) {
        this.imageAnalysisService = imageAnalysisService;
    }

    @GetMapping
    String showPhotos(@PathVariable UUID householdId,
                      @RequestParam(defaultValue = "0") int page,
                      Model model) {
        Page<ImageAnalysisResponse> history = imageAnalysisService.findHistory(householdId, null, null, null,
                PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt")));
        model.addAttribute("householdId", householdId);
        model.addAttribute("history", history);
        model.addAttribute("statusLabels", STATUS_LABELS);
        model.addAttribute("zoneLabels", ZONE_LABELS);
        return PHOTOS_VIEW;
    }

    @GetMapping("/{analysisId}")
    String showAnalysis(@PathVariable UUID householdId,
                        @PathVariable UUID analysisId,
                        Model model) {
        model.addAttribute("householdId", householdId);
        model.addAttribute("analysis", imageAnalysisService.findAnalysis(householdId, analysisId));
        model.addAttribute("statusLabels", STATUS_LABELS);
        model.addAttribute("zoneLabels", ZONE_LABELS);
        return DETAIL_VIEW;
    }

    @PostMapping
    String analyze(@PathVariable UUID householdId,
                   @RequestParam("file") MultipartFile file,
                   RedirectAttributes redirectAttributes) throws IOException {
        try {
            ImageAnalysisResponse result = imageAnalysisService.analyzeRoomPhoto(householdId, fileName(file), file.getBytes());
            redirectAttributes.addFlashAttribute("result", result);
        } catch (ValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.INVALID_INPUT));
        } catch (ServiceUnavailableException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.STATE_CHANGED));
        }
        return "redirect:/households/" + householdId + "/photos";
    }

    private static String fileName(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "photo";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }
}
