#!/usr/bin/env python3
"""
Shared region/chunk reader for MC worlds (26.3 and 1.21.1 layouts).

Used by scan_surface.py (P0 bug hunt) and the parity harness (G9). Kept free
of Minecraft imports; NBT parsing is implemented here directly.

Layout assumptions verified against 26.3 chunk NBT during the M4 port:
  - Heightmaps.WORLD_SURFACE: packed longs, bits = ceil(log2(height + 1)),
    SimpleBitStorage layout (valuesPerLong = 64 / bits, no long spanning),
    values are offsets from min_y, value = first free Y.
  - sections: list of {Y: byte, block_states: {palette, data?}},
    local index = (y << 8) | (z << 4) | x.
"""

import gzip
import struct
import zlib
from pathlib import Path

# --------------------------------------------------------------------- NBT


def nbt_read(data: bytes):
    """Returns (name, value) of the root tag."""
    pos = 0

    def val(t):
        nonlocal pos
        if t == 1:
            v = struct.unpack(">b", data[pos:pos + 1])[0]; pos += 1; return v
        if t == 2:
            v = struct.unpack(">h", data[pos:pos + 2])[0]; pos += 2; return v
        if t == 3:
            v = struct.unpack(">i", data[pos:pos + 4])[0]; pos += 4; return v
        if t == 4:
            v = struct.unpack(">q", data[pos:pos + 8])[0]; pos += 8; return v
        if t == 5:
            v = struct.unpack(">f", data[pos:pos + 4])[0]; pos += 4; return v
        if t == 6:
            v = struct.unpack(">d", data[pos:pos + 8])[0]; pos += 8; return v
        if t == 7:
            n = struct.unpack(">i", data[pos:pos + 4])[0]; pos += 4
            v = data[pos:pos + n]; pos += n; return v
        if t == 8:
            n = struct.unpack(">H", data[pos:pos + 2])[0]; pos += 2
            v = data[pos:pos + n].decode("utf-8", "replace"); pos += n; return v
        if t == 9:
            it = data[pos]; pos += 1
            n = struct.unpack(">i", data[pos:pos + 4])[0]; pos += 4
            if n < 0:
                raise ValueError(f"negative list length {n} at {pos}")
            return [val(it) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                member = data[pos]  # tag id of this member; 0 = end of compound
                if member == 0:
                    pos += 1
                    break
                pos += 1
                nlen = struct.unpack(">H", data[pos:pos + 2])[0]; pos += 2
                name = data[pos:pos + nlen].decode("utf-8", "replace"); pos += nlen
                d[name] = val(member)
            return d
        if t == 11:
            n = struct.unpack(">i", data[pos:pos + 4])[0]; pos += 4
            v = list(struct.unpack(">%di" % n, data[pos:pos + 4 * n]))
            pos += 4 * n; return v
        if t == 12:
            n = struct.unpack(">i", data[pos:pos + 4])[0]; pos += 4
            v = list(struct.unpack(">%dq" % n, data[pos:pos + 8 * n]))
            pos += 8 * n; return v
        raise ValueError(f"bad NBT tag {t} at {pos}")

    t = data[pos]; pos += 1
    nlen = struct.unpack(">H", data[pos:pos + 2])[0]; pos += 2
    name = data[pos:pos + nlen].decode("utf-8", "replace"); pos += nlen
    return name, val(t)


def chunk_payload(raw: bytes, index: int):
    """Decompresses chunk `index` (0..1023) of a region file. Returns bytes or None."""
    at = index * 4
    if at + 4 > len(raw):
        return None
    loc = struct.unpack(">I", raw[at:at + 4])[0]
    if loc == 0:
        return None
    start = (loc >> 8) * 4096
    if start + 5 > len(raw):
        return None
    length = struct.unpack(">i", raw[start:start + 4])[0]
    comp = raw[start + 4]
    payload = raw[start + 5:start + 4 + length]
    try:
        if comp == 1:
            return gzip.decompress(payload)
        if comp == 2:
            return zlib.decompress(payload)
        if comp == 3:
            return payload
    except Exception:
        return None
    return None


# ------------------------------------------------------------- heightmaps


def bits_for_height(height: int) -> int:
    bits = 1
    while (1 << bits) < height + 1:
        bits += 1
    return bits


def decode_heightmap(packed, bits: int, min_y: int):
    """Returns 256 absolute first-free-Y values (z-major) or None."""
    if packed is None or bits <= 0 or bits > 32:
        return None
    per_long = 64 // bits
    needed = (256 + per_long - 1) // per_long
    if len(packed) < needed:
        return None
    mask = (1 << bits) - 1
    out = []
    for i in range(256):
        slot, shift = i // per_long, (i % per_long) * bits
        out.append(((packed[slot] >> shift) & mask) + min_y)
    return out


# ---------------------------------------------------------------- blocks


def _unpack_packed_array(packed, palette_size, cells=4096, min_bits=4):
    """SimpleBitStorage layout for a section palette: palette indices.

    `cells` = 4096 for block states (16^3), `min_bits` = 4 (vanilla pads
    block-state palettes to at least 4 bits — observed: palette size 5 is
    stored as 4-bit indices, 256 longs for 4096 cells).
    """
    if palette_size <= 1:
        return [0] * cells
    bits = 1
    while (1 << bits) < palette_size:
        bits += 1
    padded = max(bits, min_bits)
    per_long = 64 // padded
    needed = (cells + per_long - 1) // per_long
    if len(packed) < needed:
        # writer may have used the unpadded bit count instead
        per_raw = 64 // bits
        needed_raw = (cells + per_raw - 1) // per_raw
        if len(packed) < needed_raw:
            return None
        padded, per_long, needed = bits, per_raw, needed_raw
    bits = padded
    mask = (1 << bits) - 1
    out = []
    for i in range(cells):
        slot, shift = i // per_long, (i % per_long) * bits
        out.append((packed[slot] >> shift) & mask)
    return out


def section_block_names(section):
    """Palette names for all 4096 cells of a section or None."""
    bs = section.get("block_states")
    if not isinstance(bs, dict):
        return None
    palette = bs.get("palette")
    if not palette:
        return None
    # Palette element forms seen in the wild:
    #   "minecraft:stone"                  (string list — both versions)
    #   {"Name": "minecraft:stone"}        (1.21.1 compounds)
    #   {"id": ..., "properties": {...}}   (26.3 compounds with properties)
    #   {"": "minecraft:stone"}            (26.3 nameless-member compounds)
    # Compare block ids — properties are irrelevant to geology.
    names = []
    for e in palette:
        if isinstance(e, str):
            names.append(e)
        elif isinstance(e, dict):
            if "Name" in e:
                names.append(e["Name"])
            elif "id" in e:
                names.append(e["id"])
            elif len(e) == 1:
                only = next(iter(e.values()))
                names.append(only if isinstance(only, str) else "?")
            else:
                names.append("?")
        else:
            names.append(str(e))
    if len(names) == 1:
        return names * 4096
    data = bs.get("data")
    if not data:
        return None
    idx = _unpack_packed_array(data, len(names))
    if idx is None:
        return None
    return [names[i] if 0 <= i < len(names) else "?" for i in idx]


def column_blocks(chunk, min_y, x, z, top_y, count, cache=None):
    """Block names from top_y-1 downward for column (x, z) local coords 0..15.

    `cache` may be a dict; decoded sections (Y -> 4096 names) are stored there
    so repeated columns in one chunk do not re-decode palettes.
    """
    out = []
    if cache is None:
        cache = {}
    sections = chunk.get("sections", [])
    lx, lz = x & 15, z & 15
    y = top_y - 1
    while len(out) < count and y >= min_y:
        sec_y = y >> 4
        if sec_y not in cache:
            found = None
            for s in sections:
                if s.get("Y") == sec_y:
                    found = section_block_names(s)
                    break
            cache[sec_y] = found
        names = cache[sec_y]
        if names is None:
            out.append("minecraft:void_air")  # missing section = air (or unparsed)
        else:
            local = ((y & 15) << 8) | (lz << 4) | lx
            out.append(names[local] if local < len(names) else "?unparsed")
        y -= 1
    return out


def section_biomes(section):
    """Palette names for the 64 biome cells (4x4x4) or None."""
    bs = section.get("biomes")
    if not isinstance(bs, dict):
        return None
    palette = bs.get("palette")
    if not palette:
        return None
    names = [e if isinstance(e, str) else str(e) for e in palette]
    if len(names) == 1:
        return names * 64
    data = bs.get("data")
    if not data:
        return None
    bits = 1
    while (1 << bits) < len(names):
        bits += 1
    for candidate in (bits, max(4, bits)):
        per_long = 64 // candidate
        needed = (64 + per_long - 1) // per_long
        if len(data) < needed:
            continue
        mask = (1 << candidate) - 1
        out = []
        for i in range(64):
            slot, shift = i // per_long, (i % per_long) * candidate
            out.append(names[(data[slot] >> shift) & mask])
        return out
    return None


def column_biome(chunk, x, z, y, cache=None):
    """Biome id at (x, z, y) local coords, or None."""
    if cache is None:
        cache = {}
    sec_y = y >> 4
    if sec_y not in cache:
        found = None
        for s in chunk.get("sections", []):
            if s.get("Y") == sec_y:
                found = section_biomes(s)
                break
        cache[sec_y] = found
    names = cache[sec_y]
    if names is None:
        return None
    idx = (((y >> 2) & 3) << 4) | (((z >> 2) & 3) << 2) | ((x >> 2) & 3)
    return names[idx] if idx < len(names) else None


# --------------------------------------------------------------- scanning


def iter_chunk_nbt(region_dir: Path):
    """Yields (chunk_x, chunk_z, nbt_root) for every present chunk."""
    for mca in sorted(region_dir.glob("*.mca")):
        parts = mca.stem.split(".")
        if len(parts) != 3 or parts[0] != "r":
            continue
        rx, rz = int(parts[1]), int(parts[2])
        raw = mca.read_bytes()
        for index in range(1024):
            payload = chunk_payload(raw, index)
            if payload is None:
                continue
            try:
                _, root = nbt_read(payload)
            except Exception:
                continue
            if not isinstance(root, dict) or "sections" not in root:
                continue
            cx = rx * 32 + (index % 32)
            cz = rz * 32 + (index // 32)
            yield cx, cz, root


def find_world_dir(root: Path) -> Path:
    """Locates the overworld region dir of a world root (26.3 and old layouts)."""
    modern = root / "dimensions" / "minecraft" / "overworld" / "region"
    if modern.is_dir():
        return modern
    legacy = root / "region"
    if legacy.is_dir():
        return legacy
    raise FileNotFoundError(f"no region dir under {root}")
