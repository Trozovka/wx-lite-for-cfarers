import json, os, struct, sys, tempfile

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from bundle import pack_bundle, unpack_bundle, write_bundles
from schedule import forecast_hours


def wxl(hour, size=40):
    return b"WXL1" + bytes([hour % 251]) * size


def test_round_trip_and_hours_ascending():
    files = [(12, wxl(12)), (0, wxl(0, 7)), (6, b"")]
    data = pack_bundle(files)
    assert data[:4] == b"WXB1" and struct.unpack_from("<H", data, 4)[0] == 3
    assert unpack_bundle(data) == sorted(files)


def test_known_bytes_for_the_app_side_test():
    # The app's WxlBundleTest reads exactly these bytes: keep the two in step.
    data = pack_bundle([(6, b"\x01\x02\x03"), (240, b"\xff")])
    assert data.hex() == "5758423102000600030000000102" + "03" + "f000" + "01000000" + "ff"


def test_two_bundles_per_tile_no_hour_twice_single_files_untouched():
    with tempfile.TemporaryDirectory() as d:
        files = {}
        for h in forecast_hours():
            name = f"f{h:03d}.wxl"
            open(os.path.join(d, name), "wb").write(wxl(h, 30 + h))
            files[str(h)] = name
        before = {n: open(os.path.join(d, n), "rb").read() for n in files.values()}
        entries = write_bundles(d, files)
        assert [e["file"] for e in entries] == ["day1.wxb", "later.wxb"]
        assert entries[0]["hours"] == [0, 6, 12, 18, 24]
        assert sorted(entries[0]["hours"] + entries[1]["hours"]) == forecast_hours()
        # each bundle holds the very bytes of the single files
        for e in entries:
            for hour, data in unpack_bundle(open(os.path.join(d, e["file"]), "rb").read()):
                assert data == before[f"f{hour:03d}.wxl"]
        # and the single files are exactly as they were
        assert {n: open(os.path.join(d, n), "rb").read() for n in files.values()} == before


def test_tile_with_missing_hours():
    with tempfile.TemporaryDirectory() as d:
        open(os.path.join(d, "f000.wxl"), "wb").write(wxl(0))
        # one file only: no bundle (the single file is as cheap)
        assert write_bundles(d, {"0": "f000.wxl"}) == []
        open(os.path.join(d, "f006.wxl"), "wb").write(wxl(6))
        assert write_bundles(d, {"0": "f000.wxl", "6": "f006.wxl"}) == [{"file": "day1.wxb", "hours": [0, 6]}]
        assert not os.path.exists(os.path.join(d, "later.wxb"))


def test_old_apps_see_the_same_manifest():
    """What an app that knows nothing of bundles reads from the manifest (run_time,
    tiles -> files) is the same with and without the new key."""
    old = {"generated_at": "x", "run_time": "2026-12-06T06:00:00+00:00", "hours": [0, 6], "storms_file": "storms.json",
           "tiles": {"lat0_lon60": {"bounds": {"id": "lat0_lon60"}, "files": {"0": "f000.wxl", "6": "f006.wxl"}}}}
    new = json.loads(json.dumps(old))
    new["tiles"]["lat0_lon60"]["bundles"] = [{"file": "day1.wxb", "hours": [0, 6]}]

    def old_app_view(m):
        return (m["run_time"], {t: v["files"] for t, v in m["tiles"].items()})

    assert old_app_view(new) == old_app_view(old)
    stripped = json.loads(json.dumps(new))
    for t in stripped["tiles"].values():
        t.pop("bundles")
    assert stripped == old
