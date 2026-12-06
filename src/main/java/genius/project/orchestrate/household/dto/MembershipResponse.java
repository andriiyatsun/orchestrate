package genius.project.orchestrate.household.dto;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Участь користувача в домогосподарстві та його адміністративні права")
public record MembershipResponse(
        @Schema(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
        UUID householdId,

        @Schema(description = "Учасник")
        UserSummary user,

        @Schema(description = "Надані адміністративні права", example = "[\"CONFIRM_COMPLETIONS\"]")
        Set<MembershipPermission> permissions,

        @Schema(description = "Момент приєднання", example = "2026-10-05T10:20:00Z")
        Instant joinedAt
) {
    public static MembershipResponse from(Membership membership, Map<UUID, String> displayNames) {
        return new MembershipResponse(
                membership.householdId(),
                UserSummary.of(membership.userId(), displayNames),
                membership.permissions(),
                membership.joinedAt());
    }
}
