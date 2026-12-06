import json, os, sys, tempfile
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from cyclones import add_nhc_tracks, day_time_to_epoch, jtwc_track, nhc_track, parse_jtwc_bulletin

HERE = os.path.dirname(os.path.abspath(__file__))
# A real JTWC warning, fetched 6 December 2026 (public US Navy text).
BERTRAND = open(os.path.join(HERE, "fixtures", "jtwc_sh0527_2026-12-06.txt")).read()
NOW = datetime(2026, 12, 6, 11, 0, tzinfo=timezone.utc)


def epoch(y, mo, d, h):
    return int(datetime(y, mo, d, h, tzinfo=timezone.utc).timestamp())


def test_real_bulletin_gives_the_whole_forecast_track():
    track = jtwc_track(BERTRAND, NOW)
    assert track[0] == {"t": epoch(2026, 12, 6, 6), "lat": -5.1, "lon": 84.2, "kt": 90}
    assert track[1] == {"t": epoch(2026, 12, 6, 18), "lat": -4.9, "lon": 83.5, "kt": 90}
    # 12, 24, 36, 48, 60, 72 hours and on: at least seven positions, times running forward
    assert len(track) >= 7
    assert all(b["t"] > a["t"] for a, b in zip(track, track[1:]))
    assert track[6]["t"] == epoch(2026, 12, 9, 6) and (track[6]["lat"], track[6]["lon"]) == (-7.4, 80.4)
    assert all(-90 <= f["lat"] <= 90 and -180 <= f["lon"] <= 180 for f in track)


def test_real_bulletin_storm_keeps_every_old_field_and_gains_track():
    s = parse_jtwc_bulletin(BERTRAND, "sh0527", NOW)
    # what app versions up to 1.2.5 read: unchanged by the new key
    assert s["id"] == "jtwc-sh0527" and s["name"] == "Bertrand" and s["classification"] == "TC"
    assert s["pressure"] == "968" and (s["latitudeNumeric"], s["longitudeNumeric"]) == (-5.1, 84.2)
    assert s["track"][0]["lat"] == s["latitudeNumeric"] and s["track"][0]["lon"] == s["longitudeNumeric"]


def test_bulletin_without_forecast_has_no_track_key():
    text = """1. TROPICAL CYCLONE 05S (BELAL) WARNING NR 007
   WARNING POSITION:
   141800Z --- NEAR 20.4S 054.9E
   MAX SUSTAINED WINDS - 065 KT, GUSTS 080 KT
"""
    s = parse_jtwc_bulletin(text, "sh0526", NOW)
    assert s is not None and "track" not in s
    assert jtwc_track("nothing here", NOW) == []


def test_forecast_into_next_month_and_year():
    text = """   WARNING POSITION:
   301200Z --- NEAR 15.0N 130.0E
   MAX SUSTAINED WINDS - 050 KT, GUSTS 065 KT
   FORECASTS:
   12 HRS, VALID AT:
   310000Z --- 15.5N 129.0E
   MAX SUSTAINED WINDS - 055 KT, GUSTS 070 KT
   24 HRS, VALID AT:
   011200Z --- 16.0N 128.0E
   MAX SUSTAINED WINDS - 060 KT, GUSTS 075 KT
"""
    track = jtwc_track(text, datetime(2026, 12, 30, 15, 0, tzinfo=timezone.utc))
    assert [f["t"] for f in track] == [epoch(2026, 12, 30, 12), epoch(2026, 12, 31, 0), epoch(2027, 1, 1, 12)]
    assert [f["kt"] for f in track] == [50, 55, 60]


def test_day_time_near_month_ends():
    # read at 00:30 on the 1st: day 31 is yesterday, not a month ahead
    assert day_time_to_epoch(31, 18, 0, datetime(2027, 1, 1, 0, 30, tzinfo=timezone.utc)) == epoch(2026, 12, 31, 18)
    assert day_time_to_epoch(1, 6, 0, datetime(2026, 12, 31, 20, 0, tzinfo=timezone.utc)) == epoch(2027, 1, 1, 6)
    assert day_time_to_epoch(31, 0, 0, datetime(2026, 2, 10, 0, 0, tzinfo=timezone.utc)) in (epoch(2026, 1, 31, 0), epoch(2026, 3, 31, 0))
    assert day_time_to_epoch(40, 0, 0, NOW) is None


