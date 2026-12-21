#!/usr/bin/env bash
# The real cross-bundle migration, end to end, on the existing world_twg.
#
# This is the test the whole M5 path existed for and could not run until twg_v2
# shipped: twg_v1 -> twg_v2 is a genuine 24-block terrain change, so the band has
# to actually blend two different specs rather than one spec with itself.
#
# What it does:
#   1. boots world_twg (pinned twg_v1) and starts a real migration to twg_v2
#   2. forceloads a strip just outside the generated area, so band chunks exist
#      and *touch* the old terrain — that seam is the thing being measured
#   3. stops, then the caller compares per-chunk hashes and probes the seam
#
# Bounded on purpose: one server, a fixed command feed, hard kill afterwards.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-migrate-real.log}
WORLD_DIR=${WORLD_DIR:-run/world_twg}
TIMEOUT=${TIMEOUT:-600}

JAVA_HOME=${JAVA_HOME:-/var/lib/tmos/tmsystem/work/.jdks/jdk-25.0.5.1+2}
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_USER_HOME=${GRADLE_USER_HOME:-/var/lib/tmos/tmsystem/.gradle}

pkill -f 'Knot[S]erver' 2>/dev/null
sleep 2
rm -f "$WORLD_DIR/session.lock"

FEED=$(mktemp)
cat > "$FEED" <<'SH'
say() { printf '[drive] %s >> %s\n' "$(date +%T)" "$1" >&2; printf '%s\n' "$1"; }
sleep 70
say "twg migrate twg_v2 dry-run"
sleep 8
say "twg migrate twg_v2"
sleep 8
say "twg migrate status"
sleep 5
# A strip one chunk east of the generated blob, spanning the same z range, so
# each strip chunk is a band chunk that neighbours an old chunk.
say "forceload add 224 288 255 720"
sleep 40
say "twg migrate status"
sleep 5
say "save-all flush"
sleep 10
say "stop"
sleep 60
SH

timeout "$TIMEOUT" ./gradlew runServer --no-daemon --console=plain --args="nogui" \
  < <(bash "$FEED") > "$LOG" 2>&1
STATUS=$?
rm -f "$FEED"
pkill -f 'Knot[S]erver' 2>/dev/null
rm -f "$WORLD_DIR/session.lock"

echo "--- gradle exit $STATUS, log $LOG ---"
grep -aE "migration attached|migration:|band:|bounds:|cancel:|measured seam|verdict|recommended|refused|written|frontier|peak WORLD_SURFACE|result:|Forceload|forceload" "$LOG" | head -40
