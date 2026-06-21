package assistant.chat;

import assistant.llm.ChatTurnHeartbeat;
import assistant.llm.ToolUsageRecorder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

/**
 * Unit test for {@link ChatService}. Hand-stubs the {@code ChatClient} fluent chain;
 * uses a real {@link ChatTurnHeartbeat} (cheap, single daemon thread; shut down per test).
 */
class ChatServiceTest {

    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.CallResponseSpec callSpec;
    private ChatTurnHeartbeat heartbeat;
    private ChatService service;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class);
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        callSpec = mock(ChatClient.CallResponseSpec.class);
        given(chatClient.prompt()).willReturn(requestSpec);
        given(requestSpec.user(anyString())).willReturn(requestSpec);
        given(requestSpec.call()).willReturn(callSpec);
        heartbeat = new ChatTurnHeartbeat();
        service = new ChatService(chatClient, heartbeat);
        // Defensive: prior test may have left ThreadLocal state.
        ToolUsageRecorder.drain();
    }

    @AfterEach
    void tearDown() {
        ToolUsageRecorder.drain();
        heartbeat.shutdown();
    }

    @Test
    void returnsAnswerAndDrainsRecordedTools() {
        ToolCallback wrapped = ToolUsageRecorder.wrap(stubCallback("countries_getCountryByName"));
        // Simulate the LLM invoking the wrapped MCP tool during .content() resolution.
        given(callSpec.content()).willAnswer(invocation -> {
            wrapped.call("{}");
            return "Berlin";
        });

        ChatResponse response = service.answer("What is the capital of Germany?");

        assertThat(response.answer()).isEqualTo("Berlin");
        assertThat(response.toolsUsed()).containsExactly("countries_getCountryByName");
    }

    @Test
    void drainsRecorderBeforeNextCallSoToolsDoNotLeakBetweenTurns() {
        ToolCallback wrapped = ToolUsageRecorder.wrap(stubCallback("countries_getCountryByName"));
        // First turn invokes a tool.
        given(callSpec.content()).willAnswer(invocation -> {
            wrapped.call("{}");
            return "Berlin";
        });
        service.answer("first");

        // Second turn invokes none — must NOT see the previous tool name.
        given(callSpec.content()).willReturn("plain answer");
        ChatResponse second = service.answer("second");

        assertThat(second.toolsUsed()).isEmpty();
    }

    @Test
    void propagatesRuntimeExceptionAndClearsRecorder() {
        ToolCallback wrapped = ToolUsageRecorder.wrap(stubCallback("countries_getCountryByName"));
        given(callSpec.content()).willAnswer(invocation -> {
            wrapped.call("{}");                    // tool recorded
            throw new IllegalStateException("LLM exploded");
        });

        assertThatThrownBy(() -> service.answer("boom"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("LLM exploded");

        // Recorder must be drained on failure too — next turn starts clean.
        assertThat(ToolUsageRecorder.drain()).isEmpty();
    }

    private static ToolCallback stubCallback(String name) {
        ToolCallback cb = mock(ToolCallback.class);
        ToolDefinition def = mock(ToolDefinition.class);
        given(def.name()).willReturn(name);
        given(cb.getToolDefinition()).willReturn(def);
        given(cb.getToolMetadata()).willReturn(mock(ToolMetadata.class));
        willAnswer(invocation -> "{}").given(cb).call(anyString());
        return cb;
    }
}
