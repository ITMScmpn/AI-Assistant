package assistant.chat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice-style test for {@link ChatController} + {@link ChatErrorHandler}.
 * Spring Boot 4 removed {@code @WebMvcTest}, so we wire MockMvc by hand.
 */
class ChatControllerTest {

    private ChatService chatService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ChatController(chatService))
                .setControllerAdvice(new ChatErrorHandler())
                .build();
    }

    @Test
    void returnsAnswerForValidRequest() throws Exception {
        given(chatService.answer(eq("hi")))
                .willReturn(new ChatResponse("hello there", List.of("countries.getCountryByName")));

        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("hello there"))
                .andExpect(jsonPath("$.toolsUsed").isArray())
                .andExpect(jsonPath("$.toolsUsed[0]").value("countries.getCountryByName"));
    }

    @Test
    void rejectsBlankMessageWith400() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"   "}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMissingBodyWith400() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mapsGenericRuntimeExceptionTo500ProblemDetail() throws Exception {
        given(chatService.answer(anyString())).willThrow(new RuntimeException("LLM down"));

        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Assistant error"));
    }

    @Test
    void mapsIllegalArgumentTo400ProblemDetail() throws Exception {
        given(chatService.answer(anyString())).willThrow(new IllegalArgumentException("bad arg"));

        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid chat request"));
    }

    @Test
    void mapsUpstreamHttpErrorTo502ProblemDetail() throws Exception {
        given(chatService.answer(anyString())).willThrow(
                new RestClientResponseException("upstream 503", 503, "Service Unavailable", null, null, null));

        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.title").value("Upstream service error"));
    }

    @Test
    void mapsToolExecutionExceptionTo502ProblemDetail() throws Exception {
        ToolDefinition def = mock(ToolDefinition.class);
        given(def.name()).willReturn("weather_get_current");
        given(chatService.answer(anyString())).willThrow(
                new ToolExecutionException(def, new RuntimeException("MCP transport broken")));

        mockMvc.perform(post("/api/chat")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.title").value("Tool invocation error"));
    }
}
