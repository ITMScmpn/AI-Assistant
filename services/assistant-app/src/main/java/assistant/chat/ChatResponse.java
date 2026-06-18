package assistant.chat;
import java.util.List;
/**
 * Outbound chat response.
 *
 * @param answer    natural-language answer produced by the LLM
 * @param toolsUsed names of MCP tools invoked while producing the answer (may be empty)
 */
public record ChatResponse(String answer, List<String> toolsUsed) {
}
