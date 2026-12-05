package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class InvitationCodeCleanupJobTest {

    private static final Instant NOW = Instant.parse("2026-11-23T12:00:00Z");

    @Mock
    private InvitationCodeRepository invitationCodeRepository;

    @Test
    @DisplayName("purgeExpiredInvitationCodes: видаляє коди, прострочені довше за період зберігання")
    void purgeExpiredInvitationCodes_ShouldDeleteCodesExpiredBeforeRetentionCutoff() {
        var job = new InvitationCodeCleanupJob(
                invitationCodeRepository, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofHours(24));

        job.purgeExpiredInvitationCodes();

        verify(invitationCodeRepository).deleteExpiredBefore(Instant.parse("2026-11-22T12:00:00Z"));
        verifyNoMoreInteractions(invitationCodeRepository);
    }

    @Test
    @DisplayName("purgeExpiredInvitationCodes: нульовий період зберігання видаляє всі прострочені коди")
    void purgeExpiredInvitationCodes_ShouldUseCurrentMomentWhenRetentionIsZero() {
        var job = new InvitationCodeCleanupJob(
                invitationCodeRepository, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ZERO);

        job.purgeExpiredInvitationCodes();

        verify(invitationCodeRepository).deleteExpiredBefore(NOW);
    }
}
