# SARX Field Target & KML Recorder (Android)

Offline-first Android app (Kotlin + Jetpack Compose + Material 3) implementing [implementation_plan.md](implementation_plan.md) for the `sarx-drone` RescueSwarm workflow.

## What It Does
- Records field waypoints **100% offline** using `LocationManager.GPS_PROVIDER` + `GnssStatus.Callback` (no internet permission, no Play Services required).
- Averages `N` fresh distinct GNSS fixes per point (default `5`, optional outlier rejection) with live satellite count (`used/visible`) and accuracy indicator.
- Plots points in real time on an offline local East/North meter scatter plot (`Canvas`) with scale bar and live position dot.
- Auto-saves atomically (`.tmp` → rename) on every change so sessions survive app kills.
- Exports two exact formats:
  - **Clean OGC KML 2.2** (`<Placemark><Point>` only, `lon,lat,0.00`, 8 decimals, XML-escaped names)
  - **`staged_targets.json`** matching `sarx-drone/pi_scripts/record_targets.py` (2-space indent, 7 decimals)
- Shares via Android Share Sheet (`FileProvider`, including a generic `application/octet-stream` MIME toggle for picky messaging apps), saves anywhere via SAF **Save As**, and copies a plain-text coordinate summary.

## Build the `.apk` via GitHub Actions

This repo includes [.github/workflows/build-apk.yml](.github/workflows/build-apk.yml), which runs unit tests and builds `app-debug.apk` automatically on Ubuntu with JDK 17 + Gradle 8.11.1 (no local Android SDK needed).

> **Important:** Make sure `kml-project/` is its own Git repository before pushing.
> (When checked locally, `git status` walked up to a parent repository in your home folder.)

```powershell
cd C:\Users\Saketh\Documents\Projects\kml-project
git init -b main
git add .
git commit -m "Implement SARX KML Recorder Android app and GitHub Actions APK build"
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

Then download the APK:
1. Open your GitHub repository → **Actions** tab.
2. Open the **Build Android APK** workflow run (or trigger it manually via **Run workflow**).
3. Under **Artifacts**, download **`sarx-kml-recorder-debug-apk`** and unzip `app-debug.apk`.
4. Install on your phone:
   - Copy `app-debug.apk` to the phone and tap it (allow "Install unknown apps"), **or**
   - Over USB: `adb install -r app-debug.apk`

## Repo Compatibility Verification (`sarx-drone`)

After exporting files from the phone to your PC:

```powershell
python -c "import sys; sys.path.insert(0,'pi_scripts'); from saketh_servo import parse_kml; print(parse_kml('app_export.kml', 12.0))"
python -c "import sys; sys.path.insert(0,'pi_scripts'); from payload_delivery import load_targets; print(load_targets('staged_targets.json', None, 12.0))"
python -c "import sys; sys.path.insert(0,'pi_scripts'); from payload_delivery import load_targets; print(load_targets(None, 'app_export.kml', 12.0))"
```

Note: When feeding `>= 3` recorded points to `scout_sweep.py`, pass `--raw-waypoints` to fly them in exact recorded order instead of generating a lawnmower boundary sweep.
