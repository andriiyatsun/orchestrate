package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChoreParticipantService {

    ParticipantResponse joinChore(UUID householdId, UUID choreId);

    ParticipantResponse addParticipant(UUID householdId, UUID choreId, UUID userId);

    void removeMember(UUID householdId, UUID choreId, UUID userId);

    List<ParticipantResponse> listParticipants(UUID householdId, UUID choreId);

    Optional<AssignmentResponse> getCurrentAssignment(UUID householdId, UUID choreId);
}