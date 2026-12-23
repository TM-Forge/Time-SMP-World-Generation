#!/usr/bin/env bash
# P1 reference capture: boots the 1.21.1 + Larion v4.3.0 dev server, forces
# the parity grid to generate over RCON, stops cleanly, writes the fixture.
#
# Usage: tools/gate_ref_capture.sh <fixture-name> <seed>
#   e.g. tools/gate_ref_capture.sh seed-trial -5426672424103606966
set -u
WT="$(cd "$(dirname "$0")/.." && pwd)"
REF=/var/lib/tmos/tmsystem/worldgen/ref-1211/larion
NAME="${1:?fixture name}"
SEED="${2:?seed}"
LOG=/tmp/opencode/ref-server.log
mkdir -p /tmp/opencode "$WT/spec/reference/v4.3.0-1.21.1"
: > "$LOG"

# point the reference world at the requested seed (fresh world each run)
SP="$REF/fabric/runs/server/server.properties"
sed -i "s/^level-seed=.*/level-seed=$SEED/" "$SP"
sed -i "s/^level-name=.*/level-name=world/" "$SP"
rm -rf "$REF/fabric/runs/server/world"

cd "$REF"
export JAVA_HOME=/var/lib/tmos/tmsystem/work/.jdks/jdk-21-temurin
./gradlew :fabric:runServer > "$LOG" 2>&1 &
GPID=$!

echo "[ref] waiting for server (seed $SEED)..."
for _ in $(seq 1 300); do
    grep -q "Done (" "$LOG" 2>/dev/null && break
    kill -0 "$GPID" 2>/dev/null || break
    sleep 1
done
if ! grep -q "Done (" "$LOG"; then
    echo "[ref] server failed to start — tail:"; tail -40 "$LOG"
    kill "$GPID" 2>/dev/null
    exit 1
fi
echo "[ref] server up"

python3 "$WT/tools/forceload_grid.py" --port 25576 --password twg-ref-1211 \
    --step 1024 --radius 8192 || { echo "[ref] forceload failed"; }

python3 - <<'PYEOF'
import sys
sys.path.insert(0, "/var/lib/tmos/tmsystem/worldgen/wt/tools")
from rcon import Rcon
r = Rcon("127.0.0.1", 25576, "twg-ref-1211", timeout=60.0)
print("[ref] stop ->", r.command("stop")[:80])
r.close()
PYEOF
wait "$GPID" 2>/dev/null
echo "[ref] server stopped"

python3 "$WT/tools/ref_capture.py" "$REF/fabric/runs/server/world" \
    --out "$WT/spec/reference/v4.3.0-1.21.1/$NAME.json" \
    --seed "$SEED" --label "1.21.1+larion-v4.3.0" \
    --step 1024 --radius 8192 --air-walk 64
echo "[ref] capture done -> spec/reference/v4.3.0-1.21.1/$NAME.json"
