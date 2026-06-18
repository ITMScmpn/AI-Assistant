package assistant.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

/**
 * Type-safe binding of {@code app.rag.*} properties from {@code application.yml}.
 * <p>
 * Lives in {@code assistant.rag} (the only feature that consumes it) instead of a separate
 * {@code config} package — keeps the package-by-feature convention intact.
 *
 * @param knowledgePath classpath (or filesystem) location of the CDQ snapshot
 * @param chunkSize     token-based chunk size for {@code TokenTextSplitter}
 * @param topK          number of similar documents fetched by the RAG advisor
 */
@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(
        Resource knowledgePath,
        int chunkSize,
        int topK
) {
}

