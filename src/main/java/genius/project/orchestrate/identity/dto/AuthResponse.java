package genius.project.orchestrate.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.NonNull;

@Schema(description = "Видані access- та refresh-токени")
public record AuthResponse(

        @Schema(description = "Підписаний JWT access-токен", example = "eyJhbGciOiJIUzM4NCJ9...")
        String accessToken,

        @Schema(description = "Тип токена за RFC 6750", example = "Bearer")
        String tokenType,

        @Schema(description = "Термін дії access-токена в секундах", example = "300")
        long expiresIn,

        @Schema(description = "Непрозорий refresh-токен для POST /api/v1/auth/refresh",
                example = "q3J0dG9rZW4tZXhhbXBsZS12YWx1ZS0zMi1ieXRlcw")
        String refreshToken,

        @Schema(description = "Термін дії refresh-токена в секундах", example = "1209600")
        long refreshExpiresIn
) {

    public static AuthResponse of(String token, long expiresIn, String refreshToken, long refreshExpiresIn) {
        return new AuthResponse(token, "Bearer", expiresIn, refreshToken, refreshExpiresIn);
    }

    @Override
    public @NonNull String toString() {
        return "AuthResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn + ", refreshExpiresIn="
                + refreshExpiresIn + "]";
    }
}
