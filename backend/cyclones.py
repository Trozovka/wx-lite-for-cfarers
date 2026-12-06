"""Fetches active tropical cyclone data.

Two official sources, merged into one storms.json in NHC's format. App versions up
to 1.2.5 read only id, name, classification, pressure, latitudeNumeric and
longitudeNumeric, and take no notice of anything else. Newer versions also read the
optional key "track": the warning centre's forecast positions,

    "track": [{"t": <unix seconds UTC>, "lat": .., "lon": .., "kt": <max wind, optional>}, ...]

with the reported position first. A storm whose forecast cannot be read simply has
no "track"; the app then follows the storm in the model pressure instead.

- NHC CurrentStorms.json: Atlantic and Eastern/Central Pacific (~5 KB, structured).
- JTWC (US Navy Joint Typhoon Warning Center): Western Pacific typhoons, North
  Indian Ocean and Southern Hemisphere cyclones. JTWC has no JSON feed: its RSS
  lists each active warning as a plain-text bulletin (e.g. products/wp2826web.txt)
  in a fixed layout, which is parsed here.

Safety rule: a JTWC problem (feed down, layout changed, odd bulletin) must never
break the NHC part. Every JTWC step is best-effort: a bulletin that cannot be
read completely (name, position) is skipped, never guessed.
"""

import calendar
import re
from datetime import datetime, timedelta, timezone

import requests

NHC_URL = "https://www.nhc.noaa.gov/CurrentStorms.json"
JTWC_RSS_URL = "https://www.metoc.navy.mil/jtwc/rss/jtwc.rss"

# JTWC warning bulletins: wp = W Pacific, io = N Indian Ocean, sh = Southern Hemisphere.
# cp/ep are skipped: NHC is the official centre there and is already included.
_BULLETIN_LINK = re.compile(r"https?://[^\"'<>\s]+/products/((?:wp|io|sh)\d{4})web\.txt", re.I)

_HEADER = re.compile(
    r"(SUPER\s+TYPHOON|TYPHOON|TROPICAL\s+STORM|TROPICAL\s+DEPRESSION|TROPICAL\s+CYCLONE|CYCLONE|SUBTROPICAL\s+STORM)"
    r"\s+(\d{2}[A-Z])(?:\s*\(\s*([A-Z0-9][A-Z0-9 \-]*?)\s*\))?\s+WARNING",
    re.I,
)
_POSITION = re.compile(r"NEAR\s+(\d{1,2}\.\d)\s*([NS])\s+(\d{1,3}\.\d)\s*([EW])", re.I)
# A position with its time: "060600Z --- NEAR 5.1S 84.2E" (the warning position) and
# "061800Z --- 4.9S 83.5E" (forecasts; real bulletins leave out NEAR there).
_FIX = re.compile(r"(\d{2})(\d{2})(\d{2})Z\s*---\s*(?:NEAR\s+)?(\d{1,2}\.\d)\s*([NS])\s+(\d{1,3}\.\d)\s*([EW])", re.I)
_WINDS = re.compile(r"MAX\s+SUSTAINED\s+WINDS\s*-\s*(\d{2,3})\s*KT", re.I)
_PRESSURE = re.compile(r"MINIMUM\s+CENTRAL\s+PRESSURE\s+AT\s+\d{6}Z\s+IS\s+(\d{3,4})\s*MB", re.I)

_CLASS_CODE = {
    "SUPER TYPHOON": "STY",
    "TYPHOON": "TY",
    "TROPICAL STORM": "TS",
    "TROPICAL DEPRESSION": "TD",
    "TROPICAL CYCLONE": "TC",
    "CYCLONE": "TC",
    "SUBTROPICAL STORM": "SS",
}


def fetch_nhc(out_path):
    resp = requests.get(NHC_URL, timeout=30)
    resp.raise_for_status()
    with open(out_path, "wb") as f:
        f.write(resp.content)
    return resp.json()


def day_time_to_epoch(day, hour, minute, near):
    """A day-of-month and time from a bulletin ("DDHHMMZ") as unix seconds: the date
    with that day number nearest to [near] (a UTC datetime), so a forecast that runs
    into the next month, or a bulletin read just after midnight on the 1st, comes out
    right. None if there is no such day."""
    best = None
    for shift in (-1, 0, 1):
        month = near.month + shift
        year = near.year + (month - 1) // 12
        month = (month - 1) % 12 + 1
        if day < 1 or day > calendar.monthrange(year, month)[1] or hour > 23 or minute > 59:
            continue
        candidate = datetime(year, month, day, hour, minute, tzinfo=timezone.utc)
        if best is None or abs(candidate - near) < abs(best - near):
            best = candidate
    return int(best.timestamp()) if best else None


