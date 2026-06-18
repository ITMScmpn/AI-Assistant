package assistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the AI Assistant application.
 * <p>
 * Wires together: Spring AI {@code ChatClient} (Ollama / qwen3:4b),
 * pgvector RAG retriever, and MCP clients ({@code countries}, {@code weather}).
 * <p>
 * {@code @EnableScheduling} powers {@link assistant.llm.McpKeepAlive}, whose
 * periodic ping keeps the MCP SSE TCP streams from being idle-killed by
 * NAT/podman networking layers between tool calls.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class AssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantApplication.class, args);
    }
}
