package genius.project.orchestrate.user;

import genius.project.orchestrate.identity.web.RegistrationForm;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    @DisplayName("порожній пароль не виконує жодної умови")
    void emptyPassword_satisfiesNothing() {
        assertThat(PasswordPolicy.satisfiedRules("")).isEmpty();
        assertThat(PasswordPolicy.satisfiedRules(null)).isEmpty();
    }

    @Test
    @DisplayName("кожна умова рахується окремо")
    void rules_areCountedSeparately() {
        assertThat(PasswordPolicy.satisfiedRules("abc"))
                .containsExactly(PasswordPolicy.Rule.LETTER);
        assertThat(PasswordPolicy.satisfiedRules("abcdefgh"))
                .containsExactlyInAnyOrder(PasswordPolicy.Rule.LENGTH, PasswordPolicy.Rule.LETTER);
        assertThat(PasswordPolicy.satisfiedRules("abcdefg1"))
                .containsExactlyInAnyOrder(PasswordPolicy.Rule.LENGTH, PasswordPolicy.Rule.LETTER,
                        PasswordPolicy.Rule.DIGIT);
        assertThat(PasswordPolicy.satisfiedRules("abcdef1!"))
                .containsExactlyInAnyOrder(PasswordPolicy.Rule.values());
    }

    @Test
    @DisplayName("пробіл не вважається спеціальним символом")
    void whitespace_isNotSpecial() {
        assertThat(PasswordPolicy.satisfiedRules("abc def 12"))
                .doesNotContain(PasswordPolicy.Rule.SPECIAL);
    }

    @Test
    @DisplayName("кирилиця рахується як літера")
    void cyrillic_countsAsLetter() {
        assertThat(PasswordPolicy.isSatisfiedBy("пароль-2026")).isTrue();
    }

    @Test
    @DisplayName("межі довжини: 8 і 64 символи включно")
    void lengthBounds_areInclusive() {
        assertThat(PasswordPolicy.isSatisfiedBy("abcde1!x")).isTrue();
        assertThat(PasswordPolicy.isSatisfiedBy("abcd1!x")).isFalse();
        assertThat(PasswordPolicy.isSatisfiedBy("a1!" + "x".repeat(61))).isTrue();
        assertThat(PasswordPolicy.isSatisfiedBy("a1!" + "x".repeat(62))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password1", "password-only", "12345678!", "Ab1!"})
    @DisplayName("форма реєстрації відхиляє пароль, що не виконує всіх умов")
    void registrationForm_rejectsWeakPassword(String password) {
        Set<ConstraintViolation<RegistrationForm>> violations =
                validator.validate(new RegistrationForm("Анна", "anna@example.com", password));

        assertThat(violations)
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("password");
        assertThat(violations.iterator().next().getMessage()).isEqualTo(PasswordPolicy.RULES_MESSAGE);
    }

    @Test
    @DisplayName("форма реєстрації приймає пароль, що виконує всі умови")
    void registrationForm_acceptsStrongPassword() {
        assertThat(validator.validate(new RegistrationForm("Анна", "anna@example.com", "hello-world-7"))).isEmpty();
    }

    @Test
    @DisplayName("порожній пароль дає лише помилку обов'язковості")
    void blankPassword_reportsOnlyNotBlank() {
        Set<ConstraintViolation<RegistrationForm>> violations =
                validator.validate(new RegistrationForm("Анна", "anna@example.com", ""));

        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getMessage()).isEqualTo("Пароль є обов’язковим");
    }
}
