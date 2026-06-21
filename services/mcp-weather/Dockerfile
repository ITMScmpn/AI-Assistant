# syntax=docker/dockerfile:1.7

# Wrapper image for `semdin/mcp-weather`: clones the pinned upstream, bridges its
# stdio MCP to SSE via supergateway so assistant-app sees a uniform transport.
# Full rationale (why a wrapper, why stdio→SSE, how to bump): services/mcp-weather/README.md.
#
# Bumping upstream:
#   1. git ls-remote https://github.com/semdin/mcp-weather HEAD
#   2. paste SHA into docker-compose.yml under build.args.MCP_WEATHER_REF
#   3. docker compose build --no-cache mcp-weather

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

# Install full dependency tree INCLUDING devDependencies — upstream has no compile
# step (npm start runs `tsx src/index.ts` at runtime), so we MUST NOT prune dev deps.
RUN npm ci --no-audit --no-fund

# --- Stage 2: thin runtime — supergateway bridges stdio MCP to SSE --------
FROM node:22-alpine AS runtime
WORKDIR /app

COPY --from=builder /src/package.json /src/package-lock.json /src/tsconfig.json ./
COPY --from=builder /src/node_modules ./node_modules
COPY --from=builder /src/src ./src
COPY --from=builder /src/.commit /app/.upstream-commit

# Default stdio command delegates to upstream's `npm start` — survives upstream
# file renames (we don't hard-code dist/index.js).
ARG MCP_WEATHER_CMD="npm start --silent"
ENV MCP_WEATHER_CMD=${MCP_WEATHER_CMD}

# Pin supergateway: 3.4.3 ships --healthEndpoint and stable stdio→SSE bridging.
ARG SUPERGATEWAY_VERSION=3.4.3
ENV SUPERGATEWAY_VERSION=${SUPERGATEWAY_VERSION}

# Pre-warm so first container start doesn't pay the npm-install tax (would race
# the MCP client's 20s initialization timeout on a cold machine).
RUN npx -y --package=supergateway@${SUPERGATEWAY_VERSION} -- supergateway --help >/dev/null 2>&1 || true

EXPOSE 8000

ENTRYPOINT ["sh", "-c", "exec npx -y --package=supergateway@${SUPERGATEWAY_VERSION} -- supergateway --stdio \"$MCP_WEATHER_CMD\" --port 8000 --healthEndpoint /healthz"]
