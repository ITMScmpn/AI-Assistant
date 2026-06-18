package assistant.chat;

import assistant.llm.ToolUsageRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thin orchestration layer over Spring AI's {@link ChatClient}.
 * <p>
 * Iteration 1: plain prompt → completion.
 * Iteration 2: RAG via {@code RetrievalAugmentationAdvisor} (transparent to this class).
 * Iteration 4: MCP tool callbacks (transparent to this class).
 * Iteration 5: surfaces the names of MCP tools picked by the LLM for the current turn.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    /**
     * Single-thread daemon scheduler dedicated to heartbeat logs that prove the
     * chat turn is still in flight (qwen3:4b on CPU with tool calling can spend
     * minutes inside ChatClient.call() with zero log output otherwise — making
     * it indistinguishable from a hang).
     */
    private static final ScheduledExecutorService HEARTBEAT = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "chat-heartbeat");
        t.setDaemon(true);
        return t;
    });

    private final ChatClient chatClient;

    public ChatService(ChatClient chatClient) {
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient");
    }

    /**
     * Send a single user message and return the LLM's textual answer
     * along with the list of MCP tools it invoked while producing it.
     * <p>
     * Synchronous on purpose — streaming is out of scope for the demo.
     */
    public ChatResponse answer(String userMessage) {
        // Drain BEFORE the call so a previous unhandled exception doesn't leak names
        // into the next conversation turn.
        ToolUsageRecorder.drain();
        long start = System.currentTimeMillis();
        // INFO (not DEBUG) so it's visible without changing log levels — chat turns are
        // low-frequency, high-signal events worth logging unconditionally in this demo.
        log.info("chat turn START len={} chars", userMessage.length());
        AtomicInteger ticks = new AtomicInteger();
        ScheduledFuture<?> heartbeat = HEARTBEAT.scheduleAtFixedRate(
                () -> log.info("chat turn HEARTBEAT alive for {}s (waiting on Ollama / MCP tool round-trip)",
                        ticks.incrementAndGet() * 10L),
                10, 10, TimeUnit.SECONDS);
        try {
            String content = chatClient.prompt()
                    .user(userMessage)
                    .call()
                    .content();
            List<String> tools = ToolUsageRecorder.drain();
            long took = System.currentTimeMillis() - start;
            log.info("chat turn DONE in {} ms, tools={}, answerLen={} chars",
                    took, tools, content == null ? 0 : content.length());
            return new ChatResponse(content, tools);
        } catch (RuntimeException ex) {
            long took = System.currentTimeMillis() - start;
            ToolUsageRecorder.drain();
            log.error("chat turn FAILED after {} ms: {}", took, ex.toString(), ex);
            throw ex;
        } finally {
            heartbeat.cancel(false);
        }
    }
}

