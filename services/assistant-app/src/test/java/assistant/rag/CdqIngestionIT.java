package assistant.rag;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.model.ollama.autoconfigure.OllamaApiAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaChatAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaEmbeddingAutoConfiguration;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies idempotent CDQ ingest into a real pgvector container.
 * <p>
 * We replace the Ollama-backed {@link EmbeddingModel} with a deterministic in-memory fake
 * to keep the test fully self-contained (no Ollama required).
 * <p>
 * Runs under the {@code integrationTest} Gradle task (filter {@code *IT.class}).
 */
@Testcontainers
@SpringBootTest(classes = {
        assistant.AssistantApplication.class,
        CdqIngestionIT.FakeEmbeddingsConfig.class
})
@EnableAutoConfiguration(exclude = {
        OllamaApiAutoConfiguration.class,
        OllamaChatAutoConfiguration.class,
        OllamaEmbeddingAutoConfiguration.class
})
class CdqIngestionIT {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")
    ).withDatabaseName("vectordb").withUsername("postgres").withPassword("postgres");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry reg) {
        reg.add("spring.datasource.url", PG::getJdbcUrl);
        reg.add("spring.datasource.username", PG::getUsername);
        reg.add("spring.datasource.password", PG::getPassword);
        // MCP clients are not under test here — disable to avoid attempting SSE connections.
        reg.add("spring.ai.mcp.client.enabled", () -> "false");
    }

    @Autowired
    VectorStore vectorStore;

    @Test
    void ingestsCdqSnapshotAndIsRetrievable() {
        var hits = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query("What is CDQ Fraud Guard?")
                        .topK(4)
                        .filterExpression("source == '" + CdqIngestionRunner.SOURCE + "'")
                        .build()
        );

        assertThat(hits)
                .as("RAG retriever should return CDQ chunks for an on-topic query")
                .isNotEmpty();
        assertThat(hits.getFirst().getText().toLowerCase())
                .contains("cdq");
    }

    /**
     * Deterministic dimension-768 embeddings derived from the input hash.
     * Good enough for cosine ordering smoke-tests; not a quality benchmark.
     * <p>
     * Also stubs {@link ChatModel} — required because {@code ChatClientConfig} builds a
     * real {@code ChatClient} that the Spring AI auto-config wires from a {@code ChatModel}.
     * The mock is never invoked (we only exercise the RAG ingestion path here).
     */
    @TestConfiguration
    static class FakeEmbeddingsConfig {

        @Bean
        @Primary
        EmbeddingModel fakeEmbeddingModel() {
            return new FakeEmbeddingModel(768);
        }

        @Bean
        @Primary
        ChatModel fakeChatModel() {
            return Mockito.mock(ChatModel.class);
        }
    }

    static final class FakeEmbeddingModel implements EmbeddingModel {

        private final int dim;

        FakeEmbeddingModel(int dim) { this.dim = dim; }

        @Override
        public float[] embed(Document document) {
            String text = document.getText();
            return embed(text == null ? "" : text);
        }

        @Override
        public float[] embed(String text) {
            float[] v = new float[dim];
            int seed = (text == null ? 0 : text.hashCode());
            // Simple LCG to spread non-zero values; cosine distance becomes meaningful.
            int s = seed == 0 ? 1 : seed;
            for (int i = 0; i < dim; i++) {
                s = s * 1103515245 + 12345;
                v[i] = ((s >>> 16) & 0x7fff) / 32768.0f - 0.5f;
            }
            return v;
        }

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            List<Embedding> out = request.getInstructions().stream()
                    .map(this::embed)
                    .map(arr -> new Embedding(arr, 0))
                    .toList();
            return new EmbeddingResponse(out);
        }

        @Override
        public int dimensions() {
            return dim;
        }
    }
}
