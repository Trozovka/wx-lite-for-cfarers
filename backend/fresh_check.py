"""Says whether the published weather data is already from the newest GFS run.

The workflow is started every hour because GitHub starts scheduled jobs late
or not at all. This check lets the extra starts end in a few seconds instead
of building the same data again.

Prints "fresh" (nothing to do) or "stale" (build). Any doubt = "stale".
"""
import json
import sys
import urllib.request
from datetime import datetime

from fetch import latest_available_run


def is_fresh(manifest, now=None):
    run_time = manifest.get("run_time")
    if not run_time:
        return False
    return datetime.fromisoformat(run_time) >= latest_available_run(now)


if __name__ == "__main__":
    state = "stale"
    try:
        with urllib.request.urlopen(sys.argv[1], timeout=30) as r:
            if is_fresh(json.load(r)):
                state = "fresh"
    except Exception as e:  # no manifest, no network: build
        print(f"check failed: {e}", file=sys.stderr)
    print(state)
