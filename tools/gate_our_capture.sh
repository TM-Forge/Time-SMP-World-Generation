#!/usr/bin/env bash
# Our-side capture (G9 candidate): boots OUR dev server on a given world/seed,
# forces the parity grid + bug-candidate columns over RCON, runs /twg probe at
# key points, stops cleanly and writes the candidate fixture.
#
# Usage: tools/gate_our_capture.sh <fixture-name> <level-name> <seed>
#   e.g. tools/gate_our_capture.sh seed-trial world_a -5426672424103606966
# Env:   PROBE_POINTS="x,z x,z"  (default: bug candidates + origin)
set -u
WT="$(cd "$(dirname "$0")/.." && pwd)"
NAME="${1:?fixture name}"
LEVEL="${2:?level-name}"
SEED="${3:?seed}"
LOG=/tmp/opencode/our-server-$NAME.log
SP="$WT/run/server.properties"
SP_BAK="$SP.capture-bak"
mkdir -p /tmp/opencode
: > "$LOG"

[ -f "$SP_BAK" ] || cp "$SP" "$SP_BAK"
cp "$SP_BAK" "$SP"
sed -i "s/^level-name=.*/level-name=$LEVEL/" "$SP"
sed -i "s/^level-seed=.*/level-seed=$SEED/" "$SP"
if [ "$LEVEL" != "world_twg" ]; then
    rm -rf "$WT/run/$LEVEL"
    echo "[our] fresh world $LEVEL (seed $SEED)"
fi

cd "$WT"
export JAVA_HOME=/var/lib/tmos/tmsystem/work/.jdks/jdk-25.0.5.1+2
./gradlew runServer > "$LOG" 2>&1 &
GPID=$!

echo "[our] waiting for server ($LEVEL, seed $SEED)..."
for _ in $(seq 1 300); do
    grep -q "Done (" "$LOG" 2>/dev/null && break
    kill -0 "$GPID" 2>/dev/null || break
    sleep 1
done
if ! grep -q "Done (" "$LOG"; then
    echo "[our] server failed — tail:"; tail -40 "$LOG"
    kill "$GPID" 2>/dev/null
    exit 1
fi
echo "[our] server up"

grep -E "data pin|contract lock" "$LOG" || echo "[our] WARN: guard lines missing"

python3 "$WT/tools/grid_status.py" "$WT/run/$LEVEL" --step 1024 \
    --radius 2048 --columns /tmp/opencode/bug_columns.json --print-chunks \
    2>/dev/null | tail -n +2 > /tmp/opencode/our-missing-chunks.txt || true
if [ -s /tmp/opencode/our-missing-chunks.txt ]; then
    python3 "$WT/tools/forceload_grid.py" --port 25575 --password twg-m4-gate \
        --chunks-file /tmp/opencode/our-missing-chunks.txt \
        || echo "[our] forceload driver failed"
else
    echo "[our] grid already complete"
fi

PROBE_OUT=/tmp/opencode/probe-$NAME.txt
: > "$PROBE_OUT"
PROBE_POINTS="${PROBE_POINTS:-1950,632 1994,799 0,0}"
for pt in $PROBE_POINTS; do
    x="${pt%,*}"; z="${pt#*,}"
    echo "===== twg probe $x $z" >> "$PROBE_OUT"
    python3 "$WT/tools/rcon.py" "twg probe $x $z" >> "$PROBE_OUT" 2>&1
done
echo "===== twg status" >> "$PROBE_OUT"
python3 "$WT/tools/rcon.py" "twg status" >> "$PROBE_OUT" 2>&1
echo "[our] probes -> $PROBE_OUT"

python3 - <<'PYEOF'
import sys
sys.path.insert(0, "/var/lib/tmos/tmsystem/worldgen/wt/tools")
from rcon import Rcon
r = Rcon("127.0.0.1", 25575, "twg-m4-gate", timeout=60.0)
print("[our] stop ->", r.command("stop")[:80])
r.close()
PYEOF
wait "$GPID" 2>/dev/null
echo "[our] server stopped"

python3 "$WT/tools/ref_capture.py" "$WT/run/$LEVEL" \
    --out "/tmp/opencode/cand-$NAME.json" \
    --seed "$SEED" --label "26.3+twg-port ($LEVEL)" \
    --step 1024 --radius 2048 --air-walk 64 \
    --columns /tmp/opencode/bug_columns.json
echo "[our] capture done -> /tmp/opencode/cand-$NAME.json"

# restore the dev server.properties
cp "$SP_BAK" "$SP"
echo "[our] server.properties restored"
