package assistant.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Inbound chat request.
 *
 * @param message        the user's message; non-blank, capped at 4 000 chars to bound prompt size
 * @param conversationId optional client-supplied id; reserved for future memory feature
 *                       (out-of-scope per task description, but accepted for forward-compat)
 */
public record ChatRequest(
        @NotBlank @Size(max = 4000) String message,
        String conversationId
) {
}

