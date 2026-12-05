package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;

import genius.project.orchestrate.swap.SwapRequestStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class PendingSwapRequestsLogJobTest {

    @Mock
    private SwapRequestRepository swapRequestRepository;

    @Test
    @DisplayName("logPendingSwapRequests: рахує запити зі статусом PENDING і більше нічого не робить")
    void logPendingSwapRequests_ShouldCountOnlyPendingRequests() {
        var job = new PendingSwapRequestsLogJob(swapRequestRepository);

        job.logPendingSwapRequests();

        verify(swapRequestRepository).countAllByStatus(SwapRequestStatus.PENDING);
        verifyNoMoreInteractions(swapRequestRepository);
    }
}
