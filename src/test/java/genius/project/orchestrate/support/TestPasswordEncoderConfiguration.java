package genius.project.orchestrate.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Швидкий кодувальник паролів для тестів.
 * <p>Робочі параметри Argon2 (16 МіБ, 3 ітерації) дають ~100 мс на кожне хешування й перевірку, а
 * тести створюють користувачів та логіняться в кожному методі. Тут — ті самі 32 байти хешу, але
 * мінімальна вартість: алгоритм і формат {@code $argon2id$...} не змінюються, тому перевірки
 * паролів у тестах лишаються справжніми.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestPasswordEncoderConfiguration {

    private static final int SALT_LENGTH_BYTES = 16;
    private static final int HASH_LENGTH_BYTES = 32;
    private static final int PARALLELISM = 1;
    private static final int MEMORY_KIB = 1024;
    private static final int ITERATIONS = 1;

    @Bean
    @Primary
    PasswordEncoder testPasswordEncoder() {
        return new Argon2PasswordEncoder(
                SALT_LENGTH_BYTES,
                HASH_LENGTH_BYTES,
                PARALLELISM,
                MEMORY_KIB,
                ITERATIONS);
    }
}