def _signed(value, hemisphere):
    return float(value) * (1 if hemisphere.upper() in ("N", "E") else -1)


def jtwc_track(text, now=None):
    """Forecast track from a JTWC warning bulletin: the warning position, then each
    forecast position, as dicts {t, lat, lon, kt}. Empty if fewer than two positions
    can be read (a track needs two)."""
    now = now or datetime.now(timezone.utc)
    start = text.upper().find("WARNING POSITION")
    if start < 0:
        return []
    # The remarks after the forecasts repeat positions in words; stop before them.
    end = text.upper().find("REMARKS:", start)
    body = text[start:end if end > 0 else len(text)]
    fixes = []
    near = now
    matches = list(_FIX.finditer(body))
    for i, m in enumerate(matches):
        t = day_time_to_epoch(int(m.group(1)), int(m.group(2)), int(m.group(3)), near)
        lat, lon = _signed(m.group(4), m.group(5)), _signed(m.group(6), m.group(7))
        if t is None or not (-90 <= lat <= 90 and -180 <= lon <= 180):
            continue
        if fixes and t <= fixes[-1]["t"]:
            continue  # times must run forward; anything else is not a forecast line
        fix = {"t": t, "lat": lat, "lon": lon}
        # the wind given for this position: the first one before the next position
        winds = _WINDS.search(body, m.end(), matches[i + 1].start() if i + 1 < len(matches) else len(body))
        if winds:
            fix["kt"] = int(winds.group(1))
        fixes.append(fix)
        near = datetime.fromtimestamp(t, tz=timezone.utc) + timedelta(hours=12)
    return fixes if len(fixes) >= 2 else []


# NHC forecast/advisory text (TCM): "... CENTER LOCATED NEAR 22.3N  96.3W AT 20/0900Z" and
# "FORECAST VALID 20/1800Z 22.3N  98.9W" / "OUTLOOK VALID 23/0600Z 30.0N  80.0W".
_NHC_NOW = re.compile(r"CENTER LOCATED NEAR\s+(\d{1,2}\.\d)([NS])\s+(\d{1,3}\.\d)([EW])\s+AT\s+(\d{2})/(\d{2})(\d{2})Z", re.I)
_NHC_FIX = re.compile(r"(?:FORECAST|OUTLOOK)\s+VALID\s+(\d{2})/(\d{2})(\d{2})Z\s+(\d{1,2}\.\d)([NS])\s+(\d{1,3}\.\d)([EW])", re.I)
_NHC_WIND = re.compile(r"MAX\s+WIND\s+(\d{1,3})\s*KT", re.I)


def nhc_track(text, now=None):
    """Forecast track from an NHC forecast/advisory: the same shape as jtwc_track."""
    now = now or datetime.now(timezone.utc)
    first = _NHC_NOW.search(text)
    if not first:
        return []
    t = day_time_to_epoch(int(first.group(5)), int(first.group(6)), int(first.group(7)), now)
    if t is None:
        return []
    fixes = [{"t": t, "lat": _signed(first.group(1), first.group(2)), "lon": _signed(first.group(3), first.group(4))}]
    matches = list(_NHC_FIX.finditer(text, first.end()))
    for i, m in enumerate(matches):
        near = datetime.fromtimestamp(fixes[-1]["t"], tz=timezone.utc) + timedelta(hours=12)
        t = day_time_to_epoch(int(m.group(1)), int(m.group(2)), int(m.group(3)), near)
        lat, lon = _signed(m.group(4), m.group(5)), _signed(m.group(6), m.group(7))
        if t is None or t <= fixes[-1]["t"] or not (-90 <= lat <= 90 and -180 <= lon <= 180):
            continue
        fix = {"t": t, "lat": lat, "lon": lon}
        winds = _NHC_WIND.search(text, m.end(), matches[i + 1].start() if i + 1 < len(matches) else len(text))
        if winds:
            fix["kt"] = int(winds.group(1))
        fixes.append(fix)
    return fixes if len(fixes) >= 2 else []


