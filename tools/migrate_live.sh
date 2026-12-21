#!/usr/bin/env bash
# Live proof for the M5 migration wiring: boots the existing run/world_twg with a
# frontier state file present and asks the server what it attached.
#
# Deliberately uses the 'Knot[S]erver' bracket trick for pkill: a plain
# `pkill -f KnotServer` also matches the shell running this script (its command
# line contains that string), which kills the driver before the server starts.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-migrate-live.log}
WORLD_DIR=${WORLD_DIR:-run/world_twg}
TIMEOUT=${TIMEOUT:-420}

# Gradle's toolchain probe picks a JDK without a compiler if JAVA_HOME is not set,
# so point it at the one this project is built with.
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
sleep 75
say "twg migrate status"
sleep 10
say "twg migrate twg_v1 dry-run"
sleep 10
say "twg peakcheck"
sleep 8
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
grep -aE "migration attached|migration:|band:|bounds:|cancel:|measured seam|verdict:|height_match|result: OK|result: FAILED|peak WORLD_SURFACE|refused" "$LOG" | head -30
