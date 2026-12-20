#!/usr/bin/env python3
"""Build the Time WorldGen spec bundle from spec/v1.

spec/v1/*.json  ->  src/main/resources/twg/spec/twg_v1/*.json + bundle.json

The bundle is pure data in our own schema (not vanilla worldgen JSON).
Output is deterministic: keys sorted, fixed indentation, trailing newline.

Usage:
    python3 tools/build_bundle.py           # write bundle
    python3 tools/build_bundle.py --check   # verify bundle is up to date
"""

from __future__ import annotations

import hashlib
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC_DIR = os.path.join(ROOT, "spec", "v1")
OUT_DIR = os.path.join(ROOT, "src", "main", "resources", "twg", "spec", "twg_v1")

FILES = [
    "world.json",
    "noise.json",
    "climate.json",
    "terrain.json",
    "biomes.json",
    "surface.json",
    "features.json",
    "structures.json",
]

MC_TESTED = "26.3"


def canonical(obj) -> bytes:
    return (json.dumps(obj, sort_keys=True, indent=2, ensure_ascii=False) + "\n").encode("utf-8")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def build() -> dict[str, bytes]:
    out: dict[str, bytes] = {}
    manifest_files: dict[str, str] = {}
    for name in FILES:
        with open(os.path.join(SPEC_DIR, name), "r", encoding="utf-8") as fh:
            data = canonical(json.load(fh))
        out[name] = data
        manifest_files[name] = sha256(data)

    with open(os.path.join(SPEC_DIR, "world.json"), "r", encoding="utf-8") as fh:
        world = json.load(fh)

    manifest = {
        "schema": 1,
        "id": world["id"],
        "namespace": world["namespace"],
        "spec_version": 1,
        "origin": "own",
        "mc_tested": MC_TESTED,
        "world": {
            "min_y": world["min_y"],
            "height": world["height"],
            "logical_height": world["logical_height"],
            "terrain_max_y": world["terrain_max_y"],
            "peak_heightmap": world["peak_heightmap"],
            "build_top_y": world["build_top_y"],
        },
        "files": manifest_files,
    }
    out["bundle.json"] = canonical(manifest)
    return out


def main(argv: list[str]) -> int:
    check = "--check" in argv
    out = build()

    if check:
        ok = True
        for name, data in out.items():
            path = os.path.join(OUT_DIR, name)
            if not os.path.exists(path):
                print(f"MISSING {path}")
                ok = False
                continue
            with open(path, "rb") as fh:
                if fh.read() != data:
                    print(f"STALE   {path}")
                    ok = False
        existing = set(os.listdir(OUT_DIR)) if os.path.isdir(OUT_DIR) else set()
        for extra in sorted(existing - set(out)):
            print(f"EXTRA   {os.path.join(OUT_DIR, extra)}")
            ok = False
        if ok:
            print(f"bundle up to date: {len(out)} files")
            return 0
        print("run: python3 tools/build_bundle.py")
        return 1

    os.makedirs(OUT_DIR, exist_ok=True)
    for name, data in out.items():
        with open(os.path.join(OUT_DIR, name), "wb") as fh:
            fh.write(data)
    print(f"wrote {len(out)} files to {OUT_DIR}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
