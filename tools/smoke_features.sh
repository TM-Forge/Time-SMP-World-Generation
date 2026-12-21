#!/usr/bin/env bash
# Real-world proof run for the M2b feature layer.
#
# Historic bug this fixes: "forceload add" takes BLOCK coordinates, not chunk
# coordinates. Passing chunk coords loaded the wrong chunks, so the peak column
# never reached "full" and verify_world.py reported a bogus peak.
#
# Kept gentle so it never wedges the machine: one forceload area per phase with
# gaps, a bounded timeout, and a hard stop.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-smoke.log}
WORLD_DIR=${WORLD_DIR:-run/world_twg}
TIMEOUT=${TIMEOUT:-900}

pkill -f 'KnotServer' 2>/dev/null
sleep 2
rm -f "$WORLD_DIR/session.lock"

FEED=$(mktemp)
cat > "$FEED" <<SH
say() { printf '[drive] %s >> %s\n' "\$(date +%T)" "\$1" >&2; printf '%s\n' "\$1"; }
sleep 55
say "say smoke start"
# Block coordinates. Peak column of seed 2026 is chunk (-16, 31).
say "forceload add -256 496"
sleep 60
say "forceload add 0 0"
sleep 60
say "save-all flush"
sleep 30
say "stop"
sleep 90
SH

timeout "$TIMEOUT" ./gradlew runServer --no-daemon --console=plain --args="nogui" \
  < <(bash "$FEED") > "$LOG" 2>&1
STATUS=$?
rm -f "$FEED"
pkill -f 'KnotServer' 2>/dev/null
rm -f "$WORLD_DIR/session.lock"

echo "--- server log: $LOG (gradle exit $STATUS) ---"
grep -E "error:|Exception|Done \(" "$LOG" | tail -4
echo "--- world height ---"
python3 tools/verify_world.py "$WORLD_DIR"
echo "--- feature blocks ---"
python3 tools/verify_features.py "$WORLD_DIR"
