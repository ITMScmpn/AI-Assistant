# syntax=docker/dockerfile:1.7

# ---------------------------------------------------------------------------
# Wrapper image for the third-party MCP server `semdin/mcp-weather`.
#
# Why this exists:
#   * Upstream is NOT published to Docker Hub — we have to build it ourselves.
#   * Upstream is a Node/TypeScript MCP server speaking **stdio**, but the rest
#     of our stack (assistant-app's Spring AI client, mcp-countries-server)
#     speaks MCP over **SSE**. Mixing transports would force us to fork the
#     application config (`spring.ai.mcp.client.stdio.*` vs `.sse.*`) and break
#     the symmetry of our docker-compose topology.
#   * Solution: bridge stdio → SSE in the same container using `supergateway`
#     (https://github.com/supercorp-ai/supergateway). assistant-app stays
#     unaware of the transport detail and treats `weather` exactly like
#     `countries` (SSE on a port).
#
# Upstream layout note (as of pinned SHA 8bb7bd1...):
#   Upstream does NOT compile TS to JS. Its only npm script is
#     "start": "tsx src/index.ts"
#   i.e. `tsx` runs TypeScript directly at runtime. That means:
#     * no `npm run build` step,
#     * `tsx` lives in devDependencies but is required at runtime,
#       so we MUST NOT `npm prune --omit=dev`,
#     * runtime entrypoint delegates to `npm start` rather than a hard-coded
#       `node dist/index.js` — robust against upstream renaming files.
#
# Reproducibility:
#   We pin upstream by **commit SHA** via the `MCP_WEATHER_REF` build arg.
#   The build fails fast if the arg is not provided — no implicit "follow main"
#   that could silently change the contract under us.
#
# Bumping upstream:
#   1. `git ls-remote https://github.com/semdin/mcp-weather HEAD`
#   2. paste SHA into `docker-compose.yml` under `build.args.MCP_WEATHER_REF`
#   3. `docker compose build --no-cache mcp-weather`
#   4. smoke: `curl -N http://localhost:8000/sse` should list weather tools
# ---------------------------------------------------------------------------

# --- Stage 1: clone pinned upstream and install deps ----------------------
FROM node:22-alpine AS builder

ARG MCP_WEATHER_REPO=https://github.com/semdin/mcp-weather.git
ARG MCP_WEATHER_REF
RUN test -n "$MCP_WEATHER_REF" \
    || (echo "ERROR: build arg MCP_WEATHER_REF (commit SHA) is required" >&2; exit 1)

RUN apk add --no-cache git

WORKDIR /src
RUN git clone "$MCP_WEATHER_REPO" . \
 && git checkout --detach "$MCP_WEATHER_REF" \
 && git rev-parse HEAD > /src/.commit

# Install full dependency tree (incl. devDependencies — tsx is required to
# execute the TS entry point at runtime; upstream has no compile step).
RUN npm ci --no-audit --no-fund

# --- Stage 2: thin runtime — supergateway wraps stdio MCP into SSE ---------
FROM node:22-alpine AS runtime
WORKDIR /app

# Copy installed deps + sources (no dist/ exists upstream; tsx executes TS).
COPY --from=builder /src/package.json /src/package-lock.json /src/tsconfig.json ./
COPY --from=builder /src/node_modules ./node_modules
COPY --from=builder /src/src ./src
COPY --from=builder /src/.commit /app/.upstream-commit

# `nc` (busybox) is used by the compose healthcheck; both `wget` and `nc` are
# already in busybox on alpine — no extra package needed.

# The stdio command launched by supergateway. Default is `npm start --silent`,
# which delegates to upstream's package.json `scripts.start`. This survives
# upstream renaming the entry file (we don't hard-code dist/index.js or src/...).
# Override at build time if needed: `--build-arg MCP_WEATHER_CMD="node ..."`.
ARG MCP_WEATHER_CMD="npm start --silent"
ENV MCP_WEATHER_CMD=${MCP_WEATHER_CMD}

# Pin supergateway to a known-good version. `npx -y supergateway` (no version)
# resolves to whatever's :latest at startup, which (a) makes builds non-
# reproducible and (b) silently picks up regressions like the "Already
# connected to a transport" race on reconnects. 3.4.3 ships --healthEndpoint
# (used below by the compose healthcheck) and stable stdio→SSE bridging.
ARG SUPERGATEWAY_VERSION=3.4.3
ENV SUPERGATEWAY_VERSION=${SUPERGATEWAY_VERSION}

# Pre-warm supergateway at build time so the first container start doesn't
# pay the npm-install tax. Without this, `npx -y` fetches the package at
# container boot — which races against the MCP client's 20s initialization
# timeout in assistant-app on a cold machine.
RUN npx -y --package=supergateway@${SUPERGATEWAY_VERSION} -- supergateway --help >/dev/null 2>&1 || true

EXPOSE 8000

# `exec` form via sh -c is required so $MCP_WEATHER_CMD is expanded.
# `--port 8000` keeps the SSE endpoint at /sse (matches application.yml).
# `--healthEndpoint /healthz` gives the compose healthcheck a non-streaming probe.
ENTRYPOINT ["sh", "-c", "exec npx -y --package=supergateway@${SUPERGATEWAY_VERSION} -- supergateway --stdio \"$MCP_WEATHER_CMD\" --port 8000 --healthEndpoint /healthz"]
