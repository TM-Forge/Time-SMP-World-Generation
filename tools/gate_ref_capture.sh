#!/usr/bin/env bash
# P1 reference capture: 1.21.1 + Larion v4.3.0, crash-safe resume.
#
#   round = boot server -> force ONLY the chunks still missing (offline
#   verified, checkpointed with `save-all flush` after each batch) -> clean
#   stop (persists the round) -> re-check. A watchdog kill (1.21.1's
#   setChunkForced does getChunk before adding the forced ticket and can
#   wedge) loses at most the current batch; the next round continues from
#   the last checkpoint.
#
# Usage: tools/gate_ref_capture.sh <fixture-name> <seed>
set -u
WT="$(cd "$(dirname "$0")/.." && pwd)"
REF=/var/lib/tmos/tmsystem/worldgen/ref-1211/larion
NAME="${1:?fixture name}"
SEED="${2:?seed}"
FRESH="${3:-}"   # pass --fresh to discard an existing capture world
WORLD="$REF/fabric/runs/server/world"
SP="$REF/fabric/runs/server/server.properties"
COLS=/tmp/opencode/bug_columns.json
CHUNKS=/tmp/opencode/ref-missing-chunks.txt
SKIP=/tmp/opencode/ref-skip-chunks.txt
MAX_ROUNDS=12
touch "$SKIP"
mkdir -p /tmp/opencode "$WT/spec/reference/v4.3.0-1.21.1"

REF_PROC="ref-12""11/larion/fabric"
cleanup() {
    pkill -TERM -f "$REF_PROC" 2>/dev/null || true
    sleep 2
    pkill -KILL -f "$REF_PROC" 2>/dev/null || true
}
trap cleanup EXIT

sed -i "s/^level-seed=.*/level-seed=$SEED/" "$SP"
sed -i "s/^level-name=.*/level-name=world/" "$SP"
[ "$FRESH" = "--fresh" ] && rm -rf "$WORLD"

grid_status() {
    # chunks that wedged a round are excluded: they remain "missing" in the
    # fixture instead of blocking the capture forever
    python3 "$WT/tools/grid_status.py" "$WORLD" --step 1024 --radius 2048 \
        --columns "$COLS" --print-chunks --skip "$SKIP" 2>/dev/null || true
}

skip_last_forced() {
    # the driver's last trace line names the chunk that wedged the round
    local last
    last="$(grep -oE "forcing chunk \(-?[0-9]+, -?[0-9]+\)" "$1" 2>/dev/null | tail -1)"
    if [ -n "$last" ]; then
        echo "$last" | grep -oE '\-?[0-9]+' | tr '\n' ' ' >> "$SKIP"
        echo "" >> "$SKIP"
        echo "[ref] skip-list += $last"
    fi
}

STATUS="$(grid_status)"
MISSING="$(echo "$STATUS" | head -1 | awk '{print $(NF-1)}')"
echo "[ref] start: ${MISSING} chunk(s) missing (seed $SEED)"

round=0
while [ "${MISSING:-0}" -gt 0 ] && [ "$round" -lt "$MAX_ROUNDS" ]; do
    round=$((round + 1))
    # a previous hard kill can leave 0-byte region files; loading them wedges
    # the region reader, so drop anything without a readable header first
    find "$WORLD/region" -name "*.mca" -size -4096c -delete 2>/dev/null || true

    LOG=/tmp/opencode/ref-server-r$round.log
    : > "$LOG"
    echo "$STATUS" | tail -n +2 > "$CHUNKS"
    N="$(wc -l < "$CHUNKS")"
    echo "[ref] round $round: boot + force $N chunk(s)"

    cd "$REF"
    export JAVA_HOME=/var/lib/tmos/tmsystem/work/.jdks/jdk-21-temurin
    ./gradlew :fabric:runServer > "$LOG" 2>&1 &
    GPID=$!

    up=0
    for _ in $(seq 1 300); do
        grep -q "Done (" "$LOG" 2>/dev/null && { up=1; break; }
        kill -0 "$GPID" 2>/dev/null || break
        sleep 1
    done
    if [ "$up" != 1 ]; then
        echo "[ref] round $round: server failed to start"; tail -15 "$LOG"
        kill "$GPID" 2>/dev/null || true
        cleanup
        wait "$GPID" 2>/dev/null || true
        STATUS="$(grid_status)"
        MISSING="$(echo "$STATUS" | head -1 | awk '{print $(NF-1)}')"
        continue
    fi

    if ! python3 "$WT/tools/forceload_grid.py" --port 25576 \
            --password twg-ref-1211 --chunks-file "$CHUNKS" \
            >> "$LOG" 2>&1; then
        echo "[ref] round $round: forceload driver failed (server likely wedged)"
        skip_last_forced "$LOG"
    fi

    # clean stop if the server still answers; otherwise kill the wedged JVM
    if python3 - <<'PYEOF'
import sys
sys.path.insert(0, "/var/lib/tmos/tmsystem/worldgen/wt/tools")
from rcon import Rcon
try:
    r = Rcon("127.0.0.1", 25576, "twg-ref-1211", timeout=660.0)
    r.command("stop")
    r.close()
    sys.exit(0)
except Exception:
    sys.exit(1)
PYEOF
    then
        wait "$GPID" 2>/dev/null || true
    else
        echo "[ref] round $round: server unresponsive — killing"
        cleanup
        kill -9 "$GPID" 2>/dev/null || true
        wait "$GPID" 2>/dev/null || true
    fi

    STATUS="$(grid_status)"
    MISSING="$(echo "$STATUS" | head -1 | awk '{print $(NF-1)}')"
    echo "[ref] round $round done: ${MISSING} chunk(s) still missing"
done

if [ "${MISSING:-1}" -gt 0 ]; then
    echo "[ref] FAILED: $MISSING chunk(s) still missing after $MAX_ROUNDS rounds"
    exit 1
fi
echo "[ref] grid complete"

python3 "$WT/tools/ref_capture.py" "$WORLD" \
    --out "$WT/spec/reference/v4.3.0-1.21.1/$NAME.json" \
    --seed "$SEED" --label "1.21.1+larion-v4.3.0" \
    --step 1024 --radius 2048 --air-walk 64 \
    --columns "$COLS" || exit 1
echo "[ref] capture done -> spec/reference/v4.3.0-1.21.1/$NAME.json"
