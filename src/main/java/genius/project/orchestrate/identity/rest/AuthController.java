package genius.project.orchestrate.identity.rest;

import genius.project.orchestrate.identity.JwtService;
import genius.project.orchestrate.identity.TokenClaimsContributor;

import genius.project.orchestrate.identity.dto.AuthResponse;
import genius.project.orchestrate.identity.dto.LoginRequest;
import genius.project.orchestrate.identity.dto.RefreshTokenRequest;
import genius.project.orchestrate.identity.internal.RefreshTokenService;
import genius.project.orchestrate.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "Автентифікація", description = "Видача, оновлення та відкликання токенів")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final List<TokenClaimsContributor> claimsContributors;
    private final RefreshTokenService refreshTokenService;

    public AuthController(AuthenticationManager authenticationManager,
                          JwtService jwtService,
                          List<TokenClaimsContributor> claimsContributors,
                          RefreshTokenService refreshTokenService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.claimsContributors = claimsContributors;
        this.refreshTokenService = refreshTokenService;
    }

    @Operation(summary = "Увійти й отримати access- та refresh-токени")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Токени видано",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "400", description = "Помилка валідації (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "401", description = "Невірні облікові дані (INVALID_CREDENTIALS)")
    })
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        request.username(), request.password()));

        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new IllegalStateException("Principal must be UserPrincipal");
        }

        return ResponseEntity.ok(tokensFor(principal, refreshTokenService.issue(principal.getId())));
    }

    @Operation(summary = "Обміняти refresh-токен на нові access- та refresh-токени",
            description = "Пред'явлений refresh-токен відкликається. Повторне пред'явлення відкликаного токена "
                    + "відкликає всі refresh-токени користувача. Новий access-токен містить актуальні права в домах.")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Токени видано",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "400", description = "Помилка валідації (VALIDATION_FAILED)"),
            @ApiResponse(responseCode = "401", description = "Refresh-токен недійсний, прострочений або відкликаний "
                    + "(INVALID_REFRESH_TOKEN)")
    })
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(request.refreshToken());
        return ResponseEntity.ok(tokensFor(rotation.principal(), rotation.refreshToken()));
    }

    @Operation(summary = "Вийти: відкликати refresh-токен",
            description = "Ідемпотентна операція. Access-токен лишається чинним до завершення свого терміну.")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Refresh-токен відкликано"),
            @ApiResponse(responseCode = "400", description = "Помилка валідації (VALIDATION_FAILED)")
    })
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        refreshTokenService.revoke(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private AuthResponse tokensFor(UserPrincipal principal, String refreshToken) {
        Map<String, Object> extraClaims = new HashMap<>();
        UUID userId = principal.getId();
        for (TokenClaimsContributor contributor : claimsContributors) {
            extraClaims.putAll(contributor.claimsFor(userId));
        }

        String token = jwtService.generateToken(principal, extraClaims);
        long expiresInSeconds = jwtService.getExpirationMillis() / 1000;
        return AuthResponse.of(token, expiresInSeconds, refreshToken, refreshTokenService.lifetime().toSeconds());
    }
}