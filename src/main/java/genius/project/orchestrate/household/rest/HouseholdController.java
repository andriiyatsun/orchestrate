package genius.project.orchestrate.household.rest;

import genius.project.orchestrate.household.HouseholdService;

import genius.project.orchestrate.household.dto.HouseholdCreateRequest;
import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.HouseholdRenameRequest;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.OwnershipTransferRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@Tag(name = "Домогосподарства", description = "Створення домогосподарств, перегляд, видалення та передача власності")
@RestController
@RequestMapping("/api/v1/households")
public class HouseholdController {

    private final HouseholdService householdService;

    public HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @Operation(summary = "Створити домогосподарство",
            description = "Поточний користувач стає власником з усіма адміністративними правами; "
                    + "у відповіді одразу повертається згенерований код запрошення.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Домогосподарство створено",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = HouseholdCreatedResponse.class))),
            @ApiResponse(responseCode = "400", description = "Некоректні вхідні дані (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "404", description = "Поточного користувача не існує (RESOURCE_NOT_FOUND)")
    })
    @PostMapping
    public ResponseEntity<HouseholdCreatedResponse> createHousehold(@Valid @RequestBody HouseholdCreateRequest request) {
        HouseholdCreatedResponse created = householdService.createHousehold(request.name());
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Перейменувати домогосподарство",
            description = "Лише власник. Назва перевіряється так само, як під час створення.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Назву змінено"),
            @ApiResponse(responseCode = "400", description = "Некоректна назва (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "403", description = "Користувач не є власником (NOT_HOUSEHOLD_OWNER)"),
            @ApiResponse(responseCode = "404", description = "Домогосподарство не знайдено (HOUSEHOLD_NOT_FOUND)")
    })
    @PutMapping("/{householdId}")
    public HouseholdResponse renameHousehold(@Parameter(description = "Ідентифікатор домогосподарства",
                    example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
                                               @PathVariable UUID householdId,
                                               @Valid @RequestBody HouseholdRenameRequest request) {
        return householdService.renameHousehold(householdId, request.name());
    }

    @Operation(summary = "Отримати домогосподарство за ID", description = "Доступно лише учасникам домогосподарства.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Домогосподарство знайдено"),
            @ApiResponse(responseCode = "403", description = "Користувач не є учасником (ACCESS_DENIED)"),
            @ApiResponse(responseCode = "404", description = "Домогосподарство не знайдено (HOUSEHOLD_NOT_FOUND)")
    })
    @GetMapping("/{householdId}")
    public HouseholdResponse getHousehold(@Parameter(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
                                          @PathVariable UUID householdId) {
        return householdService.getHousehold(householdId);
    }

    @Operation(summary = "Видалити домогосподарство",
            description = "Лише власник. Дія незворотна і знищує всю історію дому: разом із домогосподарством "
                    + "видаляються членства з правами, код запрошення, обов'язки, групи виконання, розклади ротації, "
                    + "заплановані тимчасові обміни, записи про виконання, запити на обмін та історія AI-аналізу фото.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Домогосподарство видалено"),
            @ApiResponse(responseCode = "403", description = "Користувач не є власником (NOT_HOUSEHOLD_OWNER)"),
            @ApiResponse(responseCode = "404", description = "Домогосподарство не знайдено (HOUSEHOLD_NOT_FOUND)")
    })
    @DeleteMapping("/{householdId}")
    public ResponseEntity<Void> deleteHousehold(@Parameter(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
                                                @PathVariable UUID householdId) {
        householdService.deleteHousehold(householdId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Передати право власності",
            description = "Лише поточний власник. Новий власник має бути учасником домогосподарства і отримує всі права.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Право власності передано"),
            @ApiResponse(responseCode = "400", description = "Некоректні дані або передача самому собі (OWNERSHIP_TRANSFER_TO_SELF)"),
            @ApiResponse(responseCode = "403", description = "Користувач не є власником (NOT_HOUSEHOLD_OWNER)"),
            @ApiResponse(responseCode = "404", description = "Домогосподарство чи учасника не знайдено")
    })
    @PostMapping("/{householdId}/ownership-transfer")
    public HouseholdResponse transferOwnership(@Parameter(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
                                               @PathVariable UUID householdId,
                                               @Valid @RequestBody OwnershipTransferRequest request) {
        return householdService.transferOwnership(householdId, request.newOwnerUserId());
    }
}
