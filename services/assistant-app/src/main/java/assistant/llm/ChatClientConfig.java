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
 * Wires the application-wide {@link ChatClient}: system prompt + RAG advisor + MCP tool callbacks.
 * Each MCP callback is wrapped via {@link ToolUsageRecorder#wrap(ToolCallback)} so
 * {@link assistant.chat.ChatService} can surface which tools the LLM invoked per turn.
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
        // allowEmptyContext(true) is critical: without it the default ContextualQueryAugmenter
        // hijacks every off-topic answer with "The provided context does not contain
        // information about X" whenever the retriever returns zero documents.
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

        if (!mcpSyncClients.isEmpty()) {
            ToolCallback[] raw = SyncMcpToolCallbackProvider.builder()
                    .mcpClients(mcpSyncClients)
                    .build()
                    .getToolCallbacks();
            ToolCallback[] recorded = Arrays.stream(raw)
                    .map(ToolUsageRecorder::wrap)
                    .toArray(ToolCallback[]::new);
            @SuppressWarnings("ConfusingArgumentToVarargsMethod")
            ChatClient.Builder withTools = b.defaultTools(recorded);
            b = withTools;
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
