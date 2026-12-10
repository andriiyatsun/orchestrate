package genius.project.orchestrate.user;

import java.util.EnumSet;
import java.util.Set;

public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;
    public static final int MAX_INPUT_LENGTH = 128;
    public static final String RULES_MESSAGE = "Пароль має містити від 8 до 64 символів, літеру, цифру та спеціальний символ";

    public enum Rule {
        LENGTH,
        LETTER,
        DIGIT,
        SPECIAL
    }

    private PasswordPolicy() {
    }

    public static Set<Rule> satisfiedRules(String password) {
        Set<Rule> satisfied = EnumSet.noneOf(Rule.class);
        if (password == null) {
            return satisfied;
        }
        int length = password.codePointCount(0, password.length());
        if (length >= MIN_LENGTH && length <= MAX_LENGTH) {
            satisfied.add(Rule.LENGTH);
        }
        password.codePoints().forEach(codePoint -> {
            if (Character.isLetter(codePoint)) {
                satisfied.add(Rule.LETTER);
            } else if (Character.isDigit(codePoint)) {
                satisfied.add(Rule.DIGIT);
            } else if (!Character.isWhitespace(codePoint)) {
                satisfied.add(Rule.SPECIAL);
            }
        });
        return satisfied;
    }

    public static boolean isSatisfiedBy(String password) {
        return satisfiedRules(password).size() == Rule.values().length;
    }
}
