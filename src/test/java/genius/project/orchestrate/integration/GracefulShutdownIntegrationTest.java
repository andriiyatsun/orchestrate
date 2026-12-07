package genius.project.orchestrate.integration;

import genius.project.orchestrate.OrchestrateApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє graceful shutdown на окремому екземплярі застосунку.
 * <p>Екземпляр піднімається вручну на випадковому порту з власним PostgreSQL, тому контексти інших
 * тестів не закриваються й не забруднюються.
 * <p>Сценарій: запит, що триває, отримує 200 після початку зупинки, а нові запити в цей момент уже не
 * приймаються. Час очікування береться з {@code server.shutdown} і
 * {@code spring.lifecycle.timeout-per-shutdown-phase} в {@code application.properties}.
 */
@Tag("integration")
class GracefulShutdownIntegrationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    /** Сигнали між тестом і тестовим контролером, який створює контейнер застосунку. */
    private static CountDownLatch requestStarted;
    private static CountDownLatch releaseRequest;

    private ConfigurableApplicationContext context;

    @BeforeEach
    void latches() {
        requestStarted = new CountDownLatch(1);
        releaseRequest = new CountDownLatch(1);
    }

    @AfterEach
    void stop() {
        releaseRequest.countDown();
        if (context != null && context.isActive()) {
            context.close();
        }
        if (POSTGRES.isRunning()) {
            POSTGRES.stop();
        }
    }

    @Test
    @DisplayName("запит, що триває, завершується з 200, а нові запити під час зупинки не приймаються")
    void runningRequestFinishesAndNewRequestsAreRefused() throws Exception {
        POSTGRES.start();
        int port = freePort();
        // Аргументи командного рядка мають вищий пріоритет за application.properties, тому
        // застосунок бере адресу й облікові дані контейнера, а не локальну базу.
        context = new SpringApplicationBuilder(OrchestrateApplication.class, SlowController.class)
                .sources(PermitSlowEndpoint.class)
                .run("--server.port=" + port,
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword());

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        URI slow = URI.create("http://localhost:" + port + "/__slow");
        AtomicReference<HttpResponse<String>> slowResponse = new AtomicReference<>();
        AtomicReference<Throwable> slowFailure = new AtomicReference<>();

        Thread request = new Thread(() -> {
            try {
                slowResponse.set(client.send(
                        HttpRequest.newBuilder(slow).timeout(Duration.ofSeconds(30)).build(),
                        HttpResponse.BodyHandlers.ofString()));
            } catch (Throwable error) {
                slowFailure.set(error);
            }
        });
        request.start();

        assertThat(requestStarted.await(20, TimeUnit.SECONDS)).isTrue();

        Thread shutdown = new Thread(context::close);
        shutdown.start();

        assertThat(waitUntilNewRequestsAreRefused(client, port)).isTrue();

        releaseRequest.countDown();
        request.join(Duration.ofSeconds(20).toMillis());
        shutdown.join(Duration.ofSeconds(30).toMillis());

        assertThat(slowFailure.get()).isNull();
        assertThat(slowResponse.get()).isNotNull();
        assertThat(slowResponse.get().statusCode()).isEqualTo(200);
        assertThat(shutdown.isAlive()).isFalse();
    }

    /** Дозволяє тестовий ендпоінт без автентифікації, не змінюючи решту ланцюга безпеки. */
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    static class PermitSlowEndpoint {

        @org.springframework.context.annotation.Bean
        @org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
        org.springframework.security.web.SecurityFilterChain slowEndpointChain(
                org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
            http.securityMatcher("/__slow")
                    .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .csrf(csrf -> csrf.disable());
            return http.build();
        }
    }
    /** Вільний порт, який застосунок займе під час старту. */
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    /** Чекає на подію «сервер перестав приймати нові з'єднання», без фіксованих пауз. */
    private boolean waitUntilNewRequestsAreRefused(HttpClient client, int port) {
        URI health = URI.create("http://localhost:" + port + "/actuator/health");
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(health).timeout(Duration.ofSeconds(2)).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 503 || response.statusCode() == 502) {
                    return true;
                }
            } catch (IOException refused) {
                return true;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /** Тестовий ендпоінт: сигналізує про початок і чекає, доки тест не відпустить запит. */
    @RestController
    static class SlowController {

        @GetMapping("/__slow")
        String slow() throws InterruptedException {
            requestStarted.countDown();
            releaseRequest.await(20, TimeUnit.SECONDS);
            return "done";
        }
    }
}