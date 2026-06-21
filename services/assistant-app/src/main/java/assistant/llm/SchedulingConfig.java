package assistant.llm;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activates Spring's scheduling infrastructure for {@link McpKeepAlive}.
 * <p>
 * Wrapped in a separate {@code @Configuration} (instead of put on the main
 * application class) so integration tests can opt out by setting
 * {@code app.scheduling.enabled=false} — keeps test logs free of spurious
 * "keep-alive ping FAILED" WARNs from MCP clients that aren't wired in IT.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
