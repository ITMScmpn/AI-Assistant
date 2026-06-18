package assistant.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-request collector of MCP tool invocations.
 * <p>
 * {@link assistant.chat.ChatService} drains this on the same thread that issued
 * {@code chatClient.prompt().call()}, so the synchronous semantics hold. Switching to
 * {@code .stream()} would require pivoting to a Reactor {@code Context} — out of scope.
 * <p>
 * The {@link Recording} decorator (returned by {@link #wrap(ToolCallback)}) is the only
 * writer; clients only see {@link #drain()}.
 * <p>
 * <strong>No retry on failure</strong>: we deliberately do not attempt to recover
 * from a broken MCP transport here. See {@link McpKeepAlive} for the rationale —
 * MCP Java SDK 2.0.0 has no safe in-process recovery path and any attempt cascades
 * the breakage to healthy clients.
 */
public final class ToolUsageRecorder {

    private static final ThreadLocal<List<String>> CALLS = ThreadLocal.withInitial(ArrayList::new);

    private ToolUsageRecorder() {}

    /** Wrap an MCP {@link ToolCallback} so its name is recorded before delegation. */
    public static ToolCallback wrap(ToolCallback delegate) {
        return new Recording(delegate);
    }

    /** Returns a snapshot of recorded tool names and clears the thread-local in one go. */
    public static List<String> drain() {
        var snapshot = List.copyOf(CALLS.get());
        CALLS.remove();
        return snapshot;
    }

    /**
     * Decorator over a {@link ToolCallback} that records its name in the enclosing
     * thread-local before delegating. Internal detail of {@link ToolUsageRecorder}.
     */
    private static final class Recording implements ToolCallback {

        private static final Logger log = LoggerFactory.getLogger(Recording.class);

        private final ToolCallback delegate;

        Recording(ToolCallback delegate) {
            this.delegate = delegate;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public ToolMetadata getToolMetadata() {
            return delegate.getToolMetadata();
        }

        @Override
        public String call(String toolInput) {
            return invoke(toolInput, () -> delegate.call(toolInput));
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            return invoke(toolInput, () -> delegate.call(toolInput, toolContext));
        }

        /** Shared wrapper: records the tool name, logs entry/exit with timing. */
        private String invoke(String toolInput, java.util.function.Supplier<String> delegateCall) {
            String name = delegate.getToolDefinition().name();
            CALLS.get().add(name);
            long start = System.currentTimeMillis();
            log.info("MCP tool CALL  name={} inputLen={}", name, toolInput == null ? 0 : toolInput.length());
            try {
                String result = delegateCall.get();
                long took = System.currentTimeMillis() - start;
                log.info("MCP tool DONE  name={} in {} ms, outputLen={}",
                        name, took, result == null ? 0 : result.length());
                return result;
            } catch (RuntimeException ex) {
                long took = System.currentTimeMillis() - start;
                log.warn("MCP tool ERROR name={} after {} ms: {}", name, took, ex.toString());
                throw ex;
            }
        }
    }
}
