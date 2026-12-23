#!/usr/bin/env python3
"""
Forces a list of chunks on a running server over RCON, crash-safely.

Each chunk is forced individually with a drip delay: `/forceload add` runs
ServerLevel.setChunkForced -> a synchronous getChunk on the server thread
(1.21.1 does this BEFORE adding the forced ticket, which can wedge the main
thread; 26.3 reordered it), so batching many adds into one tick trips the 60s
watchdog. After every batch a `save-all flush` checkpoint persists progress,
so if the server dies anyway the next run only has to force the chunks that
are still missing (see tools/grid_status.py).

Input: block coords, one "x z" pair per line, from stdin or --chunks-file
(these are /forceload coordinates in BOTH 1.21.1 and 26.3: ColumnPosArgument
-> toChunkPos()).
"""

import argparse
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from rcon import Rcon  # noqa: E402


def read_chunks(args):
    if args.chunks_file:
        lines = Path(args.chunks_file).read_text().splitlines()
        return [tuple(map(int, ln.split())) for ln in lines if ln.strip()]
    return [tuple(map(int, ln.split())) for ln in sys.stdin if ln.strip()]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=25576)
    ap.add_argument("--password", default="twg-ref-1211")
    ap.add_argument("--drip", type=float, default=0.4,
                    help="seconds between forceload adds")
    ap.add_argument("--batch", type=int, default=48)
    ap.add_argument("--chunks-file", type=Path, default=None,
                    help="file with 'bx bz' block-coordinate lines")
    ap.add_argument("--checkpoint", action="store_true", default=True,
                    help="save-all flush after each batch (default on)")
    args = ap.parse_args()

    chunks = read_chunks(args)
    if not chunks:
        print("[forceload] nothing to force")
        return 0
    print(f"[forceload] {len(chunks)} chunk(s), batch={args.batch}, "
          f"drip={args.drip}s")

    rcon = Rcon(args.host, args.port, args.password,
                 timeout=660.0)  # > max-tick-time: if the watchdog
                                  # fires, the socket drops instead
    try:
        for i in range(0, len(chunks), args.batch):
            batch = chunks[i:i + args.batch]
            for bx, bz in batch:
                # block coords: 1.21.1 and 26.3 both convert via toChunkPos()
                print(f"[forceload] forcing chunk ({bx // 16}, {bz // 16}) "
                      f"block ({bx}, {bz})", flush=True)
                resp = rcon.command(f"forceload add {bx} {bz}")
                if "force" not in resp.lower() and "chunk" not in resp.lower():
                    print(f"[forceload] unexpected reply for ({bx},{bz}): "
                          f"{resp!r}", file=sys.stderr)
                time.sleep(args.drip)
            if args.checkpoint:
                rcon.command("save-all flush")
                time.sleep(1.5)
            print(f"[forceload] batch {i // args.batch + 1}: "
                  f"{len(batch)} forced + checkpointed")
        print("[forceload] done")
    finally:
        rcon.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
