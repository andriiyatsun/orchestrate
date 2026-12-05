package genius.project.orchestrate.swap.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/**
 * Тимчасовий обмін, який нічого не змінить: у вказаному циклі відповідальним за базовим порядком
 * є хтось третій, тож заміна жодного з учасників не спрацює.
 */
public class SwapHasNoEffectInCycleException extends BusinessRuleViolationException {

    public SwapHasNoEffectInCycleException(UUID choreId, int cycleNumber, UUID baseResponsibleUserId) {
        super("SWAP_HAS_NO_EFFECT_IN_CYCLE",
                "In cycle %d of chore '%s' the responsible user is '%s', so this swap changes nothing."
                        .formatted(cycleNumber, choreId, baseResponsibleUserId));
    }
}