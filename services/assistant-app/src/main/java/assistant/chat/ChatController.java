package assistant.chat;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chat HTTP entry point — thin: validate, delegate to {@link ChatService}, return DTO. */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * Send a single chat turn to the assistant.
     * <pre>
     * Request : POST /api/chat
     *           {"message": "What is the capital of Germany?"}
     *
     * Response: 200 OK
     *           {"answer": "...", "toolsUsed": ["spring_ai_mcp_client_countries_getCountryByName"]}
     *
     * Errors  : 400 / 502 / 500 as RFC 7807 application/problem+json — see ChatErrorHandler.
     * </pre>
     */
    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        log.info("POST /api/chat received (len={} chars)", request.message().length());
        return chatService.answer(request.message());
    }
}
