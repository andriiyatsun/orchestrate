package genius.project.orchestrate.chore.dto;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreProposalStatus;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Пропозиція обов'язку від мешканця без права керувати обов'язками")
public record ChoreProposalResponse(
        UUID id,
        UUID householdId,
        UserSummary proposedBy,
        String name,
        String description,
        int recurrenceDays,
        boolean requiresConfirmation,
        ChoreDifficulty difficulty,
        ChoreProposalStatus status,
        Instant createdAt,
        UserSummary decidedBy,
        Instant decidedAt,
        UUID choreId
) {
}
