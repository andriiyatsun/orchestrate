package genius.project.orchestrate.household.dto;

import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

@Schema(description = "Зведення прав усіх учасників домогосподарства")
public record HouseholdPermissionsResponse(
        @Schema(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
        UUID householdId,

        @Schema(description = "Власник")
        UserSummary owner,

        @Schema(description = "Учасники та їхні права, відсортовані за часом приєднання")
        List<MembershipResponse> members
) {
    /** Зведення з готових відповідей сервісу: дім і вже відсортовані учасники. */
    public static HouseholdPermissionsResponse from(HouseholdResponse household, List<MembershipResponse> members) {
        return new HouseholdPermissionsResponse(household.id(), household.owner(), members);
    }
}
