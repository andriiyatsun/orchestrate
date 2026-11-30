package genius.project.orchestrate.aianalysis.internal;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiConnectionProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
class GeminiClientConfiguration {

    @Bean
    Client googleGenAiClient(GoogleGenAiConnectionProperties connection,
                             @Value("${orchestrate.ai.timeout}") Duration timeout) {
        return Client.builder()
                .apiKey(connection.getApiKey())
                .httpOptions(httpOptions(timeout).build())
                .build();
    }

    static HttpOptions.Builder httpOptions(Duration timeout) {
        return HttpOptions.builder()
                .timeout(Math.toIntExact(timeout.toMillis()))
                .retryOptions(HttpRetryOptions.builder().attempts(2).build());
    }
}
