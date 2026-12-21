#!/usr/bin/env python3
"""Verify a generated `world_twg` against the frozen height contract.

This decodes raw region files, so it proves what actually landed on disk rather
than what the kernel predicted offline.

Usage:
    python3 tools/verify_world.py <world_dir> [--expect-blocks]

Checks
  1. no non-air block exists above Y 2047 (the 26.3 addressable ceiling)
  2. the tallest WORLD_SURFACE heightmap value is exactly 2048
  3. (optional) the documented Y-2047 / Y-2048 / Y-2031 placement probe blocks
     written by the smoke test are present where they belong

Exit code 0 means every check passed.
"""

from __future__ import annotations

import gzip
import glob
import math
import os
import struct
import sys
import zlib

MAX_BLOCK_Y = 2047
HEIGHTMAP = 2048
MIN_Y = -64
WORLD_HEIGHT = 2112

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}


def read_chunk_nbt(path: str, index: int) -> bytes | None:
    data = open(path, "rb").read()
    loc = struct.unpack(">I", data[index * 4 : (index + 1) * 4])[0]
    offset, count = loc >> 8, loc & 0xFF
    if offset == 0:
        return None
    start = offset * 4096
    length, comp = struct.unpack(">IB", data[start : start + 5])
    payload = data[start + 5 : start + 4 + length]
    if comp == 2:
        return zlib.decompress(payload)
    if comp == 1:
        return gzip.decompress(payload)
    raise SystemExit(f"unsupported chunk compression {comp} in {path}")


def _read_string(buf: bytes, i: int) -> tuple[str, int]:
    n = struct.unpack(">H", buf[i : i + 2])[0]
    return buf[i + 2 : i + 2 + n].decode("utf-8", "replace"), i + 2 + n


def _read_tag(tag: int, buf: bytes, i: int):
    if tag == 1:
        return struct.unpack(">b", buf[i : i + 1])[0], i + 1
    if tag == 2:
        return struct.unpack(">h", buf[i : i + 2])[0], i + 2
    if tag == 3:
        return struct.unpack(">i", buf[i : i + 4])[0], i + 4
    if tag == 4:
        return struct.unpack(">q", buf[i : i + 8])[0], i + 8
    if tag == 5:
        return struct.unpack(">f", buf[i : i + 4])[0], i + 4
    if tag == 6:
        return struct.unpack(">d", buf[i : i + 8])[0], i + 8
    if tag == 7:
        n = struct.unpack(">i", buf[i : i + 4])[0]
        return list(buf[i + 4 : i + 4 + n]), i + 4 + n
    if tag == 8:
        return _read_string(buf, i)
    if tag == 9:
        elem = buf[i]
        n = struct.unpack(">i", buf[i + 1 : i + 5])[0]
        i += 5
        out = []
        for _ in range(n):
            value, i = _read_tag(elem, buf, i)
            out.append(value)
        return out, i
    if tag == 10:
        out = {}
        while True:
            child = buf[i]
            i += 1
            if child == 0:
                return out, i
            name, i = _read_string(buf, i)
            out[name], i = _read_tag(child, buf, i)
    if tag == 11:
        n = struct.unpack(">i", buf[i : i + 4])[0]
        return list(struct.unpack(f">{n}i", buf[i + 4 : i + 4 + 4 * n])), i + 4 + 4 * n
    if tag == 12:
        n = struct.unpack(">i", buf[i : i + 4])[0]
        return list(struct.unpack(f">{n}q", buf[i + 4 : i + 4 + 8 * n])), i + 4 + 8 * n
    raise SystemExit(f"unknown NBT tag {tag}")


def parse_nbt(buf: bytes) -> dict:
    i = 1
    _, i = _read_string(buf, i)
    root, _ = _read_tag(10, buf, i)
    return root


def unpack_long_array(longs, bits: int, count: int) -> list[int]:
    mask = (1 << bits) - 1
    per_long = 64 // bits
    out: list[int] = []
    for raw in longs:
        value = raw & ((1 << 64) - 1)
        for slot in range(per_long):
            if len(out) >= count:
                return out
            out.append((value >> (slot * bits)) & mask)
    return out


def palette_id(entry):
    """Palette entries vary by version: 26.3 writes {"": "minecraft:stone"}
    (an unnamed single field), some builds used {"Name": ...}, and older data
    used plain strings. Normalise all of them to a block id string."""
    if isinstance(entry, dict):
        for key in ("Name", "name", "id", ""):
            value = entry.get(key)
            if isinstance(value, str):
                return value
        # Fall back to the first string value, whatever the key is called.
        for value in entry.values():
            if isinstance(value, str):
                return value
        return "minecraft:air"
    return entry


