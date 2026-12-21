#!/usr/bin/env bash
# Live proof for /twg peakcheck.
#
# Boots the existing run/world_twg (do NOT delete it: the point is to read a
# world that already has saved chunks), asks the server to assert the peak
# contract against those saved chunks, and prints the answer.
#
# Same shape as smoke_features.sh on purpose: a printed command feed piped to
# the server's stdin, a bounded timeout, and a hard kill afterwards.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-peakcheck.log}
WORLD_DIR=${WORLD_DIR:-run/world_twg}
TIMEOUT=${TIMEOUT:-600}

pkill -f 'KnotServer' 2>/dev/null
sleep 2
rm -f "$WORLD_DIR/session.lock"

FEED=$(mktemp)
cat > "$FEED" <<'SH'
say() { printf '[drive] %s >> %s\n' "$(date +%T)" "$1" >&2; printf '%s\n' "$1"; }
sleep 60
say "twg peakcheck"
sleep 12
say "twg status"
sleep 8
say "stop"
sleep 60
SH

timeout "$TIMEOUT" ./gradlew runServer --no-daemon --console=plain --args="nogui" \
  < <(bash "$FEED") > "$LOG" 2>&1
STATUS=$?
rm -f "$FEED"
pkill -f 'KnotServer' 2>/dev/null
rm -f "$WORLD_DIR/session.lock"

echo "--- gradle exit $STATUS, log $LOG ---"
grep -aE "peak WORLD_SURFACE|chunks at the peak|expected peak|result: OK|result: FAILED|scanned:|peakcheck|pregen/frontier|height_match" "$LOG" | head -30
