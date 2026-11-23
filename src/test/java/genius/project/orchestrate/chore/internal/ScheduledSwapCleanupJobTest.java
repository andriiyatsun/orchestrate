package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduledSwapCleanupJobTest {

    @Mock
    private ScheduledSwapRepository scheduledSwapRepository;

    @InjectMocks
    private ScheduledSwapCleanupJob job;

    @Test
    @DisplayName("purgeExpiredScheduledSwaps: делегує видалення застарілих обмінів репозиторію")
    void purgeExpiredScheduledSwaps_ShouldDelegateToRepository() {
        when(scheduledSwapRepository.deleteAllExpired()).thenReturn(3);

        job.purgeExpiredScheduledSwaps();

        verify(scheduledSwapRepository).deleteAllExpired();
        verifyNoMoreInteractions(scheduledSwapRepository);
    }
}
