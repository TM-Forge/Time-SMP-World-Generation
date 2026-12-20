#!/usr/bin/env bash
# End-to-end height-contract smoke test for a real 26.3 dev server.
#
# Boots `./gradlew runServer` with a scripted console, loads the spawn chunk
# plus the known Y-2047 summit region, places probe blocks at Y 2031 / 2047 /
# 2048, saves, then verifies what actually landed on disk with
# tools/verify_world.py.
#
# Usage:
#   tools/smoke_height.sh                # clean run, no perf mods
#   tools/smoke_height.sh --keep-world    # reuse an existing run/world_twg
#
# Requires: JDK 25 on PATH or JAVA_HOME, python3, and a clean `run/` directory.
set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

PYTHON=${PYTHON:-python3}
WORLD_DIR=${WORLD_DIR:-run/world_twg}
LOG=${LOG:-/tmp/twg-smoke.log}
KEEP_WORLD=0
[[ "${1:-}" == "--keep-world" ]] && KEEP_WORLD=1

# 1. stop leftovers and reset the world
pkill -f 'KnotServer' 2>/dev/null
sleep 2
if [[ $KEEP_WORLD -eq 0 ]]; then
  rm -rf "$WORLD_DIR" run/config/twg
fi

# 2. scripted console: forceload first, wait for chunks, then probe
FEED=$(mktemp)
cat > "$FEED" <<'SH'
say() { echo "[drive] $(date +%T) >> $1" >&2; printf '%s\n' "$1"; }
sleep 55
say "forceload add 0 0"
say "forceload add -256 496"
say "forceload add -240 496"
say "forceload add -272 496"
sleep 60
say "setblock 8 2047 8 minecraft:stone"
sleep 4
say "setblock 9 2048 8 minecraft:stone"
sleep 4
say "setblock 10 2031 8 minecraft:gold_block"
sleep 6
say "save-all flush"
sleep 30
say "stop"
sleep 120
SH

# 3. boot, feed the script through stdin, then stop
timeout 420 ./gradlew runServer --no-daemon --console=plain --args="nogui" \
  < <(bash "$FEED") > "$LOG" 2>&1
STATUS=$?
rm -f "$FEED"

echo "--- server log: $LOG (exit $STATUS) ---"
NPE=$(grep -Eic 'NullPointerException' "$LOG" || true)
echo "NullPointerException count: $NPE"
grep -Ei 'Changed the block|out of this world|Saved the game' "$LOG" | tail -5

# 4. prove it from disk
"$PYTHON" tools/verify_world.py "$WORLD_DIR" --expect-blocks
VERIFY=$?

if [[ $NPE -ne 0 ]]; then
  echo "FAIL: light engine threw $NPE NullPointerException(s)" >&2
  exit 1
fi
exit $VERIFY
