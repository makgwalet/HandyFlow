package za.co.handyflow.platform.privacy.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Anthropic's Messages API. The key stays on the server (anthropic.api-key, from ANTHROPIC_API_KEY). Only {@link AiControls} calls this. */
@Slf4j
@Component
class AnthropicClient {

    static final String PROVIDER = "Anthropic", MODEL = "claude-sonnet-4-6";
    private static final int MAX_TOKENS = 1000;

    @Value("${anthropic.api-key:}")
    private String key;

    private final RestClient http;

    AnthropicClient() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(10));
        f.setReadTimeout(Duration.ofSeconds(60));
        http = RestClient.builder().baseUrl("https://api.anthropic.com/v1/messages").requestFactory(f).build();
    }

    /** Empty without a key, and when the call fails: the caller says that AI is not available right now. */
    @SuppressWarnings("unchecked")
    Optional<String> ask(String text) {
        if (key == null || key.isBlank()) { log.warn("[AI] anthropic.api-key is not set, so nothing was asked"); return Optional.empty(); }
        try {
            Map<String, Object> answer = http.post().header("x-api-key", key).header("anthropic-version", "2023-06-01").header("content-type", "application/json")
                    .body(Map.of("model", MODEL, "max_tokens", MAX_TOKENS, "messages", List.of(Map.of("role", "user", "content", text)))).retrieve().body(Map.class);
            List<Map<String, Object>> content = answer == null ? null : (List<Map<String, Object>>) answer.get("content");
            String said = content == null || content.isEmpty() ? null : (String) content.get(0).get("text");
            return said == null || said.isBlank() ? Optional.empty() : Optional.of(said);
        } catch (RuntimeException e) {
            log.error("[AI] the provider did not answer: {}", e.getClass().getSimpleName());   // its message could repeat the question
            return Optional.empty();
        }
    }
}
