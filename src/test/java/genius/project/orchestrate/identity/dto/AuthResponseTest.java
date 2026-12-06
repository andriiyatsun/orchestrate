package genius.project.orchestrate.identity.dto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuthResponseTest {

    @Test
    void of_setsBearerTokenType() {
        AuthResponse response = AuthResponse.of("signed.jwt.token", 900, "opaque-refresh", 1_209_600);

        assertThat(response.accessToken()).isEqualTo("signed.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900);
        assertThat(response.refreshToken()).isEqualTo("opaque-refresh");
    }

    @Test
    void toString_hidesTokens() {
        AuthResponse response = AuthResponse.of("signed.jwt.token", 900, "opaque-refresh", 1_209_600);

        assertThat(response.toString()).doesNotContain("signed.jwt.token", "opaque-refresh");
    }
}