package genius.project.orchestrate;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Зупиняє старт застосунку без явно заданого профілю. Базовий профіль містить лише спільні
 * властивості, а налаштування середовища (база, секрети, логування SQL) — у {@code dev} або {@code prod};
 * без профілю застосунок міг би піднятися з невідповідною конфігурацією й виглядати робочим.
 *
 * <p>Профіль задається змінною {@code SPRING_PROFILES_ACTIVE} або аргументом
 * {@code --spring.profiles.active}. Подія обробляється після завантаження конфігураційних файлів,
 * тож профіль, увімкнений будь-яким штатним способом, уже видно в оточенні.
 */
class RequiredProfileListener implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        check(event.getEnvironment());
    }

    static void check(ConfigurableEnvironment environment) {
        if (environment.getActiveProfiles().length == 0) {
            throw new IllegalStateException(
                    "Не задано профіль Spring. Запустіть з SPRING_PROFILES_ACTIVE=dev (локально) "
                            + "або SPRING_PROFILES_ACTIVE=prod (робоче середовище), "
                            + "наприклад: ./gradlew bootRun --args='--spring.profiles.active=dev'");
        }
    }
}
