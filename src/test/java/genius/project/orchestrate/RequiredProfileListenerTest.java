package genius.project.orchestrate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class RequiredProfileListenerTest {

    @Test
    @DisplayName("без активного профілю старт зупиняється з підказкою, як задати профіль")
    void failsWithoutActiveProfile() {
        MockEnvironment environment = new MockEnvironment();

        assertThatIllegalStateException()
                .isThrownBy(() -> RequiredProfileListener.check(environment))
                .withMessageContaining("SPRING_PROFILES_ACTIVE");
    }

    @Test
    @DisplayName("профіль за замовчуванням не вважається явно заданим")
    void defaultProfileIsNotEnough() {
        MockEnvironment environment = new MockEnvironment();
        environment.setDefaultProfiles("default");

        assertThatIllegalStateException().isThrownBy(() -> RequiredProfileListener.check(environment));
    }

    @Test
    @DisplayName("з активним профілем dev або prod старт продовжується")
    void passesWithActiveProfile() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatCode(() -> RequiredProfileListener.check(dev)).doesNotThrowAnyException();
        assertThatCode(() -> RequiredProfileListener.check(prod)).doesNotThrowAnyException();
    }
}
