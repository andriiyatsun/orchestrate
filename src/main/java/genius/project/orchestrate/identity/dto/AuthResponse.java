package genius.project.orchestrate.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.NonNull;

@Schema(description = "Issued access and refresh tokens")
public record AuthResponse(

        @Schema(description = "Signed JWT access token", example = "eyJhbGciOiJIUzM4NCJ9...")
        String accessToken,

        @Schema(description = "Token type per RFC 6750", example = "Bearer")
        String tokenType,

        @Schema(description = "Access token lifetime in seconds", example = "300")
        long expiresIn,

        @Schema(description = "Opaque refresh token for POST /api/v1/auth/refresh",
                example = "q3J0dG9rZW4tZXhhbXBsZS12YWx1ZS0zMi1ieXRlcw")
        String refreshToken,

        @Schema(description = "Refresh token lifetime in seconds", example = "1209600")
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
