"""Orchestrates a full data build: every tile x every scheduled forecast
hour, plus cyclone data, into output/ with a manifest the app can read
to discover what's available.

Run for real (all 24 tiles x 27 hours = 648 fetches) inside GitHub
Actions on a schedule — not meant to be run at full scale from a dev
machine against NOMADS repeatedly. --tiles/--hours let you run a small
slice for testing.
"""

import argparse
import json
import os
import sys
import time
from datetime import datetime, timezone

from bundle import write_bundles
from cyclones import add_nhc_tracks, fetch_jtwc, fetch_nhc, merge_into_storms_file
from fetch import fetch
from pack import pack
from schedule import forecast_hours, resolution_step
from tiles import all_tiles

OUTPUT_DIR = "output"
REQUEST_DELAY_SECONDS = 2  # be a reasonable citizen of NOMADS' free service


def build(tile_filter=None, hour_filter=None, output_dir=OUTPUT_DIR):
    os.makedirs(output_dir, exist_ok=True)
    tiles = all_tiles()
    if tile_filter:
        tiles = [t for t in tiles if t["id"] in tile_filter]
    hours = forecast_hours()
    if hour_filter is not None:
        hours = [h for h in hours if h in hour_filter]

    manifest = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "run_time": None,
        "tiles": {},
        "hours": hours,
    }

    total = len(tiles) * len(hours)
    done = 0
    for tile in tiles:
        tile_dir = os.path.join(output_dir, tile["id"])
        os.makedirs(tile_dir, exist_ok=True)
        manifest["tiles"][tile["id"]] = {
            "bounds": tile,
            "files": {},
        }
        for hour in hours:
            done += 1
            grib_path = os.path.join(tile_dir, f"_tmp_f{hour:03d}.grib2")
            out_name = f"f{hour:03d}.wxl"
            out_path = os.path.join(tile_dir, out_name)
            print(f"[{done}/{total}] tile={tile['id']} hour={hour}", file=sys.stderr)
            try:
                try:
                    run_time = fetch(
                        grib_path,
                        forecast_hour=hour,
                        bbox=(tile["bottom_lat"], tile["top_lat"], tile["left_lon"], tile["right_lon"]),
                    )
                    # Pass the tile's own already-known bounds through to pack()
                    # instead of letting it re-derive them from the GRIB's raw
                    # (0..360-convention, wraparound-unsafe) longitude array --
                    # see pack.py's own docstring for why that was a real bug.
                    pack(
                        grib_path,
                        out_path,
                        step=resolution_step(hour),
                        bounds=(tile["bottom_lat"], tile["top_lat"], tile["left_lon"], tile["right_lon"]),
                    )
                    manifest["run_time"] = run_time.isoformat()
                    manifest["tiles"][tile["id"]]["files"][str(hour)] = out_name
                except Exception as e:
                    # One persistently-unavailable tile/hour (after fetch()'s
                    # own retries) shouldn't cost the other 647 files a whole
                    # 6-hour-stale cycle -- skip it, note it, keep going. The
                    # app treats a missing hour in the manifest as "not
                    # available yet", not an error.
                    print(f"  WARNING: skipping tile={tile['id']} hour={hour}: {e}", file=sys.stderr)
            finally:
                if os.path.exists(grib_path):
                    os.remove(grib_path)
            time.sleep(REQUEST_DELAY_SECONDS)
        # The same files once more, joined: fewer requests for the app on a slow line.
        # Extra files and one extra manifest key; the single files stay as they are,
        # so older app versions are not touched by this. Best-effort.
        try:
            bundles = write_bundles(tile_dir, manifest["tiles"][tile["id"]]["files"])
            if bundles:
                manifest["tiles"][tile["id"]]["bundles"] = bundles
        except Exception as e:
            print(f"  WARNING: no bundles for tile={tile['id']}: {e}", file=sys.stderr)

    storms_path = os.path.join(output_dir, "storms.json")
    try:
        fetch_nhc(storms_path)
        manifest["storms_file"] = "storms.json"
        # Forecast tracks for the NHC storms (an extra, optional key). Best-effort.
        try:
            print(f"NHC: forecast track for {add_nhc_tracks(storms_path)} storm(s)")
        except Exception as e:
            print(f"WARNING: NHC forecast tracks failed: {e}", file=sys.stderr)
    except Exception as e:
        print(f"WARNING: NHC cyclone fetch failed: {e}", file=sys.stderr)
        manifest["storms_file"] = None
    # West Pacific / Indian Ocean / Southern Hemisphere from JTWC. Best-effort:
    # a JTWC failure only means those basins are missing this cycle.
    try:
        jtwc = fetch_jtwc()
        merge_into_storms_file(storms_path, jtwc)
        manifest["storms_file"] = "storms.json"
        print(f"JTWC: {len(jtwc)} active storm(s)")
    except Exception as e:
        print(f"WARNING: JTWC cyclone fetch failed: {e}", file=sys.stderr)

    manifest_path = os.path.join(output_dir, "manifest.json")
    with open(manifest_path, "w") as f:
        json.dump(manifest, f, indent=2)

    return manifest


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--tiles", nargs="*", help="tile IDs to build (default: all)")
    ap.add_argument("--hours", nargs="*", type=int, help="forecast hours to build (default: all)")
    ap.add_argument("--output", default=OUTPUT_DIR)
    args = ap.parse_args()

    manifest = build(tile_filter=args.tiles, hour_filter=args.hours, output_dir=args.output)
    print(f"Built {sum(len(t['files']) for t in manifest['tiles'].values())} files", file=sys.stderr)
