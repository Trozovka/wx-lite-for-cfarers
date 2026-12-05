# WX for Seafarers

**Weather chart for your voyage, made for slow internet at sea.** One small download, a few hundred KB, brings wind, pressure and tropical storms for your route. After that it works offline and reads like a weather fax.

**Why it matters.** Weather websites do not open on a ship's connection, and a weather fax is not always received. With this the Master sees the next days' weather on his route for the cost of one small email attachment.

One app, open source (GPLv3). Free with a 1-day forecast. A one-time Pro unlock inside the app gives the 10-day forecast.

It works like a weather fax on your phone: wind (Beaufort force 5 and above), highs and lows with isobars,
and tropical cyclones worldwide (Atlantic and East/Central Pacific from NHC; West Pacific typhoons, North Indian Ocean and Southern Hemisphere from JTWC). It downloads one small data file (a few hundred KB), not heavy map pictures,
then works without internet.

Note: this repo keeps its old name `wx-lite-for-cfarers` on purpose. The app downloads its weather data
from `trozovka.github.io/wx-lite-for-cfarers/`, and renaming the repo would cut off every installed copy.

Made by **John Winsome Munar**, Master Mariner ([captainmunar.com](https://captainmunar.com) · [GitHub](https://github.com/Trozovka)).

Keywords: marine weather, offline weather, weather fax, GRIB, wind, isobars, hurricane, tropical cyclone, satellite internet, VSAT, Android, seafarers, ship, open source, GPLv3.

---

## For seafarers

### Why it exists

At sea, data is limited and every megabyte counts. Normal weather apps assume
fast internet. This app opens fast, shows the last downloaded weather straight away, and only uses the
internet when you press **Sync now**.

### What it does

- Wind barbs (force 5 and above), highs and lows with central pressure, isobars every 4 hPa,
  tropical cyclone positions (NHC: Atlantic and East/Central Pacific; JTWC: West Pacific, North Indian Ocean, Southern Hemisphere), movement arrows for lows.
- Full-screen map you can move and zoom (no map downloads), 1-degree grid, and a crosshair that shows the
  exact lat/lon under it.
- Passage-plan area: up to 10 waypoints (degrees and minutes) joined in order, to mark the area of your voyage.
- Earlier/Later buttons to step through forecast hours, with the valid UTC date and time.
- Works fully offline after a sync. **Clear cache** frees space or forces a fresh download.
- Free: 1-day forecast. Pro unlock (one-time, inside the app): 10-day forecast.

### Get the app

- **Google Play:** the app is in closed testing now and opens to everyone when Google approves it. The link will be put here and on [captainmunar.com](https://captainmunar.com).
- **Direct download, for phones without Google Play:** the APK is on
  **[GitHub Releases](https://github.com/Trozovka/wx-lite-for-cfarers/releases)**, also reached from
  [captainmunar.com](https://captainmunar.com). Android asks you to allow installs from this source the first
  time. That is normal for a download outside Google Play. The Pro unlock is bought through Google Play, so the
  direct download has the 1-day forecast.

Open the app while you have internet and press **Sync now**. After that it works offline.

Questions or a fault to report: hello@captainmunar.com.

---

## For developers

### Tech stack

- **Kotlin, native Android** (plain Views; no Compose/Material, no Google Maps/Mapbox/OSM tiles), chosen to keep
  the APK, RAM and battery use small. Three Gradle modules: `:core` (all shared logic and the screen itself),
  `:play` (the Google Play build, with the Pro unlock through Google Play Billing) and `:app` (the
  direct-download build, without billing). Internal package names still say `wxlite`; they are kept so
  existing installs keep updating.
- **Data pipeline:** Python, pulling NOAA's public-domain GFS data (pressure/wind/temperature) and NHC
  tropical cyclone data, packed into a compact binary format (`.wxl`). NOAA data is public domain and free to pass on.
- **Hosting:** GitHub Actions (scheduled build) + GitHub Pages (static files). No server to run or pay for.
- **Coastlines:** Natural Earth 110m public-domain land data, bundled as a compact binary asset.

Not a fork: written from scratch.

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
./gradlew :play:assembleDebug  # the Google Play build, play/build/outputs/apk/debug/
./gradlew :app:assembleDebug   # the direct-download build, app/build/outputs/apk/debug/
```

Install the APK on an Android phone (sideload). A build you make yourself is signed with your own key, so
Google Play Billing will not answer it and Pro cannot be bought in it; see the licence note below.

### Backend (rebuilds the published weather data; not needed just to run the app)

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python build.py
```

It runs on a schedule via `.github/workflows/build-weather-data.yml`. Run it locally only when changing the pipeline.

## Licence

GNU General Public License, version 3. See [LICENSE](LICENSE) for the full text.

```
Copyright (c) 2026 John Winsome Munar
```

In plain words: you may read, build, change and share this code. If you pass on or publish a changed version,
you must publish your source code under the same licence and keep the copyright notice above.

Versions released before 6 December 2026 were under the MIT licence, and those copies stay under it.

**Name and icon.** The licence covers the code. The name "WX for Seafarers" and the app icon are not part of it.
A changed version must use its own name and its own icon, so users can tell it from the original.
