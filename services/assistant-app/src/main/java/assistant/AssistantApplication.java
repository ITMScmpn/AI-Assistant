package assistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point — wires Spring AI {@code ChatClient} (Ollama / qwen3:4b),
 * pgvector RAG retriever, and MCP clients ({@code countries}, {@code weather}).
 * Scheduling for {@link assistant.llm.McpKeepAlive} is opted-in by
 * {@link assistant.llm.SchedulingConfig}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantApplication.class, args);
    }
}
