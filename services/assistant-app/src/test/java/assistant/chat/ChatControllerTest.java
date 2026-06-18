package assistant.chat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice-style unit test for {@link ChatController}.
 * <p>
 * Spring Boot 4.0 reorganized test infrastructure — {@code @WebMvcTest} was removed
 * from {@code spring-boot-test-autoconfigure}, so we wire MockMvc by hand via
 * {@link MockMvcBuilders#standaloneSetup}. This keeps the test framework-light and
 * independent of any Spring auto-configuration.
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
}
