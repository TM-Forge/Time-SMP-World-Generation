#!/usr/bin/env bash
# Build a clean, purpose-made seam and measure it on disk.
#
# `world_twg` cannot show a seam: it was generated across several killed runs, so
# its border chunks are half-written `structure_starts` stubs and almost no
# *completed* old chunk has a completed band chunk beside it. This uses a scratch
# world instead, where both sides are guaranteed complete:
#
#   phase 1  fresh world pinned twg_v1, generate chunks (20..21, 20..21)        -> old
#   phase 2  attach a real twg_v1 -> twg_v2 migration
#            generate chunks (22..23, 20..21), which touch the old block       -> band
#
# One server session, a fixed command feed, hard kill afterwards. The world is
# left on disk for the probe; the caller removes it when done.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-seam-world.log}
WORLD=${WORLD:-world_seam}
WORLD_DIR="run/$WORLD"
PROPS=run/server.properties
PROPS_BAK=/tmp/twg-server.properties.bak
CFG=run/config/twg/twg.properties
CFG_BAK=/tmp/twg-twg.properties.bak
TIMEOUT=${TIMEOUT:-900}

JAVA_HOME=${JAVA_HOME:-/var/lib/tmos/tmsystem/work/.jdks/jdk-25.0.5.1+2}
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_USER_HOME=${GRADLE_USER_HOME:-/var/lib/tmos/tmsystem/.gradle}

pkill -f 'Knot[S]erver' 2>/dev/null
sleep 2

# Scratch world, starting from nothing, pinned to twg_v1 by config.
rm -rf "$WORLD_DIR"
cp "$PROPS" "$PROPS_BAK"
cp "$CFG" "$CFG_BAK"
trap 'cp "$PROPS_BAK" "$PROPS" 2>/dev/null; cp "$CFG_BAK" "$CFG" 2>/dev/null' EXIT
sed -i "s/^level-name=.*/level-name=$WORLD/" "$PROPS"
sed -i "s/^defaultBundle=.*/defaultBundle=twg_v1/" "$CFG"

FEED=$(mktemp)
cat > "$FEED" <<'SH'
say() { printf '[drive] %s >> %s\n' "$(date +%T)" "$1" >&2; printf '%s\n' "$1"; }
sleep 80
# Phase 1: old terrain, blocks 320..351 x 320..351 (chunks 20..21 / 20..21).
say "forceload add 320 320 351 351"
sleep 200
say "save-all flush"
sleep 20
# Phase 2: real cross-bundle migration, then the adjacent column of band chunks.
say "twg migrate twg_v2"
sleep 10
say "twg migrate status"
sleep 5
say "forceload add 352 320 383 351"
sleep 200
say "twg migrate status"
sleep 5
say "save-all flush"
sleep 20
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
grep -aE "boot:|started:|migration|Forceload|forceload|Done \(|Saving chunks" "$LOG" | head -20
echo "--- pin ---"
python3 - "$WORLD_DIR/data/twg/pin.json" <<'PY'
import json, sys
try:
    p = json.load(open(sys.argv[1]))
    print("pin bundle:", p.get("bundle"), "peak:", p.get("peak_heightmap"))
except FileNotFoundError:
    print("no pin file")
PY
