package genius.project.orchestrate.household.dto;

import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Код запрошення, за яким новий мешканець приєднується до домогосподарства")
public record InvitationCodeResponse(
        @Schema(description = "Значення коду (регістр не враховується)", example = "K7M2QX9P")
        String code,

        @Schema(description = "Домогосподарство, до якого веде код", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
        UUID householdId,

        @Schema(description = "Користувач, що створив код")
        UserSummary createdBy,

        @Schema(description = "Момент створення", example = "2026-10-05T10:15:30Z")
        Instant createdAt,

        @Schema(description = "Момент, після якого код недійсний (7 днів від створення)",
                example = "2026-10-12T10:15:30Z")
        Instant expiresAt
) {
    public static InvitationCodeResponse from(InvitationCode code, Map<UUID, String> displayNames) {
        return new InvitationCodeResponse(code.code(), code.householdId(),
                UserSummary.of(code.createdByUserId(), displayNames), code.createdAt(), code.expiresAt());
    }
}
