#!/usr/bin/env bash
# Generate the two chunk blocks the blend proof needs.
#
# Everything generated so far in `world_seam` sits within a few chunks of old
# terrain, where the smoothstep weight is ~0.006 and blended terrain is
# indistinguishable from the source bundle. That makes the blend untestable: a
# generator that ignored the weight entirely would produce identical output.
#
# Two blocks fix that, in one bounded session:
#
#   mid-band  chunks 84..85, 20..21  ~1024 blocks out, weight ~0.5
#             terrain must sit half-way between the bundles (about +12 blocks)
#   outside   chunks 160..161, 20..21  past the 128-chunk band, weight 1.0
#             terrain must be pure target-bundle
#
# Eight chunks total, so this finishes quickly and does not tie up the machine.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

LOG=${LOG:-/tmp/twg-midband.log}
WORLD_DIR=${WORLD_DIR:-run/world_seam}
TIMEOUT=${TIMEOUT:-420}

JAVA_HOME=${JAVA_HOME:-/var/lib/tmos/tmsystem/work/.jdks/jdk-25.0.5.1+2}
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_USER_HOME=${GRADLE_USER_HOME:-/var/lib/tmos/tmsystem/.gradle}

pkill -f 'Knot[S]erver' 2>/dev/null
sleep 3
rm -f "$WORLD_DIR/session.lock"

# The seam world must boot as itself, pinned to twg_v1 with the frontier present.
PROPS=run/server.properties
CFG=run/config/twg/twg.properties
cp "$PROPS" /tmp/twg-props-bak
cp "$CFG" /tmp/twg-cfg-bak
trap 'cp /tmp/twg-props-bak "$PROPS"; cp /tmp/twg-cfg-bak "$CFG"' EXIT
sed -i "s/^level-name=.*/level-name=world_seam/" "$PROPS"
sed -i "s/^defaultBundle=.*/defaultBundle=twg_v1/" "$CFG"

FEED=$(mktemp)
cat > "$FEED" <<'SH'
say() { printf '[drive] %s >> %s\n' "$(date +%T)" "$1" >&2; printf '%s\n' "$1"; }
sleep 70
# mid-band: chunks 84..85 x 20..21  -> blocks 1344..1375 x 320..351
say "forceload add 1344 320 1375 351"
sleep 60
# outside the band: chunks 160..161 x 20..21 -> blocks 2560..2591 x 320..351
say "forceload add 2560 320 2591 351"
sleep 60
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

echo "--- gradle exit $STATUS ---"
grep -aE "migration attached|migration:|Forceload|forceload|Done \(" "$LOG" | head -8
