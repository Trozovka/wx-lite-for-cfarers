"""Packs the weather files of one tile into bundles: several forecast hours in one
download.

Why: on a ship's connection every request costs time and bytes on top of the
weather itself (about 0.7 KB and one round trip each). A 10-day forecast of one
tile is 27 files; as bundles it is 2 requests. Nothing is taken away: every
single .wxl file stays published exactly as before, so app versions that know
nothing about bundles (up to 1.2.5) keep working unchanged. A bundle holds the
same bytes as the single files, only joined.

Two bundles per tile, with no hour in both:
  day1.wxb   hours 0..24   (all of the 1-day forecast)
  later.wxb  hours 30..240 (the rest of the 10-day forecast)

Format (little-endian), read by the app's WxlBundle.kt:
  4s  magic  b"WXB1"
  H   count
  count times:
    H   forecast hour
    I   length of the file
    ..  the .wxl file, byte for byte
"""

import os
import struct

MAGIC = b"WXB1"
SPLIT_HOUR = 24
BUNDLES = (("day1.wxb", lambda h: h <= SPLIT_HOUR), ("later.wxb", lambda h: h > SPLIT_HOUR))


def pack_bundle(files):
    """files: list of (hour, bytes), any order -> bundle bytes, hours ascending."""
    files = sorted(files)
    out = [MAGIC, struct.pack("<H", len(files))]
    for hour, data in files:
        out.append(struct.pack("<HI", hour, len(data)))
        out.append(data)
    return b"".join(out)


def unpack_bundle(data):
    """Round-trip check: bundle bytes -> list of (hour, bytes)."""
    assert data[:4] == MAGIC, f"bad magic: {data[:4]}"
    (count,) = struct.unpack_from("<H", data, 4)
    pos = 6
    files = []
    for _ in range(count):
        hour, length = struct.unpack_from("<HI", data, pos)
        pos += 6
        files.append((hour, data[pos : pos + length]))
        pos += length
    assert pos == len(data), "bundle has bytes left over"
    return files


def write_bundles(tile_dir, files_by_hour):
    """Writes the bundles of one tile from its .wxl files already on disk.

    files_by_hour: the tile's manifest "files" dict, {"0": "f000.wxl", ...}.
    Returns the manifest entry: [{"file": "day1.wxb", "hours": [0, 6, ...]}, ...].
    A bundle that would hold fewer than two files is not written (the single file
    is as cheap)."""
    entries = []
    for name, wanted in BUNDLES:
        hours = sorted(int(h) for h in files_by_hour if wanted(int(h)))
        if len(hours) < 2:
            continue
        files = []
        for hour in hours:
            with open(os.path.join(tile_dir, files_by_hour[str(hour)]), "rb") as f:
                files.append((hour, f.read()))
        with open(os.path.join(tile_dir, name), "wb") as f:
            f.write(pack_bundle(files))
        entries.append({"file": name, "hours": hours})
    return entries


if __name__ == "__main__":
    # Bundles for an output folder that is already built: python bundle.py output
    import json
    import sys

    out_dir = sys.argv[1] if len(sys.argv) > 1 else "output"
    with open(os.path.join(out_dir, "manifest.json")) as f:
        manifest = json.load(f)
    for tile_id, tile in manifest["tiles"].items():
        tile["bundles"] = write_bundles(os.path.join(out_dir, tile_id), tile["files"])
    with open(os.path.join(out_dir, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=2)
    print(f"bundles written for {len(manifest['tiles'])} tiles")
