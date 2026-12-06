package genius.project.orchestrate.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.NonNull;

@Schema(description = "Refresh token issued by login or a previous refresh")
public record RefreshTokenRequest(

        @Schema(description = "Opaque refresh token", example = "q3J0dG9rZW4tZXhhbXBsZS12YWx1ZS0zMi1ieXRlcw",
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "refreshToken must not be blank")
        String refreshToken
) {

    @Override
    public @NonNull String toString() {
        return "RefreshTokenRequest[refreshToken=***]";
    }
}
