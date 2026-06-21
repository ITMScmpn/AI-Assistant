package assistant.chat;

import java.util.List;
import java.util.Objects;

/**
 * Outbound chat response.
 *
 * @param answer    natural-language answer produced by the LLM
 * @param toolsUsed names of MCP tools invoked while producing the answer (may be empty, never {@code null})
 */
public record ChatResponse(String answer, List<String> toolsUsed) {
    public ChatResponse {
        Objects.requireNonNull(toolsUsed, "toolsUsed");
        toolsUsed = List.copyOf(toolsUsed);
    }
}
