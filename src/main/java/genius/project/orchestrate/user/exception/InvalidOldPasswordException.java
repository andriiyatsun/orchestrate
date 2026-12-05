package genius.project.orchestrate.user.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** Старий пароль не збігається зі збереженим хешем; зміна пароля відхиляється. */
public class InvalidOldPasswordException extends BusinessRuleViolationException {

    public InvalidOldPasswordException(UUID userId) {
        super("INVALID_OLD_PASSWORD", "The old password of user '%s' is incorrect.".formatted(userId));
    }
}