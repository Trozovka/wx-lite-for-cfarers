import json, os, sys, tempfile
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from cyclones import bulletin_ids_from_rss, parse_jtwc_bulletin, merge_into_storms_file

TYPHOON = """WTPN31 PGTW 171500
MSGID/GENADMIN/JOINT TYPHOON WRNCEN PEARL HARBOR HI//
SUBJ/TYPHOON 28W (MAN-YI) WARNING NR 025//
RMKS/
1. TYPHOON 28W (MAN-YI) WARNING NR 025
   01 ACTIVE TROPICAL CYCLONE IN NORTHWESTPAC
   MAX SUSTAINED WINDS BASED ON ONE-MINUTE AVERAGE
    ---
   WARNING POSITION:
   171200Z --- NEAR 16.1N 120.5E
     MOVEMENT PAST SIX HOURS - 290 DEGREES AT 12 KTS
     POSITION ACCURATE TO WITHIN 015 NM
   PRESENT WIND DISTRIBUTION:
   MAX SUSTAINED WINDS - 090 KT, GUSTS 110 KT
    ---
   FORECASTS:
   12 HRS, VALID AT:
   180000Z --- NEAR 16.9N 118.4E
   MAX SUSTAINED WINDS - 080 KT, GUSTS 100 KT
REMARKS:
171500Z POSITION NEAR 16.3N 119.9E.
MINIMUM CENTRAL PRESSURE AT 171200Z IS 960 MB.
"""

SOUTH = """1. TROPICAL CYCLONE 05S (BELAL) WARNING NR 007
   WARNING POSITION:
   141800Z --- NEAR 20.4S 054.9E
   MAX SUSTAINED WINDS - 065 KT, GUSTS 080 KT
MINIMUM CENTRAL PRESSURE AT 141800Z IS 975 MB.
"""

UNNAMED_IO = """1. TROPICAL CYCLONE 03B (THREE) WARNING NR 002
   WARNING POSITION:
   020600Z --- NEAR 13.2N 087.1E
   MAX SUSTAINED WINDS - 035 KT, GUSTS 045 KT
"""

RSS = """<rss><channel><item><description><![CDATA[
<a href="https://www.metoc.navy.mil/jtwc/products/wp2826web.txt">TC Warning Text</a>
<a href='https://www.metoc.navy.mil/jtwc/products/wp2826web.txt'>again</a>
<a href="https://www.metoc.navy.mil/jtwc/products/io0326web.txt">IO</a>
<a href="https://www.metoc.navy.mil/jtwc/products/ep1526web.txt">EP (NHC covers)</a>
<a href="https://www.metoc.navy.mil/jtwc/products/abpwweb.txt">advisory, not a warning</a>
]]></description></item></channel></rss>"""


def test_typhoon_current_position_not_forecast():
    s = parse_jtwc_bulletin(TYPHOON, "wp2826")
    assert s["name"] == "Man-Yi" and s["classification"] == "TY"
    assert (s["latitudeNumeric"], s["longitudeNumeric"]) == (16.1, 120.5)
    assert s["pressure"] == "960" and s["intensity"] == "90"
    assert s["id"] == "jtwc-wp2826"


def test_southern_hemisphere_sign():
    s = parse_jtwc_bulletin(SOUTH, "sh0526")
    assert s["latitudeNumeric"] == -20.4 and s["longitudeNumeric"] == 54.9
    assert s["name"] == "Belal" and s["pressure"] == "975"


def test_unnamed_storm_keeps_number_name_and_missing_pressure_is_empty():
    s = parse_jtwc_bulletin(UNNAMED_IO, "io0326")
    assert s["name"] == "Three" or s["name"] == "03B"
    assert s["pressure"] == ""


def test_unreadable_bulletin_is_skipped():
    assert parse_jtwc_bulletin("NO TROPICAL WARNINGS TODAY", "wp0001") is None
    assert parse_jtwc_bulletin("1. TYPHOON 28W (X) WARNING NR 001\nno position here", "wp2801") is None


def test_rss_lists_only_wp_io_sh_warnings_once():
    assert bulletin_ids_from_rss(RSS) == ["wp2826", "io0326"]


def test_merge_appends_to_nhc_file_and_creates_missing():
    with tempfile.TemporaryDirectory() as d:
        p = os.path.join(d, "storms.json")
        json.dump({"activeStorms": [{"id": "al01", "name": "Ana"}]}, open(p, "w"))
        merge_into_storms_file(p, [{"id": "jtwc-wp2826", "name": "Man-Yi"}])
        assert [s["name"] for s in json.load(open(p))["activeStorms"]] == ["Ana", "Man-Yi"]
        p2 = os.path.join(d, "none.json")
        merge_into_storms_file(p2, [{"id": "x", "name": "Y"}])
        assert json.load(open(p2))["activeStorms"][0]["name"] == "Y"