def section_palette(section: dict):
    block_states = section.get("block_states")
    if not block_states:
        return None
    palette = [palette_id(entry) for entry in (block_states.get("palette") or [])]
    data = block_states.get("data")
    if data is None:
        return ("single", palette[0] if palette else "minecraft:air")
    bits = max(4, (len(palette) - 1).bit_length())
    indices = unpack_long_array(data, bits, 4096)
    return ("multi", [palette[i] for i in indices])


def block_at(root: dict, x: int, y: int, z: int):
    for section in root["sections"]:
        if section["Y"] != (y >> 4):
            continue
        resolved = section_palette(section)
        if not resolved:
            return None
        kind, values = resolved
        if kind == "single":
            return values
        return values[((y & 15) * 16 + (z & 15)) * 16 + (x & 15)]
    return None


def main(argv: list[str]) -> int:
    if not argv:
        print(__doc__)
        return 2
    world = argv[0]
    check_probe = "--expect-blocks" in argv

    regions = sorted(glob.glob(os.path.join(world, "dimensions/minecraft/overworld/region/*.mca")))
    if not regions:
        print(f"FAIL: no region files under {world} (did the world generate?)")
        return 1

    hm_bits = max(1, math.ceil(math.log2(WORLD_HEIGHT + 1)))
    failures: list[str] = []
    chunks = 0
    surface_max = -10**9
    surface_at = None
    highest = (-10**9, None)
    above_ceiling = 0

    for region in regions:
        for index in range(1024):
            raw = read_chunk_nbt(region, index)
            if raw is None:
                continue
            root = parse_nbt(raw)
            chunks += 1
            heightmaps = root.get("Heightmaps") or {}
            if "WORLD_SURFACE" in heightmaps:
                values = unpack_long_array(heightmaps["WORLD_SURFACE"], hm_bits, 256)
                peak = max(values) + MIN_Y
                if peak > surface_max:
                    surface_max = peak
                    surface_at = (root["xPos"], root["zPos"])
            for section in root["sections"]:
                resolved = section_palette(section)
                if not resolved:
                    continue
                kind, values = resolved
                if kind == "single":
                    if values in AIR:
                        continue
                    y = section["Y"] * 16 + 15
                    if y > highest[0]:
                        highest = (y, values)
                    if y > MAX_BLOCK_Y:
                        above_ceiling += 1
                    continue
                for slot in range(4095, -1, -1):
                    if values[slot] in AIR:
                        continue
                    y = section["Y"] * 16 + (slot // 256)
                    if y > highest[0]:
                        highest = (y, values[slot])
                    if y > MAX_BLOCK_Y:
                        above_ceiling += 1
                    break

    print(f"world            : {world}")
    print(f"chunks decoded   : {chunks}")
    print(f"max WORLD_SURFACE: {surface_max} (chunk {surface_at})")
    print(f"highest block    : {highest[0]} {highest[1]}")
    print(f"blocks above {MAX_BLOCK_Y}: {above_ceiling}")

    if above_ceiling:
        failures.append(f"{above_ceiling} blocks above Y {MAX_BLOCK_Y}")
    if surface_max != HEIGHTMAP:
        failures.append(f"max WORLD_SURFACE is {surface_max}, expected {HEIGHTMAP}")
    if highest[0] != MAX_BLOCK_Y:
        failures.append(f"highest block is Y {highest[0]}, expected {MAX_BLOCK_Y}")

    if check_probe:
        probe = None
        for region in regions:
            for index in range(1024):
                raw = read_chunk_nbt(region, index)
                if raw is None:
                    continue
                root = parse_nbt(raw)
                if (root["xPos"], root["zPos"]) == (0, 0):
                    probe = root
                    break
            if probe:
                break
        if probe is None:
            failures.append("chunk (0,0) not present; run the smoke test first")
        else:
            at_2047 = block_at(probe, 8, 2047, 8)
            at_2031 = block_at(probe, 10, 2031, 8)
            at_2048 = block_at(probe, 9, 2048, 8)
            print(f"probe (8,2047,8) : {at_2047}")
            print(f"probe (10,2031,8): {at_2031}")
            print(f"probe (9,2048,8) : {at_2048}")
            if at_2047 != "minecraft:stone":
                failures.append("placing at Y 2047 did not persist (expected minecraft:stone)")
            if at_2031 != "minecraft:gold_block":
                failures.append("placing at Y 2031 did not persist (expected minecraft:gold_block)")
            if at_2048 is not None:
                failures.append("a block exists at Y 2048, above the world ceiling")

    if failures:
        for problem in failures:
            print(f"FAIL: {problem}")
        return 1
    print("OK: height contract holds")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
