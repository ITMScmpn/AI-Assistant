package assistant.llm;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit test for the {@link ToolUsageRecorder} ThreadLocal + decorator pair.
 */
class ToolUsageRecorderTest {

    @AfterEach
    void clearThreadLocal() {
        ToolUsageRecorder.drain();
    }

    @Test
    void recordsToolNameOnEachInvocation() {
        ToolCallback wrapped = ToolUsageRecorder.wrap(stubCallback("countries_getCountryByName"));

        wrapped.call("{\"name\":\"Germany\"}");
        wrapped.call("{\"name\":\"Japan\"}");

        assertThat(ToolUsageRecorder.drain())
                .containsExactly("countries_getCountryByName", "countries_getCountryByName");
    }

    @Test
    void drainReturnsSnapshotAndClearsState() {
        ToolCallback wrapped = ToolUsageRecorder.wrap(stubCallback("weather_getCurrentWeather"));
        wrapped.call("{}");

        assertThat(ToolUsageRecorder.drain()).containsExactly("weather_getCurrentWeather");
        // Second drain on the same thread must be empty — proves the ThreadLocal got cleared.
        assertThat(ToolUsageRecorder.drain()).isEmpty();
    }

    @Test
    void propagatesDelegateExceptionButStillRecords() {
        ToolCallback delegate = stubCallback("countries_getCountryByName");
        willThrow(new IllegalStateException("upstream 500")).given(delegate).call(anyString());
        ToolCallback wrapped = ToolUsageRecorder.wrap(delegate);

        assertThatThrownBy(() -> wrapped.call("{}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("upstream 500");

        // Tool name is recorded BEFORE delegate is called, so failure must not hide it
        // — the operator wants to know which tool blew up.
        assertThat(ToolUsageRecorder.drain()).containsExactly("countries_getCountryByName");
    }

    @Test
    void delegatesToContextAwareOverload() {
        ToolCallback delegate = stubCallback("countries_getCountryByName");
        ToolContext ctx = new ToolContext(Map.of("k", "v"));
        ToolCallback wrapped = ToolUsageRecorder.wrap(delegate);

        wrapped.call("{}", ctx);

        verify(delegate).call("{}", ctx);
        assertThat(ToolUsageRecorder.drain()).containsExactly("countries_getCountryByName");
    }

    private static ToolCallback stubCallback(String name) {
        ToolCallback cb = mock(ToolCallback.class);
        ToolDefinition def = mock(ToolDefinition.class);
        given(def.name()).willReturn(name);
        given(cb.getToolDefinition()).willReturn(def);
        given(cb.getToolMetadata()).willReturn(mock(ToolMetadata.class));
        willAnswer(invocation -> "{}").given(cb).call(anyString());
        willAnswer(invocation -> "{}").given(cb).call(anyString(), any(ToolContext.class));
        return cb;
    }
}
