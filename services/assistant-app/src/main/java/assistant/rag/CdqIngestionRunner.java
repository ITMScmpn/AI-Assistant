package assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Idempotent ingest of the CDQ Fraud Guard snapshot into pgvector at startup.
 * Skips re-ingest when chunks tagged with the configured {@code source} already exist.
 */
@Component
class CdqIngestionRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CdqIngestionRunner.class);

    /** Stable identifier of this knowledge source — used for idempotency check and provenance. */
    static final String SOURCE = "cdq-fraud-guard.md";

    private final VectorStore vectorStore;
    private final RagProperties props;

    CdqIngestionRunner(VectorStore vectorStore, RagProperties props) {
        this.vectorStore = vectorStore;
        this.props = props;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) throws IOException {
        if (alreadyIngested()) {
            log.info("CDQ knowledge already present in vector store — skipping ingest");
            return;
        }

        String text = props.knowledgePath().getContentAsString(StandardCharsets.UTF_8);
        Document raw = new Document(text, Map.of("source", SOURCE));

        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(props.chunkSize())
                .withMinChunkSizeChars(350)
                .withMinChunkLengthToEmbed(5)
                .withMaxNumChunks(10_000)
                .withKeepSeparator(true)
                .build();

        List<Document> chunks = splitter.apply(List.of(raw));
        for (int i = 0; i < chunks.size(); i++) {
            chunks.get(i).getMetadata().putIfAbsent("chunkIndex", i);
            chunks.get(i).getMetadata().putIfAbsent("source", SOURCE);
        }

        vectorStore.add(chunks);
        log.info("Ingested {} chunks from {} into vector store", chunks.size(), SOURCE);
    }

    private boolean alreadyIngested() {
        var request = SearchRequest.builder()
                .query("CDQ Fraud Guard")
                .topK(1)
                .filterExpression("source == '" + SOURCE + "'")
                .build();
        try {
            return !vectorStore.similaritySearch(request).isEmpty();
        } catch (RuntimeException ex) {
            log.warn("Idempotency probe failed ({}); proceeding with ingest", ex.toString());
            return false;
        }
    }
}
