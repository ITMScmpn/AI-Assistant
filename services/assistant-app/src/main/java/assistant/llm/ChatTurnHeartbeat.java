package assistant.llm;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Periodic INFO heartbeat for long-running chat turns — proves the call is still
 * in flight when {@code qwen3:4b-instruct} on CPU spends minutes inside
 * {@code chatClient.call()} with no other log output.
 * <p>
 * Use with try-with-resources to guarantee cancellation on every exit path:
 * <pre>{@code try (var tick = heartbeat.track()) { ... }}</pre>
 */
@Component
public class ChatTurnHeartbeat {

    private static final Logger log = LoggerFactory.getLogger(ChatTurnHeartbeat.class);

    private static final long DEFAULT_PERIOD_SECONDS = 10L;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "chat-heartbeat");
        t.setDaemon(true);
        return t;
    });

    public Tick track() {
        return track(DEFAULT_PERIOD_SECONDS);
    }

    public Tick track(long periodSeconds) {
        AtomicInteger ticks = new AtomicInteger();
        ScheduledFuture<?> handle = scheduler.scheduleAtFixedRate(
                () -> log.info("chat turn HEARTBEAT alive for {}s (waiting on Ollama / MCP tool round-trip)",
                        ticks.incrementAndGet() * periodSeconds),
                periodSeconds, periodSeconds, TimeUnit.SECONDS);
        return new Tick(handle);
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }

    /** AutoCloseable handle — cancel on close (idempotent). */
    public static final class Tick implements AutoCloseable {
        private final ScheduledFuture<?> handle;

        private Tick(ScheduledFuture<?> handle) {
            this.handle = handle;
        }

        @Override
        public void close() {
            handle.cancel(false);
        }
    }
}
