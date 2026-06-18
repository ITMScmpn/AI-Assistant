package assistant.chat;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chat HTTP entry point.
 * <p>
 * Intentionally thin — validation, delegation to {@link ChatService}, mapping to DTO.
 * Streaming endpoints, conversation memory and observability are deliberately out of scope.
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        // INFO so the operator can see requests arriving even with default log levels.
        log.info("POST /api/chat received (len={} chars)",
                request.message() == null ? 0 : request.message().length());
        return chatService.answer(request.message());
    }
}

