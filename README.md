# WX for Seafarers

**Weather chart for your voyage, made for slow internet at sea.** One small download, a few hundred KB, brings wind, pressure and tropical storms for your route. After that it works offline and reads like a weather fax.

**Why it matters.** Weather websites do not open on a ship's connection, and a weather fax is not always received. With this the Master sees the next days' weather on his route for the cost of one small email attachment.

One app, open source (GPLv3). Free with a 1-day forecast. A one-time Pro unlock inside the app gives the 10-day forecast.

It reads like a surface weather chart: isobars every 4 hPa, highs and lows, wind barbs, gale areas,
and tropical cyclones worldwide (Atlantic and East/Central Pacific from NHC; West Pacific typhoons, North Indian Ocean and Southern Hemisphere from JTWC).
Low pressure is coloured yellow to orange and strong wind (28 kt and more) purple, so you see at a glance where a low, a gale or a typhoon is and where it goes as you press Later.
It downloads small data files (tens to a few hundred KB), not heavy map pictures, then works without internet.

Note: this repo keeps its old name `wx-lite-for-cfarers` on purpose. The app downloads its weather data
from `trozovka.github.io/wx-lite-for-cfarers/`, and renaming the repo would cut off every installed copy.

Made by **John Winsome Munar**, Master Mariner ([captainmunar.com](https://captainmunar.com) · [GitHub](https://github.com/Trozovka)).

Keywords: marine weather, offline weather, weather fax, GRIB, wind, isobars, hurricane, tropical cyclone, satellite internet, VSAT, Android, seafarers, ship, open source, GPLv3.

---

## A small download, made for ship internet

The whole app is **0.7 MB** (under 1 MB). Many phone apps are far bigger, which uses a good part of a data allowance at sea. This one can be installed and updated even on a slow link, opens at once, and suits an older or cheaper phone.

It is small because it is written for Android itself, so the phone already has everything it needs. It carries no advertising and no tracking code, and it needs no account.

## How it is made

Every change is recorded here on GitHub. Automated tests run before a version goes out. Each release is signed, and the direct download comes with a checksum so you can confirm the file is the one I published. The source code is here for anyone to read.

## For seafarers

### Why it exists

At sea, data is limited and every megabyte counts. Normal weather apps assume
fast internet. This app opens fast, shows the last downloaded weather straight away, and only uses the
internet when you press **Download weather**. The size is shown before the download starts.

### What it does

- Isobars every 4 hPa with the pressure written on them, H and L with central pressure, land shaded.
- Colour for lows: yellow under 1000 hPa, then orange under 992, 984 and 976.
- Colour for strong wind: a see-through purple from 28 kt, a shade darker at 34, 48 and 64 kt. So a gale shows
  on a tropical route too, where the pressure seldom falls under 1000 hPa.
- Where each low goes over the next forecast times (dashed line, course and speed), and the track of each
  tropical cyclone (NHC: Atlantic and East/Central Pacific; JTWC: West Pacific, North Indian Ocean, Southern Hemisphere).
- Wind barbs that thin out as you zoom out, gale (34 kt) and storm (48 kt) areas outlined, with the strongest wind.
- Day chart (like a weather fax) and Night chart (dark, for the bridge at night). LEGEND button on the chart.
- Opens straight on the chart. Settings is at the top right. It is a full
  page: How to use, Night chart, Wind speed (knots, m/s, km/h or Beaufort), Pressure (hPa or inHg), Delete
  downloaded weather (with the size and time of the last download), Delete old weather by itself (after 7, 14
  or 30 days, or never), Remove the route file, Backup everything, Restore, Get Pro and Restore purchase
  (or Pro), Check for updates, Suggest an improvement, About.
- Units change only the words on the chart. The weather itself stays in knots and hPa, and wind barbs are
  always knots (a long feather is 10 kt).
- Full-screen chart you can move and zoom (no map downloads) and a crosshair that shows the exact lat/lon under it.
- Route: up to 50 waypoints (degrees and minutes), added one by one. Delete has Undo. These choose the
  sea areas of a "Your route" download.
- Route file: Route, then Show a route file, opens a .gpx (rte/rtept, wpt) or .rtz (IEC 61174) file from
  the phone and draws it over the chart in pink-red, on the day and the night chart. It is only shown:
  nothing is worked out from it and nothing is downloaded for it. It stays until Settings, Remove the route file.
  Files over 5 MB or 10000 points are refused with a plain message.
- Backup everything saves the settings, the typed waypoints and the route file in one small text file
  you put where you like. Restore shows what a backup holds and asks first; Undo puts things back.
  The weather and the Pro purchase are not in it (Google Play keeps the purchase).
- With no weather on the phone (first start, or after Delete) the weather for all sea areas loads by itself
  when the app opens, with the size shown on the chart and a Cancel button. When all the weather on the phone
  is past its last forecast time it is as good as none: the same sea areas load again by itself when the app
  opens. Once per opening, never in a loop. Weather still in date is never refreshed by itself.
  With no internet the chart says so, and Try again fetches when you are online.
- Download weather refreshes **Your route** or **This screen**, size shown first. Areas not refreshed keep
  their older forecast and the status line says so. A route download also takes the
  sea area of a tropical cyclone within about 900 nm of the route. A download that is cut off
  carries on where it stopped; weather already on the phone is not downloaded twice.
  The size shown first is worked out from measured file sizes, so it says "about". The choice also
  says how many bytes the last download used (as Android counted them) and when the weather was made.
  Nothing extra is asked of the server to show this.
- Earlier/Later buttons to step through the forecast, with the valid UTC date and time. The chart opens at the time nearest to now.
- Works fully offline after a download. Where no weather is downloaded the chart is hatched and says so.
- Weather covers 60 S to 90 N all the way round the world (see Coverage below).
- Free: 1-day forecast. Pro unlock (one-time, inside the app): 10-day forecast.

How much is downloaded (measured December 2026): a route through two sea areas is about 60 KB for 1 day and
about 200 KB for 10 days; the whole world is about 0.7 MB for 1 day and about 2.4 MB for 10 days.

### Coverage

Every sea from 60 S to 90 N, all longitudes, across 180 without a break: 30 sea areas of 30 x 60 degrees.
This takes in the Mediterranean, the Black Sea, the North Sea, the whole Baltic, Norway, the Barents Sea
(Murmansk), Iceland, the Bering Sea, Alaska, both coasts of the USA and the whole tropics. Not covered:
south of 60 S (Antarctic waters). A deep low whose centre is past 60 S is still marked at the edge.
The six areas north of 60 N were added in December 2026; where they are not on the phone the chart is hatched.
The chart is a plain latitude and longitude grid, so far north it is stretched east to west (at 80 N a degree
of longitude is drawn about six times too wide); the weather on it is still right.
The grid is 1 degree for days 1 to 3 and 2 degrees for days 4 to 10.

### Get the app

- **Google Play:** the app is in closed testing now and opens to everyone when Google approves it. The link will be put here and on [captainmunar.com](https://captainmunar.com).
- **Direct download, for phones without Google Play:** the APK is on
  **[GitHub Releases](https://github.com/Trozovka/wx-lite-for-cfarers/releases)**, also reached from
  [captainmunar.com](https://captainmunar.com). Android asks you to allow installs from this source the first
  time. That is normal for a download outside Google Play. The Pro unlock is bought through Google Play, so the
  direct download has the 1-day forecast.

Open the app while you have internet and press **Download weather**. After that it works offline.

Questions or a fault to report: hello@captainmunar.com.

---

## For developers

### Tech stack

- **Kotlin, native Android** (plain Views; no Compose/Material, no Google Maps/Mapbox/OSM tiles), chosen to keep
  the APK, RAM and battery use small. Gradle modules: `:core` (all shared logic and the screen itself),
  `:play` (the Google Play build, with the Pro unlock through Google Play Billing), `:app` (the
  direct-download build, without billing) and `:pictures` (not an app: draws the chart into PNG files on a
  computer, see below). Internal package names still say `wxlite`; they are kept so existing installs keep updating.
- **The chart is worked out on the phone** from the downloaded pressure and wind: isobars, highs and lows,
  the colour of lows, where each low goes, gale areas. All downloaded sea areas are joined into one grid first,
  so nothing breaks at the joins or at longitude 180.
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

### See the chart without a phone

The drawing code has no Android in it (it draws through the small `ChartSurface` interface), so the same
code draws the chart into PNG files on a computer:

```bash
cd android
./gradlew :pictures:test                       # one picture from the sample weather kept with the tests
WX_SAMPLE_DIR=/path/to/weather ./gradlew :pictures:test   # the full set, from a complete download
ls pictures/build/chart-pictures/
```

`WX_SAMPLE_DIR` is a folder laid out like the published data: one folder per sea area (`lat0_lon60/` ...)
with `f000.wxl`, `f006.wxl` ... inside. Look at the pictures after any change to the chart.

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
Tests for the parts that need no weather download: `python backend/tests/run_all.py`.

What is published, and what app versions read:

- `manifest.json`, `<sea area>/fNNN.wxl`, `storms.json`: read by every version. Their paths and layout must
  never change: installed apps depend on them.
- `<sea area>/day1.wxb` and `later.wxb` (bundles: the same `.wxl` files joined, fewer requests on a slow line)
  and the key `bundles` in the manifest: read by versions after 1.2.5, ignored by older ones.
- The key `track` on a storm in `storms.json` (the warning centre's forecast positions): read by versions
  after 1.2.5, ignored by older ones. Without it the app follows the cyclone in the model pressure.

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
