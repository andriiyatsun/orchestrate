package genius.project.orchestrate.user;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

@Schema(description = "Користувач для відображення: ідентифікатор та ім'я")
public record UserSummary(
        @Schema(description = "Ідентифікатор користувача", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID id,
        @Schema(description = "Ім'я для відображення", example = "Анна Петренко")
        String displayName
) {

    public static @Nullable UserSummary of(@Nullable UUID id, Map<UUID, String> displayNames) {
        return id == null ? null : new UserSummary(id, displayNames.get(id));
    }
}
