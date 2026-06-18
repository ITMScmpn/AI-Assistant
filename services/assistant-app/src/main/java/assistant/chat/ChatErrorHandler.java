package assistant.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps unexpected exceptions to RFC 7807 {@link ProblemDetail} responses.
 * <p>
 * Validation errors (400) are handled by Spring's default
 * {@code MethodArgumentNotValidException} → {@code ProblemDetail} mapping out of the box;
 * we only need to cover unanticipated 5xx cases here.
 */
@RestControllerAdvice
class ChatErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatErrorHandler.class);

    @ExceptionHandler(RuntimeException.class)
    ProblemDetail onRuntime(RuntimeException ex) {
        log.error("Unhandled runtime exception while processing chat request", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "The assistant could not process your request. Check server logs for details."
        );
        pd.setTitle("Assistant error");
        return pd;
    }
}