# The layout of an NHC forecast/advisory (TCM), shortened.
TCM = """
TROPICAL STORM ALBERTO FORECAST/ADVISORY NUMBER   4
NWS NATIONAL HURRICANE CENTER MIAMI FL       AL012024
0900 UTC THU JUN 20 2024

TROPICAL STORM CENTER LOCATED NEAR 22.3N  96.3W AT 20/0900Z
POSITION ACCURATE WITHIN  30 NM

PRESENT MOVEMENT TOWARD THE WEST OR 270 DEGREES AT  11 KT

ESTIMATED MINIMUM CENTRAL PRESSURE  993 MB
MAX SUSTAINED WINDS  45 KT WITH GUSTS TO  55 KT.

REPEAT...CENTER LOCATED NEAR 22.3N  96.3W AT 20/0900Z
AT 20/0600Z CENTER WAS LOCATED NEAR 22.3N  95.7W

FORECAST VALID 20/1800Z 22.3N  98.9W...INLAND
MAX WIND  30 KT...GUSTS  40 KT.

FORECAST VALID 21/0600Z 22.2N 102.0W...POST-TROP/REMNT LOW
MAX WIND  20 KT...GUSTS  30 KT.

FORECAST VALID 21/1800Z...DISSIPATED

REQUEST FOR 3 HOURLY SHIP REPORTS WITHIN 300 MILES OF 22.3N  96.3W
"""


def test_nhc_advisory_track():
    track = nhc_track(TCM, datetime(2024, 6, 20, 10, 0, tzinfo=timezone.utc))
    assert track == [
        {"t": epoch(2024, 6, 20, 9), "lat": 22.3, "lon": -96.3},
        {"t": epoch(2024, 6, 20, 18), "lat": 22.3, "lon": -98.9, "kt": 30},
        {"t": epoch(2024, 6, 21, 6), "lat": 22.2, "lon": -102.0, "kt": 20},
    ]
    assert nhc_track("no advisory text") == []


class FakeHttp:
    def __init__(self, text=None, fail=False):
        self.text, self.fail, self.urls = text, fail, []

    def get(self, url, timeout=0):
        self.urls.append(url)
        if self.fail:
            raise RuntimeError("no network")
        return self

    def raise_for_status(self):
        pass


def test_nhc_tracks_are_added_and_a_failure_leaves_the_file_untouched():
    storms = {"activeStorms": [
        {"id": "al012024", "name": "Alberto", "latitudeNumeric": 22.3, "longitudeNumeric": -96.3,
         "forecastAdvisory": {"url": "https://www.nhc.noaa.gov/text/MIATCMAT1.shtml"}},
        {"id": "al022024", "name": "NoLink"},
        {"id": "x", "name": "Elsewhere", "forecastAdvisory": {"url": "https://example.com/not-nhc"}},
    ]}
    with tempfile.TemporaryDirectory() as d:
        p = os.path.join(d, "storms.json")
        json.dump(storms, open(p, "w"))
        before = open(p, "rb").read()
        assert add_nhc_tracks(p, session=FakeHttp(fail=True)) == 0
        assert open(p, "rb").read() == before
        http = FakeHttp(TCM)
        assert add_nhc_tracks(p, session=http, now=datetime(2024, 6, 20, 10, 0, tzinfo=timezone.utc)) == 1
        assert http.urls == ["https://www.nhc.noaa.gov/text/MIATCMAT1.shtml"]     # only the NHC address is fetched
        after = json.load(open(p))["activeStorms"]
        assert len(after[0]["track"]) == 3 and "track" not in after[1] and "track" not in after[2]
        # every field that was there is still there, unchanged
        for old, new in zip(storms["activeStorms"], after):
            assert {k: v for k, v in new.items() if k != "track"} == old
        assert add_nhc_tracks(os.path.join(d, "missing.json")) == 0
