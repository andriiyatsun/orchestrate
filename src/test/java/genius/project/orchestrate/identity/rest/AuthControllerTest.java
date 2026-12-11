package genius.project.orchestrate.identity.rest;

import genius.project.orchestrate.identity.JwtService;
import genius.project.orchestrate.identity.JwtValidatorService;

import genius.project.orchestrate.common.exception.UnauthorizedException;
import genius.project.orchestrate.identity.RefreshTokens;
import genius.project.orchestrate.user.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @org.springframework.beans.factory.annotation.Value("${security.jwt.expiration-minutes}")
    long expirationMinutes;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthenticationManager authenticationManager;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private AuthenticationEntryPoint authenticationEntryPoint;

    @MockitoBean
    private RefreshTokens refreshTokens;

    @Test
    void login_withValidCredentials_returnsBearerToken() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), "alice@example.com", "Alice", "irrelevant", true);
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());

        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(jwtService.generateToken(eq(principal), any())).thenReturn("signed.jwt.token");
        when(jwtService.getExpirationMillis()).thenReturn(expirationMinutes * 60_000L);
        when(refreshTokens.issue(principal.getId())).thenReturn("opaque-refresh");
        when(refreshTokens.lifetime()).thenReturn(Duration.ofDays(14));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice@example.com","password":"correct-horse-battery-7"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("signed.jwt.token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(expirationMinutes * 60))
                .andExpect(jsonPath("$.refreshToken").value("opaque-refresh"))
                .andExpect(jsonPath("$.refreshExpiresIn").value(1_209_600));
    }

    @Test
    void refresh_withValidToken_returnsNewTokens() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), "alice@example.com", "Alice", null, true);
        when(refreshTokens.rotate("old-refresh"))
                .thenReturn(new RefreshTokens.Rotation(principal, "new-refresh"));
        when(refreshTokens.lifetime()).thenReturn(Duration.ofDays(14));
        when(jwtService.generateToken(eq(principal), any())).thenReturn("fresh.jwt.token");
        when(jwtService.getExpirationMillis()).thenReturn(300_000L);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"old-refresh"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("fresh.jwt.token"))
                .andExpect(jsonPath("$.refreshToken").value("new-refresh"));
    }

    @Test
    void refresh_withRejectedToken_returns401InvalidRefreshToken() throws Exception {
        when(refreshTokens.rotate("stale"))
                .thenThrow(new UnauthorizedException(RefreshTokens.INVALID_REFRESH_TOKEN, "invalid"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"stale"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void logout_revokesRefreshToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"to-revoke"}
                                """))
                .andExpect(status().isNoContent());

        verify(refreshTokens).revoke("to-revoke");
    }

    @Test
    void login_withInvalidCredentials_returns401WithProblemDetail() throws Exception {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("bad credentials"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice@example.com","password":"wrong"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void login_withBlankUsername_returns400ValidationFailed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"","password":"correct-horse-battery-7"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("username"))
                .andExpect(jsonPath("$.errors[0].code").value("NotBlank"));
    }

    @Test
    void login_withBlankPassword_returns400ValidationFailed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice@example.com","password":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    @Test
    void login_withMalformedBody_returns400MalformedRequestBody() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice@example.com","password":"x","unknownField":true}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST_BODY"));
    }

    @Test
    void login_withOverlongPassword_returns400ValidationFailed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice@example.com\",\"password\":\"" + "x".repeat(129) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value("Size"));
    }

    @Test
    void login_withOverlongUsername_returns400ValidationFailed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + "a".repeat(250) + "@x.io\",\"password\":\"correct-horse-battery-7\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("username"));
    }
}
