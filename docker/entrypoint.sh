#!/usr/bin/env bash
# Maps the container user to PUID/PGID (like linuxserver images), prepares /data, then drops privileges.
set -euo pipefail
PUID="${PUID:-1000}"; PGID="${PGID:-1000}"
export HOME="${HOME:-/home/v77}"
mkdir -p /data "$HOME"

if [ "$(id -u)" = "0" ]; then
  getent group "$PGID" >/dev/null || groupadd -o -g "$PGID" v77
  getent passwd "$PUID" >/dev/null || useradd -o -u "$PUID" -g "$PGID" -d "$HOME" -M -s /bin/bash v77
  chown "$PUID:$PGID" /data
  # Only touch the default home we own; a bind-mounted host home keeps its ownership.
  [ "$HOME" = "/home/v77" ] && chown "$PUID:$PGID" "$HOME" || true
  exec setpriv --reuid="$PUID" --regid="$PGID" --init-groups "$0" "$@"
fi

# The JVM takes user.home from /etc/passwd, not $HOME (uid 1000 may already be another user in the image),
# so agent CLIs in the mounted host home (~/.local/bin/claude, ~/.claude) would not be found.
export JAVA_OPTS="-Duser.home=$HOME ${JAVA_OPTS:-}"

# Pair the phone: `docker exec -it v77-remote v77-remote pair` (wrapper below re-enters as this user).
case "${1:-run}" in
  run) shift || true; exec /opt/v77-remote/bin/v77-remote-daemon run "$@" ;;
  *)   exec /opt/v77-remote/bin/v77-remote-daemon "$@" ;;
esac
