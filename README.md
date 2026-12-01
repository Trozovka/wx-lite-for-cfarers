# WX Free for Seafarers

**Weather chart for your voyage, made for slow ship internet.** One small download, a few hundred KB, brings wind, pressure and tropical storms for your route. After that it works offline and reads like a weather fax.

**Why it matters.** Weather websites do not open on a ship's connection, and a weather fax is not always received. With this the Master sees the next days' weather on his route for the cost of one small email attachment.

A small, offline marine weather app for ships on slow, expensive satellite internet. Free, with a 1-day forecast.

It works like a weather fax on your phone: wind (Beaufort force 5 and above), highs and lows with isobars,
and tropical cyclones worldwide (Atlantic and East/Central Pacific from NHC; West Pacific typhoons, North Indian Ocean and Southern Hemisphere from JTWC). It downloads one small data file (a few hundred KB), not heavy map pictures,
then works without internet.

Note: this repo keeps its old name `wx-lite-for-cfarers` on purpose. The app downloads its weather data
from `trozovka.github.io/wx-lite-for-cfarers/`, and renaming the repo would cut off every installed copy.

Made by **John Winsome Munar**, Master Mariner ([github.com/Trozovka](https://github.com/Trozovka)).

Need more days? **[WX Pro for Seafarers](https://trozovka.gumroad.com/l/wx-pro-for-seafarers)** has the 10-day forecast.

Keywords: marine weather, offline weather, weather fax, GRIB, wind, isobars, hurricane, tropical cyclone, satellite internet, VSAT, Marlink, Android, seafarers, ship.

---

## For seafarers

### Why it exists

Ships on satellite internet pay per megabyte and get very little of it. Normal weather apps assume
fast internet. This app opens fast, shows the last downloaded weather straight away, and only uses the
internet when you press **Sync now**.

### What it does

- 1-day forecast: wind barbs (force 5 and above), highs and lows with central pressure, isobars every 4 hPa,
  tropical cyclone positions (NHC: Atlantic and East/Central Pacific; JTWC: West Pacific, North Indian Ocean, Southern Hemisphere), movement arrows for lows.
- Full-screen map you can move and zoom (no map downloads), 1-degree grid, and a crosshair that shows the
  exact lat/lon under it.
- Passage-plan area: up to 10 waypoints (degrees and minutes) joined in order, to mark the area of your voyage.
- Earlier/Later buttons to step through forecast hours, with the valid UTC date and time.
- Works fully offline after a sync. **Clear cache** frees space or forces a fresh download.

### Install (no building needed)

1. Download the APK from **[GitHub Releases](https://github.com/Trozovka/wx-lite-for-cfarers/releases)** or
   **[Gumroad](https://trozovka.gumroad.com/l/wx-free-for-seafarers)** (free).
2. Open it on the phone. Android asks you to allow installs from this source the first time. That is normal,
   because this download is not from Google Play.
3. Open the app while you have internet and press **Sync now**. After that it works offline.

### Screenshot

_A screenshot of the main chart view belongs here (not yet added)._

### Pro version

**WX Pro for Seafarers** adds the full 10-day forecast. Price and download:
[trozovka.gumroad.com/l/wx-pro-for-seafarers](https://trozovka.gumroad.com/l/wx-pro-for-seafarers).
It is closed source and sold separately; this repo has no paid code.

---

## For developers

### Tech stack

- **Kotlin, native Android** (plain Views; no Compose/Material, no Google Maps/Mapbox/OSM tiles), chosen to keep
  the APK, RAM and battery use small. Split into a `:core` library module (all shared logic and the screen
  itself) and a thin `:app` module, so the private paid app depends on `:core` instead of copying it.
  Internal package names still say `wxlite`; they are kept so existing installs keep updating.
- **Data pipeline:** Python, pulling NOAA's public-domain GFS data (pressure/wind/temperature) and NHC
  tropical cyclone data, packed into a compact binary format (`.wxl`). See
  [Section 18 of PROJECT_SPEC.md](PROJECT_SPEC.md#18-data-source-decision-resolved-2026-08-03) for why NOAA.
- **Hosting:** GitHub Actions (scheduled build) + GitHub Pages (static files). No server to run or pay for.
- **Coastlines:** Natural Earth 110m public-domain land data, bundled as a compact binary asset.

Not a fork: no close open-source match was found (see `PROJECT_SPEC.md` Section 5).

### Build the Android app

Requires the Android SDK (platform 34, build-tools 34.0.0).

The simplest way to get the SDK is [Android Studio](https://developer.android.com/studio). For a command-line
setup instead (check [the official command-line tools page](https://developer.android.com/studio#command-line-tools-only)
for the current download link):

```bash
# Download and unpack the command-line tools (Linux example)
mkdir -p ~/android-sdk/cmdline-tools
cd ~/android-sdk/cmdline-tools
curl -o cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip cmdline-tools.zip && mv cmdline-tools latest
export ANDROID_HOME=~/android-sdk
export PATH="$PATH:$ANDROID_HOME/cmdline-tools/latest/bin"
yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-34" "build-tools;34.0.0"
```

Then, from the repo root:

```bash
cd android
export ANDROID_HOME=~/android-sdk   # wherever your SDK lives
./gradlew test          # run the unit tests
./gradlew assembleDebug # build app/build/outputs/apk/debug/app-debug.apk
```

Install the APK on an Android phone (sideload).

### Backend (rebuilds the published weather data; not needed just to run the app)

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python build.py
```

It runs on a schedule via `.github/workflows/build-weather-data.yml`. Run it locally only when changing the pipeline.

## License

MIT - see [LICENSE](LICENSE) for the full text.

```
Copyright (c) 2026 John Winsome Munar
Original Author: John Winsome Munar
```

All derivative works must retain this notice and preserve attribution to the original author.
