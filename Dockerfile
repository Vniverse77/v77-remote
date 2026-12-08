# syntax=docker/dockerfile:1
# V77 Remote daemon. Targets: `daemon` (default; attach mode) and `agents` (adds Node + Claude Code + Codex CLIs).

FROM --platform=$BUILDPLATFORM eclipse-temurin:17-jdk AS build
WORKDIR /src
# Node (downloaded by Gradle for the Kotlin/Wasm web bundle) needs libatomic, which the JDK image lacks.
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 && rm -rf /var/lib/apt/lists/*
COPY . .
# The JVM distribution and Compose/Wasm web bundle are architecture independent, so both are built once on the build platform.
RUN ./gradlew --no-daemon --max-workers=2 :daemon:installDist :mobile:composeApp:wasmJsBrowserDistribution -x test \
 && mkdir -p /out \
 && cp -r daemon/build/install/v77-remote-daemon /out/ \
 && mkdir -p /out/v77-remote-daemon/lib/web \
 && cp -r mobile/composeApp/build/dist/wasmJs/productionExecutable/. /out/v77-remote-daemon/lib/web/

FROM eclipse-temurin:17-jre AS daemon
RUN apt-get update \
 && apt-get install -y --no-install-recommends tmux git bash ca-certificates tini util-linux curl procps \
 && rm -rf /var/lib/apt/lists/*
COPY --from=build /out/v77-remote-daemon /opt/v77-remote
COPY docker/entrypoint.sh /usr/local/bin/entrypoint.sh
COPY docker/v77-remote /usr/local/bin/v77-remote
RUN chmod 0755 /usr/local/bin/entrypoint.sh /usr/local/bin/v77-remote \
 && mkdir -p /data /home/v77 /workspace

ENV PUID=1000 PGID=1000 \
    HOME=/home/v77 \
    V77_REMOTE_IDENTITY=/data/identity.json \
    V77_REMOTE_BIND= \
    V77_REMOTE_ADVERTISE_HOST= \
    V77_REMOTE_NAME= \
    V77_REMOTE_WEB_PORT=18767
VOLUME ["/data"]
# 8765 direct listener, 8766 embedded broker, 18767 web UI, 8799 loopback pairing (container-local, never published)
EXPOSE 8765 8766 18767
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/${V77_PAIR_PORT:-8799}' || exit 1
LABEL org.opencontainers.image.title="V77 Remote daemon" \
      org.opencontainers.image.description="Server side of V77 Remote: drive Claude Code, Codex and tmux agent sessions from your phone" \
      org.opencontainers.image.source="https://github.com/Vniverse77/v77-remote" \
      org.opencontainers.image.licenses="MIT" \
      org.opencontainers.image.vendor="Vniverse77"
ENTRYPOINT ["/usr/bin/tini", "--", "/usr/local/bin/entrypoint.sh"]
CMD ["run"]

FROM node:22-bookworm-slim AS node

FROM daemon AS agents
# Node from the official image (multi-arch), then the agent CLIs. Antigravity (agy) has no non-interactive
# Linux install: use attach mode for it.
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
 && ln -s ../lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx \
 && npm i -g @anthropic-ai/claude-code @openai/codex \
 && npm cache clean --force
