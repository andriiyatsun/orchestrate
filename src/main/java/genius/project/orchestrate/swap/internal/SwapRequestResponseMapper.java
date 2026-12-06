package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.swap.dto.SwapRequestResponse;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Component
public class SwapRequestResponseMapper {

    private final UserClient userClient;

    public SwapRequestResponseMapper(UserClient userClient) {
        this.userClient = userClient;
    }

    public SwapRequestResponse toResponse(SwapRequest request) {
        return toResponse(request, userClient.displayNamesOf(List.of(request.initiatorUserId(), request.receiverUserId())));
    }

    public List<SwapRequestResponse> toResponses(List<SwapRequest> requests) {
        Map<UUID, String> displayNames = userClient.displayNamesOf(requests.stream()
                .flatMap(request -> Stream.of(request.initiatorUserId(), request.receiverUserId()))
                .distinct()
                .toList());
        return requests.stream()
                .map(request -> toResponse(request, displayNames))
                .toList();
    }

    private static SwapRequestResponse toResponse(SwapRequest request, Map<UUID, String> displayNames) {
        return new SwapRequestResponse(
                request.id(),
                request.choreId(),
                UserSummary.of(request.initiatorUserId(), displayNames),
                UserSummary.of(request.receiverUserId(), displayNames),
                request.status(),
                request.swapType(),
                request.cycleNumber(),
                request.createdAt());
    }
}
