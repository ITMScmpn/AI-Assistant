package assistant.llm;

import io.modelcontextprotocol.client.McpSyncClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Periodic {@code ping} of every {@link McpSyncClient} to keep the SSE TCP
 * stream warm and the server-side session in its active map.
 * <p>
 * Why: an idle MCP connection in a containerised setup (rootless podman,
 * netavark/pasta, corporate NAT, AWS NLB, …) gets its TCP socket dropped after
 * 2–5 minutes of silence. The MCP Java SDK opens the SSE stream once at
 * startup and never reconnects: the next {@code tools/call} POST then arrives
 * with a {@code sessionId} the server has long forgotten and gets a 404
 * {@code "Session not found"}. Pinging every 60 s keeps us safely below any
 * plausible idle-cut threshold and surfaces breakage <em>before</em> the user
 * hits enter.
 * <p>
 * <strong>No auto-recovery</strong>: when a ping fails we only log. The MCP
 * Java SDK 2.0.0 offers no way to safely recreate a {@link McpSyncClient}
 * after its transport dies (see in-method comment). An earlier version tried
 * {@code closeGracefully() + initialize()} on every client; that cascaded the
 * "Client failed to initialize" terminal state to previously-healthy clients
 * and was strictly worse than no recovery at all. If a ping permanently fails
 * the operator must restart {@code assistant-app}.
 */
@Component
class McpKeepAlive {

    private static final Logger log = LoggerFactory.getLogger(McpKeepAlive.class);

    /** 60 s — well under the lowest reasonable NAT/idle-TCP cut (~120 s). */
    private static final long PING_INTERVAL_MS = 60_000L;
    /** 30 s after boot: lets MCP handshake settle before we start pinging. */
    private static final long PING_INITIAL_DELAY_MS = 30_000L;

    private final List<McpSyncClient> clients;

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
                log.debug("MCP keep-alive ping ok server={} in {} ms",
                        serverName, System.currentTimeMillis() - start);
            } catch (Exception ex) {
                // Best-effort: log and move on. We deliberately do NOT try to
                // "recover" a failed client here. The MCP Java SDK 2.0.0 has no
                // safe way to recreate a McpSyncClient — calling closeGracefully()
                // + initialize() on the same instance leaves the LifecycleInitializer
                // in a terminal FAILED state (every subsequent call hangs 20s and
                // throws "Client failed to initialize ..."). Worse, a previous
                // attempt to "reinit all" cascaded that broken state to healthy
                // clients too. If a ping permanently fails the operator must
                // restart assistant-app (and the corresponding MCP server). This
                // is documented in services/mcp-weather/README.md.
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

