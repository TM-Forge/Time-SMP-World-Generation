#!/usr/bin/env python3
"""
Forces generation of a grid of chunks on a running server over RCON, so both
the 1.21.1 reference world and our 26.3 world contain the exact same columns.

Usage:
    python3 tools/forceload_grid.py --host 127.0.0.1 --port 25576 \
        --password twg-ref-1211 [--step 1024] [--radius 8192] [--batch 48]

Grid: every `step` blocks within +/- `radius`, chunk-aligned. Batches of
`batch` forceload entries: add -> wait -> remove -> next. After the run all
grid chunks are generated and saved (server still needs a clean stop after).
"""

import argparse
import json
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from rcon import Rcon  # noqa: E402


def grid_chunks(step: int, radius: int):
    coords = set()
    for x in range(-radius, radius + 1, step):
        for z in range(-radius, radius + 1, step):
            coords.add((x >> 4, z >> 4))
    return sorted(coords)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=25576)
    ap.add_argument("--password", default="twg-ref-1211")
    ap.add_argument("--step", type=int, default=1024)
    ap.add_argument("--radius", type=int, default=8192)
    ap.add_argument("--batch", type=int, default=48)
    ap.add_argument("--settle", type=float, default=12.0,
                    help="seconds to wait after each batch for generation+save")
    ap.add_argument("--columns", type=Path, default=None,
                    help="extra column list JSON [{x,z}, ...] to force too")
    args = ap.parse_args()

    chunks = set(grid_chunks(args.step, args.radius))
    if args.columns and args.columns.is_file():
        for e in json.loads(args.columns.read_text()):
            chunks.add((int(e["x"]) >> 4, int(e["z"]) >> 4))
    chunks = sorted(chunks)
    print(f"[forceload] {len(chunks)} chunks, batch={args.batch}, settle={args.settle}s")

    rcon = Rcon(args.host, args.port, args.password, timeout=60.0)
    try:
        for i in range(0, len(chunks), args.batch):
            batch = chunks[i:i + args.batch]
            for cx, cz in batch:
                rcon.command(f"forceload add {cx} {cz}")
            print(f"[forceload] batch {i // args.batch + 1}: "
                  f"added {len(batch)} ({batch[0]}..{batch[-1]})")
            time.sleep(args.settle)
            for cx, cz in batch:
                rcon.command(f"forceload remove {cx} {cz}")
        # final settle so the last removals and saves flush
        time.sleep(3.0)
        print("[forceload] done — stop the server cleanly now")
    finally:
        rcon.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
