package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class ActiveInvitationCodesLogJobTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    @Mock
    private InvitationCodeRepository invitationCodeRepository;

    @Test
    @DisplayName("logActiveInvitationCodes: рахує активні коди на поточний момент і більше нічого не робить")
    void logActiveInvitationCodes_ShouldCountActiveCodesAtCurrentMoment() {
        var job = new ActiveInvitationCodesLogJob(invitationCodeRepository, Clock.fixed(NOW, ZoneOffset.UTC));

        job.logActiveInvitationCodes();

        verify(invitationCodeRepository).countActive(NOW);
        verifyNoMoreInteractions(invitationCodeRepository);
    }
}
