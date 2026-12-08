import os
import sys
from datetime import datetime, timezone

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from fresh_check import is_fresh
from tiles import all_tiles

NOW = datetime(2026, 12, 5, 11, 0, tzinfo=timezone.utc)  # newest ready run = 06Z


ALL = {t["id"]: {} for t in all_tiles()}


def test_same_run_is_fresh():
    assert is_fresh({"run_time": "2026-12-05T06:00:00+00:00", "tiles": ALL}, NOW)


def test_older_run_is_stale():
    assert not is_fresh({"run_time": "2026-12-05T00:00:00+00:00", "tiles": ALL}, NOW)


def test_same_run_without_the_new_northern_areas_is_stale():
    old24 = {k: v for k, v in ALL.items() if not k.startswith("lat60_")}
    assert len(old24) == 24
    assert not is_fresh({"run_time": "2026-12-05T06:00:00+00:00", "tiles": old24}, NOW)


def test_no_run_time_is_stale():
    assert not is_fresh({"run_time": None}, NOW)
    assert not is_fresh({}, NOW)
