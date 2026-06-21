package assistant.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Inbound chat request — non-blank message, capped at 4 000 chars. */
public record ChatRequest(
        @NotBlank @Size(max = 4000) String message
) {
}
