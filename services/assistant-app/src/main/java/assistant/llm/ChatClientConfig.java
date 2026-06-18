package assistant.llm;

import assistant.rag.RagProperties;
import io.modelcontextprotocol.client.McpSyncClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Wires the application-wide {@link ChatClient} bean.
 * <ul>
 *   <li>System prompt loaded from {@code prompts/system.st} via the
 *       {@link ChatClient.Builder#defaultSystem(Resource, java.nio.charset.Charset)} overload
 *       introduced in Spring AI 2.0.0 (no manual I/O).</li>
 *   <li>RAG via {@link RetrievalAugmentationAdvisor} backed by a {@link VectorStoreDocumentRetriever}
 *       — Spring AI 2.0.0 idiomatic replacement for the legacy {@code QuestionAnswerAdvisor}.</li>
 *   <li>MCP tool callbacks ({@code countries} + {@code weather}) registered through
 *       {@link ChatClient.Builder#defaultTools(Object...)} — the non-deprecated entry point
 *       in 2.0.0 (every {@code defaultToolCallbacks} overload is {@code @Deprecated since 2.0.0}).
 *       The LLM picks the tool by description; we don't filter on the application side.</li>
 *   <li>Each MCP callback wrapped via {@link ToolUsageRecorder#wrap(ToolCallback)} so
 *       {@link assistant.chat.ChatService} can surface the list of tools the LLM invoked
 *       in a given turn.</li>
 * </ul>
 */
@Configuration
class ChatClientConfig {

    private static final Logger log = LoggerFactory.getLogger(ChatClientConfig.class);

    @Bean
    ChatClient chatClient(
            ChatClient.Builder builder,
            VectorStore vectorStore,
            RagProperties ragProps,
            List<McpSyncClient> mcpSyncClients,
            @Value("classpath:/prompts/system.st") Resource systemPrompt
    ) {
        // RAG advisor: top-K similarity search before each LLM call. Tunable via app.rag.top-k.
        //
        // `allowEmptyContext(true)` is critical: the default ContextualQueryAugmenter
        // short-circuits with "The provided context does not contain information about X"
        // whenever the retriever returns zero documents — which is true for *every*
        // off-topic question (countries, weather, anything outside the CDQ corpus).
        // With that flag, an empty retrieval no longer hijacks the response and the
        // LLM is free to fall back to its MCP tools or general knowledge.
        RetrievalAugmentationAdvisor ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(ragProps.topK())
                        .build())
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .allowEmptyContext(true)
                        .build())
                .build();

        ChatClient.Builder b = builder
                .defaultSystem(systemPrompt, StandardCharsets.UTF_8)
                .defaultAdvisors(ragAdvisor);
        log.info("ChatClient wired: RAG topK={}, MCP clients={}", ragProps.topK(), mcpSyncClients.size());

        // MCP tool callbacks — empty when MCP is disabled (e.g. integration tests with
        // `spring.ai.mcp.client.enabled=false`). Wrap each callback so ToolUsageRecorder
        // can report which tools the LLM invoked per turn.
        if (!mcpSyncClients.isEmpty()) {
            ToolCallback[] raw = SyncMcpToolCallbackProvider.builder()
                    .mcpClients(mcpSyncClients)
                    .build()
                    .getToolCallbacks();
            ToolCallback[] recorded = Arrays.stream(raw)
                    .map(ToolUsageRecorder::wrap)
                    .toArray(ToolCallback[]::new);
            b = b.defaultTools((Object[]) recorded);
            if (log.isInfoEnabled()) {
                log.info("Registered {} MCP tool(s): {}",
                        recorded.length,
                        Arrays.stream(raw).map(t -> t.getToolDefinition().name()).toList());
            }
        } else {
            log.warn("No MCP clients available — LLM will have no tool callbacks");
        }
        return b.build();
    }
}
