package genius.project.orchestrate.user.rest;

import genius.project.orchestrate.user.UserService;

import genius.project.orchestrate.user.dto.PasswordChangeRequest;
import genius.project.orchestrate.user.dto.UserCreateRequest;
import genius.project.orchestrate.user.dto.UserUpdateRequest;
import genius.project.orchestrate.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
import java.util.List;
import java.util.UUID;

@Tag(name = "Користувачі", description = "Облікові записи користувачів системи")
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "Створити користувача",
            description = "Реєструє нового користувача з паролем. Електронна пошта має бути унікальною; пароль зберігається лише як Argon2id-хеш.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Користувача створено; заголовок Location вказує на новий ресурс",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = UserResponse.class))),
            @ApiResponse(responseCode = "400", description = "Помилка валідації полів запиту"),
            @ApiResponse(responseCode = "409", description = "Користувач із такою електронною поштою вже існує")
    })
    @SecurityRequirements
    @PostMapping
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserCreateRequest request) {
        UserResponse user = userService.createUser(request.displayName(), request.email(), request.password());
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(user.id()).toUri();
        return ResponseEntity.created(location).body(user);
    }

    @Operation(summary = "Отримати список користувачів",
            description = "Лише для адміністратора. Повертає всіх користувачів, відсортованих за часом створення.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Список користувачів"),
            @ApiResponse(responseCode = "403", description = "Лише для ролі ADMIN (ACCESS_DENIED)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public List<UserResponse> listUsers() {
        return userService.listUsers();
    }

    @Operation(summary = "Змінити профіль користувача",
            description = "Доступно самому користувачу або адміністратору. Email унікальний і після зміни "
                    + "є новим суб'єктом JWT, тому клієнт має увійти заново.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Профіль оновлено"),
            @ApiResponse(responseCode = "400", description = "Некоректні дані (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "403", description = "Чужий профіль без ролі ADMIN (ACCESS_DENIED)"),
            @ApiResponse(responseCode = "404", description = "Користувача не знайдено (USER_NOT_FOUND)"),
            @ApiResponse(responseCode = "409", description = "Email уже зайнятий (EMAIL_ALREADY_TAKEN)")
    })
    @PreAuthorize("#userId == authentication.principal.id or hasRole('ADMIN')")
    @PutMapping("/{userId}")
    public UserResponse updateUser(@Parameter(description = "Ідентифікатор користувача",
                    example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
                                   @PathVariable UUID userId,
                                   @Valid @RequestBody UserUpdateRequest request) {
        return userService.updateUser(userId, request.displayName(), request.email());
    }

    @Operation(summary = "Змінити пароль",
            description = "Доступно лише самому користувачу. Старий пароль перевіряється, новий хешується "
                    + "тим самим Argon2id-кодувальником.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Пароль змінено"),
            @ApiResponse(responseCode = "400", description = "Некоректний новий пароль (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "403", description = "Чужий пароль (ACCESS_DENIED)"),
            @ApiResponse(responseCode = "404", description = "Користувача не знайдено (USER_NOT_FOUND)"),
            @ApiResponse(responseCode = "409", description = "Невірний старий пароль (INVALID_OLD_PASSWORD)")
    })
    @PreAuthorize("#userId == authentication.principal.id")
    @PostMapping("/{userId}/password")
    public ResponseEntity<Void> changePassword(@Parameter(description = "Ідентифікатор користувача",
                    example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
                                              @PathVariable UUID userId,
                                              @Valid @RequestBody PasswordChangeRequest request) {
        userService.changePassword(userId, request.oldPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Видалити користувача (анонімізація)",
            description = "Доступно самому користувачу або адміністратору. Дані анонімізуються, історія "
                    + "лишається; власник дому з іншими учасниками має спершу передати власність.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Користувача видалено (анонімізовано)"),
            @ApiResponse(responseCode = "403", description = "Чужий профіль без ролі ADMIN (ACCESS_DENIED)"),
            @ApiResponse(responseCode = "404", description = "Користувача не знайдено (USER_NOT_FOUND)"),
            @ApiResponse(responseCode = "409", description = "Користувач — власник дому з іншими учасниками "
                    + "(OWNER_MUST_TRANSFER_OWNERSHIP)")
    })
    @PreAuthorize("#userId == authentication.principal.id or hasRole('ADMIN')")
    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> deleteUser(@Parameter(description = "Ідентифікатор користувача",
                    example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
                                   @PathVariable UUID userId) {
        userService.deleteUser(userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Отримати користувача за ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Користувача знайдено"),
            @ApiResponse(responseCode = "403", description = "Чужий профіль без ролі ADMIN (ACCESS_DENIED)"),
            @ApiResponse(responseCode = "404", description = "Користувача не знайдено (USER_NOT_FOUND)")
    })
    @PreAuthorize("#userId == authentication.principal.id or hasRole('ADMIN')")
    @GetMapping("/{userId}")
    public UserResponse getUser(
            @Parameter(description = "Ідентифікатор користувача", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID userId) {
        return userService.getUser(userId);
    }
}
