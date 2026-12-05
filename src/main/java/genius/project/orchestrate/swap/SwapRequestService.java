package genius.project.orchestrate.swap;

import genius.project.orchestrate.swap.dto.SwapRequestRequest;
import genius.project.orchestrate.swap.dto.SwapRequestResponse;
import genius.project.orchestrate.swap.dto.SwapRequestStatusRequest;
import genius.project.orchestrate.swap.dto.SwapRequestSummaryResponse;
import genius.project.orchestrate.swap.dto.SwapRequestUpdateRequest;

import java.util.List;
import java.util.UUID;

public interface SwapRequestService {

    List<SwapRequestResponse> getSwapRequests(UUID householdId, UUID choreId);

    List<SwapRequestResponse> getSwapRequests(UUID householdId, UUID choreId, SwapRequestStatus status);

    SwapRequestResponse getSwapRequest(UUID householdId, UUID choreId, UUID requestId);

    SwapRequestSummaryResponse getSummary(UUID householdId, UUID choreId);

    SwapRequestResponse createSwapRequest(UUID householdId, UUID choreId, SwapRequestRequest request);

    SwapRequestResponse updateSwapRequest(UUID householdId, UUID choreId, UUID requestId, SwapRequestUpdateRequest request);

    SwapRequestResponse respondToSwapRequest(UUID householdId, UUID choreId, UUID requestId, SwapRequestStatusRequest request);

    void deleteSwapRequest(UUID householdId, UUID choreId, UUID requestId);
}
