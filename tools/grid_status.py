#!/usr/bin/env python3
"""
Offline grid status: lists wanted parity-grid chunks that are NOT yet fully
generated (no chunk, non-full status, or no WORLD_SURFACE heightmap).

Used by gate_ref_capture.sh to plan resume rounds — only missing chunks are
re-forced after a crash, and a clean stop is what persists each round.

    python3 tools/grid_status.py <world_root> [--step 1024] [--radius 2048]
        [--columns bug_columns.json] [--print-chunks]
"""

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mcreader import bits_for_height, decode_heightmap, find_world_dir, \
    iter_chunk_nbt  # noqa: E402


def wanted_chunks(step, radius, columns_file):
    wanted = set()
    for x in range(-radius, radius + 1, step):
        for z in range(-radius, radius + 1, step):
            wanted.add((x >> 4, z >> 4))
    if columns_file and Path(columns_file).is_file():
        for e in json.loads(Path(columns_file).read_text()):
            wanted.add((int(e["x"]) >> 4, int(e["z"]) >> 4))
    return wanted


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("world", type=Path)
    ap.add_argument("--step", type=int, default=1024)
    ap.add_argument("--radius", type=int, default=2048)
    ap.add_argument("--columns", default=None)
    ap.add_argument("--skip", type=Path, default=None,
                    help="file of 'cx cz' chunk coords to exclude (chunks "
                         "that wedged a round stay missing in the report)")
    ap.add_argument("--print-chunks", action="store_true",
                    help="print missing chunk coords (block coords x16) "
                         "one per line for forceload")
    ap.add_argument("--json-out", type=Path, default=None)
    args = ap.parse_args()

    bits = bits_for_height(640)
    wanted = wanted_chunks(args.step, args.radius, args.columns)
    if args.skip and args.skip.is_file():
        for ln in args.skip.read_text().splitlines():
            parts = ln.split()
            if len(parts) == 2:
                wanted.discard((int(parts[0]), int(parts[1])))
    done = set()
    try:
        region = find_world_dir(args.world)
    except FileNotFoundError:
        region = None
    if region is not None:
        for cx, cz, root in iter_chunk_nbt(region):
            if (cx, cz) not in wanted:
                continue
            if str(root.get("Status")) != "minecraft:full":
                continue
            hm = root.get("Heightmaps", {}).get("WORLD_SURFACE")
            if not hm or decode_heightmap(hm, bits, -128) is None:
                continue
            done.add((cx, cz))

    missing = sorted(wanted - done)
    print(f"grid: {len(wanted)} wanted, {len(done)} done, {len(missing)} missing")
    if args.print_chunks:
        for cx, cz in missing:
            print(f"{cx * 16} {cz * 16}")  # block coords for /forceload
    if args.json_out:
        args.json_out.write_text(json.dumps(
            {"missing": [{"cx": c[0], "cz": c[1]} for c in missing]}))
    return 0 if not missing else 3


if __name__ == "__main__":
    sys.exit(main())
