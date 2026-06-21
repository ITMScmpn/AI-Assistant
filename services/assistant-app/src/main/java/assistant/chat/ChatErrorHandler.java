package assistant.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientResponseException;

/**
 * Maps exceptions to RFC 7807 {@link ProblemDetail}. Validation errors are already
 * mapped to 400 by Spring's default handler.
 * <ul>
 *   <li>{@link IllegalArgumentException} / {@link IllegalStateException} → 400</li>
 *   <li>{@link RestClientResponseException} → 502 (upstream HTTP error)</li>
 *   <li>{@link ToolExecutionException} → 502 (Spring AI wraps every MCP tool failure here)</li>
 *   <li>{@link RuntimeException} fallback → 500</li>
 * </ul>
 */
@RestControllerAdvice
class ChatErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatErrorHandler.class);

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    ProblemDetail onBadRequest(RuntimeException ex) {
        log.info("Bad request: {}", ex.toString());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setTitle("Invalid chat request");
        return pd;
    }

    @ExceptionHandler(RestClientResponseException.class)
    ProblemDetail onUpstreamHttp(RestClientResponseException ex) {
        log.warn("Upstream HTTP error: status={} body length={}",
                ex.getStatusCode(), ex.getResponseBodyAsString().length());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY,
                "An upstream service responded with " + ex.getStatusCode() + ".");
        pd.setTitle("Upstream service error");
        return pd;
    }

    @ExceptionHandler(ToolExecutionException.class)
    ProblemDetail onToolExecution(ToolExecutionException ex) {
        log.warn("MCP tool execution failed: {}", ex.toString());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY,
                "A tool invoked by the assistant failed. Check server logs for details.");
        pd.setTitle("Tool invocation error");
        return pd;
    }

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
