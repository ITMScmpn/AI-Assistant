package assistant.llm;

import io.modelcontextprotocol.client.McpSyncClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Periodic {@code ping} of every {@link McpSyncClient} to keep the SSE TCP stream warm.
 * <p>
 * Idle MCP connections in containerised setups (NAT, podman/netavark, NLBs) get their
 * sockets dropped after 2–5 min of silence. The MCP Java SDK opens the SSE stream once
 * at startup and never reconnects — pinging every 60 s keeps the session alive.
 * <p>
 * Failures are logged only; the MCP Java SDK 2.0.0 has no safe in-process recovery
 * (recreating a {@code McpSyncClient} leaves the LifecycleInitializer in a terminal
 * FAILED state). If a ping permanently fails, restart the app.
 */
@Component
class McpKeepAlive {

    private static final Logger log = LoggerFactory.getLogger(McpKeepAlive.class);

    private static final long PING_INTERVAL_MS = 60_000L;
    private static final long PING_INITIAL_DELAY_MS = 30_000L;
    /** One INFO heartbeat per server every N successful pings (N×60 s). */
    private static final long SUCCESS_LOG_EVERY = 10L;

    private final List<McpSyncClient> clients;
    private final ConcurrentMap<String, AtomicLong> pingCounters = new ConcurrentHashMap<>();

    McpKeepAlive(List<McpSyncClient> clients) {
        this.clients = Objects.requireNonNull(clients, "clients");
    }

    @Scheduled(fixedDelay = PING_INTERVAL_MS, initialDelay = PING_INITIAL_DELAY_MS)
    void pingAll() {
        if (clients.isEmpty()) {
            return;
        }
        for (McpSyncClient client : clients) {
            String serverName = serverNameOf(client);
            try {
                long start = System.currentTimeMillis();
                client.ping();
                long durationMs = System.currentTimeMillis() - start;
                long count = pingCounters
                        .computeIfAbsent(serverName, k -> new AtomicLong())
                        .incrementAndGet();
                if (count == 1L || count % SUCCESS_LOG_EVERY == 0L) {
                    log.info("MCP keep-alive ping ok server={} in {} ms (count={})",
                            serverName, durationMs, count);
                } else {
                    log.debug("MCP keep-alive ping ok server={} in {} ms (count={})",
                            serverName, durationMs, count);
                }
            } catch (Exception ex) {
                log.warn("MCP keep-alive ping FAILED server={} cause={} (app restart may be required)",
                        serverName, ex.toString());
            }
        }
    }

    private static String serverNameOf(McpSyncClient client) {
        try {
            var info = client.getServerInfo();
            return info == null ? "?" : info.name();
        } catch (Exception ex) {
            return "?";
        }
    }
}
