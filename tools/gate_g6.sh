#!/usr/bin/env bash
# Gate G6: /twg status|pin|golden|peakcheck|pregen info on a live server.
#
# Requires: build done, run/server.properties with
#   enable-rcon=true, rcon.password=twg-m4-gate, a world at run/world_twg.
# Starts the dev server, drives the commands over RCON, stops it again.
set -u
cd "$(dirname "$0")/.."

LOG=/tmp/opencode/gate-g6.log
mkdir -p /tmp/opencode
: > "$LOG"

timeout 600 ./gradlew runServer > "$LOG" 2>&1 &
SERVER_PID=$!

echo "[g6] waiting for server..."
for _ in $(seq 1 240); do
    if grep -q "Done (" "$LOG" 2>/dev/null; then break; fi
    if ! kill -0 "$SERVER_PID" 2>/dev/null; then
        echo "[g6] server exited before Done — see $LOG"
        tail -30 "$LOG"
        exit 1
    fi
    sleep 1
done
if ! grep -q "Done (" "$LOG"; then
    echo "[g6] TIMEOUT waiting for Done"; tail -30 "$LOG"
    kill "$SERVER_PID" 2>/dev/null
    exit 1
fi
echo "[g6] server up"

fail=0
run_cmd() {
    echo "===== /$1"
    if ! python3 tools/rcon.py "$1"; then
        echo "[g6] command failed: $1"
        fail=1
    fi
}

run_cmd "twg status"
run_cmd "twg pin"
run_cmd "twg golden"
run_cmd "twg peakcheck"
run_cmd "twg pregen info 2000"

python3 tools/rcon.py "stop" >/dev/null 2>&1 || true
wait "$SERVER_PID" 2>/dev/null

echo "===== startup guard lines"
grep -E "data pin|contract lock" "$LOG" || { echo "[g6] guard log lines missing"; fail=1; }

echo "[g6] exit=$fail (see $LOG)"
exit "$fail"
