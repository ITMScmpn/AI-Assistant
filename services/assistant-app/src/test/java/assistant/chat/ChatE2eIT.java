package assistant.chat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Opt-in end-to-end smoke test against a running Ollama instance.
 * <p>
 * Activated by environment variable {@code E2E_OLLAMA=true} (set automatically by the
 * {@code e2eTest} Gradle task) — without it the test is skipped, which keeps regular
 * {@code gradle test} runs hermetic.
 * <p>
 * Prerequisites when running:
 * <ul>
 *   <li>{@code ollama serve} reachable at {@code OLLAMA_BASE_URL} (default {@code http://localhost:11434}),</li>
 *   <li>models {@code qwen3:4b} and {@code nomic-embed-text} pulled,</li>
 *   <li>pgvector reachable on {@code localhost:5432} (start it with {@code docker compose up -d pgvector}).</li>
 * </ul>
 * MCP servers are NOT required — they may simply yield no callbacks. The test only
 * asserts the baseline pipeline (HTTP → ChatService → ChatClient → Ollama → JSON).
 * <p>
 * Spring Boot 4 removed {@code TestRestTemplate}; we use the Spring Framework
 * {@link RestClient} directly — same idiom we use in production code.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "E2E_OLLAMA", matches = "true")
class ChatE2eIT {

    @LocalServerPort
    int port;

    @Test
    void respondsToTrivialPrompt() {
        RestClient http = RestClient.create("http://localhost:" + port);

        ChatResponse response = http.post()
                .uri("/api/chat")
                .body(Map.of("message", "Reply with the single word: ready."))
                .retrieve()
                .body(ChatResponse.class);

        assertThat(response).isNotNull();
        assertThat(response.answer()).isNotBlank();
    }
}