def add_nhc_tracks(path, session=None, timeout=30, now=None):
    """Adds "track" to each NHC storm in the storms file whose forecast/advisory can be
    fetched and read. Best-effort: on any problem the file is left exactly as it was.
    Returns the number of storms that got a track."""
    import json

    http = session or requests
    try:
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    except (OSError, ValueError):
        return 0
    added = 0
    for storm in data.get("activeStorms", []):
        try:
            url = (storm.get("forecastAdvisory") or {}).get("url")
            if not url or not url.startswith("https://www.nhc.noaa.gov/"):
                continue
            resp = http.get(url, timeout=timeout)
            resp.raise_for_status()
            track = nhc_track(resp.text, now)
            if track:
                storm["track"] = track
                added += 1
        except Exception:
            continue
    if added:
        with open(path, "w", encoding="utf-8") as f:
            json.dump(data, f)
    return added


def bulletin_ids_from_rss(rss_text):
    """Warning bulletin ids (e.g. 'wp2826') listed in the JTWC RSS, in order, no duplicates."""
    seen = []
    for m in _BULLETIN_LINK.finditer(rss_text):
        bid = m.group(1).lower()
        if bid not in seen:
            seen.append(bid)
    return seen


def parse_jtwc_bulletin(text, bulletin_id, now=None):
    """One JTWC warning bulletin -> storm dict in NHC's field names, or None if it
    cannot be read completely (no header or no position). The forecast positions are
    added as "track" when they can be read."""
    header = _HEADER.search(text)
    if not header:
        return None
    # The first NEAR position after "WARNING POSITION" is the current one;
    # later NEAR lines are forecasts.
    start = text.upper().find("WARNING POSITION")
    pos = _POSITION.search(text, start if start >= 0 else 0)
    if not pos:
        return None
    lat = float(pos.group(1)) * (1 if pos.group(2).upper() == "N" else -1)
    lon = float(pos.group(3)) * (1 if pos.group(4).upper() == "E" else -1)
    if not (-90 <= lat <= 90 and -180 <= lon <= 180):
        return None
    kind = re.sub(r"\s+", " ", header.group(1).upper())
    number = header.group(2).upper()
    raw_name = (header.group(3) or "").strip()
    name = raw_name.title() if raw_name and raw_name.upper() not in ("ONE", "INVEST") else number
    winds = _WINDS.search(text)
    pressure = _PRESSURE.search(text)
    storm = {
        "id": f"jtwc-{bulletin_id}",
        "name": name,
        "classification": _CLASS_CODE.get(kind, "TC"),
        "intensity": winds.group(1).lstrip("0") if winds else "",
        "pressure": pressure.group(1) if pressure else "",
        "latitudeNumeric": lat,
        "longitudeNumeric": lon,
        "source": "JTWC",
    }
    try:
        track = jtwc_track(text, now)
    except Exception:
        track = []
    if track:
        storm["track"] = track
    return storm


def fetch_jtwc(session=None, timeout=30):
    """All active JTWC storms (W Pacific, N Indian Ocean, S Hemisphere). Never raises
    for a single bad bulletin; raises only if the RSS itself cannot be fetched."""
    http = session or requests
    rss = http.get(JTWC_RSS_URL, timeout=timeout)
    rss.raise_for_status()
    storms = []
    for bid in bulletin_ids_from_rss(rss.text):
        try:
            resp = http.get(f"https://www.metoc.navy.mil/jtwc/products/{bid}web.txt", timeout=timeout)
            resp.raise_for_status()
            storm = parse_jtwc_bulletin(resp.text, bid)
            if storm:
                storms.append(storm)
        except Exception:
            continue
    return storms


def merge_into_storms_file(path, extra_storms):
    """Append extra storms to an NHC-format storms.json (created if missing)."""
    import json
    import os

    data = {"activeStorms": []}
    if os.path.exists(path):
        try:
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
        except (OSError, ValueError):
            data = {"activeStorms": []}
    data.setdefault("activeStorms", [])
    data["activeStorms"].extend(extra_storms)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f)
    return data


if __name__ == "__main__":
    import sys

    out_path = sys.argv[1] if len(sys.argv) > 1 else "storms.json"
    data = fetch_nhc(out_path)
    try:
        jtwc = fetch_jtwc()
    except Exception as e:
        print(f"JTWC not available: {e}")
        jtwc = []
    data = merge_into_storms_file(out_path, jtwc)
    storms = data.get("activeStorms", [])
    print(f"{len(storms)} active storm(s) ({len(jtwc)} from JTWC) -> {out_path}")
    for s in storms:
        print(f"  {s['name']} ({s['classification']}) at {s.get('latitudeNumeric')}, {s.get('longitudeNumeric')}, {s.get('pressure')} hPa")
