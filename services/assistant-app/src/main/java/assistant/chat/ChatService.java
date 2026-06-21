package assistant.chat;

import assistant.llm.ChatTurnHeartbeat;
import assistant.llm.ToolUsageRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Thin orchestration layer over Spring AI's {@link ChatClient}: drains
 * {@link ToolUsageRecorder}, issues the synchronous call under a
 * {@link ChatTurnHeartbeat}, and returns answer + tool names.
 * RAG and MCP wiring live on the {@code ChatClient} bean in {@code llm/ChatClientConfig}.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatClient chatClient;
    private final ChatTurnHeartbeat heartbeat;

    public ChatService(ChatClient chatClient, ChatTurnHeartbeat heartbeat) {
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient");
        this.heartbeat = Objects.requireNonNull(heartbeat, "heartbeat");
    }

    public ChatResponse answer(String userMessage) {
        // Drain BEFORE the call so a previous unhandled exception doesn't leak names into this turn.
        ToolUsageRecorder.drain();
        long start = System.currentTimeMillis();
        log.info("chat turn START len={} chars", userMessage.length());
        try (var ignored = heartbeat.track()) {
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
        }
    }
}
