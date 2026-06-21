package assistant.chat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Opt-in E2E smoke test against a running Ollama. Activated by env {@code E2E_OLLAMA=true}
 * (set by the {@code e2eTest} Gradle task). Requires Ollama with {@code qwen3:4b} and
 * {@code nomic-embed-text}, plus pgvector on {@code localhost:5432}. MCP servers optional.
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
