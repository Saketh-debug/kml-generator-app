# Android Field Target & KML Recorder — Implementation Plan

> **Short Answer: Yes, this is completely possible and straightforward to build.**
> Android exposes GNSS hardware (including live satellite counts via `GnssStatus`), local persistent storage, Storage Access Framework ("Save As"), and the native Share Sheet (`Intent.ACTION_SEND`) to share `.kml` and `staged_targets.json` files to WhatsApp, Telegram, Gmail, Google Drive, Slack, Discord, Quick Share, etc. — **100% offline during field recording** (no internet or cell signal required).

---

## 1. Finalized Decisions

| Decision | Choice | Impact on Design |
| :--- | :--- | :--- |
| **Platform & Stack** | **Android only** | **Native Kotlin + Jetpack Compose** (tiny APK, direct `LocationManager`/`FusedLocationProviderClient`, live GNSS satellite count via `GnssStatus.Callback`, full `FileProvider` MIME control). |
| **KML Format** | **Clean & safest only (for now)** | Strictly emits minimal OGC KML 2.2 with **`<Placemark><Point>` entries only** (matching [sweep_preview.kml](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/sweep_preview.kml) and `export_waypoints_kml()`). `<Polygon>` export is deferred to Phase 3. |
| **JSON Export** | **Included in MVP** | One-tap export & share of **`staged_targets.json`** in the exact format produced by [record_targets.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/record_targets.py) for direct use with `payload_delivery.py --targets`. |
| **Connectivity / Map** | **Offline-first (no internet assumed)** | Core UX uses a **local North/East scatter plot** rendered on a Compose `Canvas` (works 100% offline). Optional online/cached tile map layer is deferred to Phase 3. |

---

## 2. Project Context & How the Repo Uses KML / JSON

This workspace (`sarx-drone`) is a multi-drone Search-and-Rescue (NIDAR RescueSwarm) stack with:
- **Scout Drone** ([scout_sweep.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/scout_sweep.py), [kml_coverage.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/kml_coverage.py), `pi_scout_pixhawk_direct.py`, `pi_scout_runner.py`): Flies a lawnmower sweep or raw ordered waypoints from a `.kml` file and logs confirmed survivor coordinates to `scout_survivors.json` + streams them to the Ground Station via MAVLink `TUNNEL`.
- **Payload Delivery Drone** ([payload_delivery.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/payload_delivery.py), [pi_delivery_vision.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/geotag_vid_detection/pi_delivery_vision.py)): Loads target coordinates from `--targets` (JSON such as `staged_targets.json` or `scout_survivors.json`) **or directly from a `.kml` file** via `--targets` / `--kml`, visually centers over each survivor's head using a VisDrone YOLO11n NCNN model + attitude-compensated raycasting, descends, and triggers Pixhawk AUX servos.
- **Standalone Waypoint / Servo Scripts** ([saketh_servo.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/saketh_servo.py), `saketh.py`, `saketh2.py`, `saketh_detect_land.py`, `saketh_person_servo.py`, [guided.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/guided.py)): Fly ordered `.kml` waypoints directly.
- **Ground Station & Pi Bridge** ([swarm_launcher.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/ground_station/swarm_launcher.py), [ground_launcher.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/ground_station/ground_launcher.py), [pi_cmd_bridge.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/pi_cmd_bridge.py), [remote_cmd_codec.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/common/remote_cmd_codec.py)): Compresses `.kml` files with `zlib`, CRC32-verifies them, chunks them into 124-byte MAVLink 2 `TUNNEL` payloads (`MSG_KML_META` + `MSG_KML_CHUNK`), and atomically saves them to `pi_scripts/<name>.kml` on the Pi.
- **Current Field Target Recorder** ([record_targets.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/record_targets.py)): Interactive SSH CLI that connects to the Pixhawk over MAVLink (`udpin:127.0.0.1:14552`), waits for a 3D GPS fix (`sats >= 6`, `hdop <= 3.0`), averages `N=5` live samples per point when the user presses `ENTER`, supports `u` (undo), `l` (list with haversine spacing from previous point), and `q` (save & quit), and writes `pi_scripts/staged_targets.json`.

---

## 3. Exact Output Formats (KML & JSON)

### A. Valid Repo KML Syntax (What Exists vs. What the App Will Emit)

Existing Google Earth Web exports in this repo (e.g., [boundary_cricket_ground.kml](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/boundary_cricket_ground.kml), [north-south_cricket_ground.kml](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/north-south_cricket_ground.kml), [car_parking.kml](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/car_parking.kml)) contain heavy boilerplate (`xmlns:gx`, `xmlns:ex`, `<ex:extension>base64;...</ex:extension>`, `<gx:CascadingStyle>`, `<StyleMap>`, `<LookAt>`, `<styleUrl>`). Every parser in this repo **ignores** all of that metadata, and it bloats uploads over the ESP-NOW MAVLink `TUNNEL` link.

Instead, the app will emit **clean minimal OGC KML 2.2** matching [sweep_preview.kml](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/sweep_preview.kml) and `export_waypoints_kml()` in [kml_coverage.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/kml_coverage.py#L569-L601):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
<Document>
  <name>field_2026-12-24_1455</name>
  <Placemark>
    <name>WP1</name>
    <Point>
      <coordinates>78.36636781,17.51933612,0.00</coordinates>
    </Point>
  </Placemark>
  <Placemark>
    <name>WP2</name>
    <Point>
      <coordinates>78.36658839,17.51933702,0.00</coordinates>
    </Point>
  </Placemark>
</Document>
</kml>
```

#### Parser Compatibility Across the Codebase

| Consumer | Parser | Compatibility with Clean `<Placemark><Point>` KML |
| :--- | :--- | :--- |
| `saketh_servo.py`, `payload_delivery.py`, `saketh_person_servo.py`, `scout_sweep.py --raw-waypoints` | `saketh_servo.parse_kml()` | Reads every `<coordinates>` tag in exact document order (`lon,lat[,alt]`), ignores namespace prefix, removes consecutive duplicates within `1e-9°`, ignores altitude by default (`payload_delivery.py` always sets `use_kml_alt=False`). |
| `saketh.py`, `saketh2.py`, `saketh_detect_land.py`, `guided.py` | Local `parse_kml()` / `load_waypoints_from_kml()` | Reads every `<coordinates>` tag in exact document order. Writing `0.00` avoids unintended 600 m+ AMSL climbs in scripts that honor positive KML altitudes (`guided.py` if `OVERRIDE_WAYPOINT_ALT = False`). |
| `kml_coverage.py`, `scout_sweep.py` (default mode) | `parse_kml_boundary_with_kind()` | Falls back cleanly to `<Point>...<coordinates>` when `>= 3` unique points exist (deduped at `1e-8°`). **Note:** pass `--raw-waypoints` to `scout_sweep.py` if you want it to fly the points in exact recorded order instead of auto-planning a lawnmower boundary sweep. |
| `pi_cmd_bridge.py` | `KmlReceiver` | Requires basename ending in `.kml` (case-insensitive); ~150 bytes/point means minimal `zlib`-compressed MAVLink `TUNNEL` chunks. |

#### Strict Rules Enforced by `KmlSerializer`
1. **Only `<Placemark><Point>` elements** — never mix `<Polygon>` or `<LineString>` with `<Point>` (since `saketh_servo.parse_kml()` scrapes *all* `<coordinates>` tags and would duplicate/corrupt order).
2. **Coordinate order is strictly `lon,lat,alt`** (longitude first, latitude second; 8 decimal places = ~1.1 mm resolution).
3. **Altitude written as `0.00`** by default (safe across all scripts; avoids phone WGS84/MSL height quirks).
4. **Strict XML escaping** for `<name>` (`&`, `<`, `>`, `"`, `'`).
5. **Valid UTF-8, single trailing newline, sanitized `.kml` filename** (no path separators or illegal chars).

### B. `staged_targets.json` Export (Exact `record_targets.py` Format)

Matches `save_targets_json()` in [record_targets.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/record_targets.py#L27-L37) byte-for-byte (7 decimal places on `lat`/`lon`, 2-space indent, trailing newline):

```json
{
  "targets": [
    {
      "id": 1,
      "lat": 17.5193361,
      "lon": 78.3663678
    },
    {
      "id": 2,
      "lat": 17.5193370,
      "lon": 78.3665884
    }
  ]
}
```

Directly accepted by `payload_delivery.py --targets staged_targets.json`.

---

## 4. Comparison: `pi_scripts/record_targets.py` vs. Android App

| Feature | `pi_scripts/record_targets.py` | Proposed Android App |
| :--- | :--- | :--- |
| **GPS Source** | Pixhawk GPS via MAVLink (`udpin:127.0.0.1:14552`) | Android GNSS (`LocationManager` / `FusedLocationProviderClient`) + `GnssStatus` satellite count |
| **Quality Gate** | `fix_type >= 3`, `sats >= 6`, `hdop <= 3.0` | Horizontal accuracy `<= 5.0 m` (configurable, warns if exceeded) + live satellite count (`used/total`) |
| **Averaging** | 5 samples @ `0.15 s` interval | Configurable `N` fresh distinct fixes (default `5`, optional outlier rejection) |
| **Controls** | `ENTER` record, `u` undo, `l` list, `q` quit | **Record Point**, **Undo Last**, **List (N)**, **Stop / Quit Recording** |
| **Outputs** | Overwrites `pi_scripts/staged_targets.json` | Clean `<Placemark><Point>` **`.kml`** (auto-updated on every point) **+ `staged_targets.json`** |
| **Post-Recording** | File sits on Pi | **Share Sheet** (WhatsApp, Telegram, Email, Drive, Quick Share, etc.) + **Save As** (SAF) + Clipboard summary |
| **Offline Field Use** | Requires Pixhawk + Pi + battery + SSH | **100% standalone phone, zero internet required** |

---

## 5. Feasibility & Android-Specific Caveats

### Is It Possible?
**Yes — completely feasible** with standard Android SDK APIs, no backend server, no API keys, and zero network dependencies during recording.

### Real-World Caveats
1. **Phone GPS vs. Pixhawk GPS Accuracy**
   - Modern Android phones under open sky typically get **~2–5 m CEP** (better on dual-frequency L1+L5 devices; degraded near buildings/trees/body shadowing).
   - For `payload_delivery.py`, ~2–5 m is **more than sufficient** because the drone performs downward-camera visual head-centering on arrival.
   - Averaging `5–10` fresh distinct fixes while holding the phone still away from your body improves repeatability.
2. **Offline GNSS Cold Start (No Cell/Wi-Fi)**
   - Without A-GPS data, the first 3D fix outdoors can take **15–45 seconds**.
   - Show a clear `Acquiring GPS fix... (sats used/visible)` indicator and use `LocationManager.GPS_PROVIDER` directly (or fallback alongside `FusedLocationProviderClient`) so pure satellite GNSS works reliably in Airplane Mode without Google Play Services complaining about disabled network location.
3. **Social Media Sharing Quirks**
   - **Document-friendly apps (work natively with `.kml` and `.json`):** WhatsApp (as Document), Telegram, Gmail/Email, Google Drive, Slack, Discord, Microsoft Teams, Quick Share, Files app.
   - **Media-only platforms (Instagram, Facebook feed, X, Snapchat):** Usually reject raw `.kml`/`.json` attachments in the share sheet.
   - **Solution:** Share `.kml` with `application/vnd.google-earth.kml+xml` (plus a fallback toggle for `application/octet-stream` if a target app hides itself), `.json` with `application/json`, and provide a **Copy Coordinates Summary** button for text-only platforms.
4. **Android Scoped Storage (Android 10+)**
   - Active sessions auto-save atomically (`.tmp` → rename) inside app-private storage (`filesDir/sessions/<id>/`) so nothing is ever lost if the app is backgrounded or killed.
   - Sharing uses `androidx.core.content.FileProvider` (`FLAG_GRANT_READ_URI_PERMISSION`).
   - Saving to `Downloads` or any user folder uses Storage Access Framework (`Intent.ACTION_CREATE_DOCUMENT`).
5. **Battery / Screen & Permissions**
   - Request foreground `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` cleanly (with a "Grant in Settings" deep link if denied).
   - Use `FLAG_KEEP_SCREEN_ON` on the active Recorder screen so the screen doesn't lock between points (no background location permission needed).

---

## 6. Architecture & Tech Stack (Native Android / Kotlin)

- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (high-contrast outdoor-readable dark/light theme with large one-thumb buttons)
- **Architecture:** Single-Activity MVVM with `StateFlow` (`MainActivity` → Compose Navigation → `RecorderViewModel`)
- **Location:** `LocationManager.GPS_PROVIDER` (works 100% offline in Airplane Mode) + `GnssStatus.Callback` for live `usedInFix / visible` satellite count (optional Play Services `FusedLocationProviderClient` toggle if desired later, though pure `GPS_PROVIDER` guarantees zero Play Services dependency)
- **Persistence:** Atomic JSON draft file (`session.json`) + atomically rewritten `<session_name>.kml` on every point add/undo/delete/rename
- **Sharing & Export:** `FileProvider` + `Intent.ACTION_SEND` (share sheet) + `ActivityResultContracts.CreateDocument` (Save As) + `ClipboardManager`
- **Offline Visualization:** Custom Jetpack Compose `Canvas` plotting points in local East/North meters (using equirectangular projection around the session centroid, matching [kml_coverage.py](file:///c:/Users/Saketh/Documents/Projects/sarx-drone/pi_scripts/kml_coverage.py#L36-L42)) with numbered pins, connecting path, and live GPS dot
- **Keep Awake:** `LocalView.current.keepScreenOn = true` while on the Recorder screen
- **Haptics / Audio:** `HapticFeedbackType.LongPress` + optional short `ToneGenerator` beep on point captured

### Suggested Module Layout (New Standalone Folder, e.g. `android_kml_recorder/`)

```text
android_kml_recorder/
├── app/src/main/
│   ├── AndroidManifest.xml                  # ACCESS_FINE_LOCATION + FileProvider
│   ├── res/xml/file_paths.xml               # Exposes filesDir/exports/ to FileProvider
│   └── java/com/sarx/kmlrecorder/
│       ├── data/
│       │   ├── Models.kt                    # RecordedPoint, RecordingSession, GpsSnapshot
│       │   ├── GeoMath.kt                   # haversineMeters(), localEastNorth(), totalPathMeters()
│       │   ├── KmlSerializer.kt             # Minimal <Placemark><Point> OGC KML 2.2 writer + validator
│       │   ├── TargetsJsonSerializer.kt     # Exact record_targets.py staged_targets.json writer
│       │   └── SessionRepository.kt         # Atomic .tmp -> rename draft & export persistence
│       ├── location/
│       │   └── OfflineGnssTracker.kt        # GPS_PROVIDER + GnssStatus + N-sample averager
│       ├── export/
│       │   └── ExportShareHelper.kt         # FileProvider share intents, SAF Save As, text summary
│       └── ui/
│           ├── HomeScreen.kt                # New/resume session, settings (samples, accuracy gate)
│           ├── RecorderScreen.kt            # Live GPS HUD, offline EN plot, Record/Undo/List/Quit
│           ├── PointListScreen.kt           # List with Haversine spacing, rename, delete, reorder
│           ├── ExportShareScreen.kt         # Summary, KML/JSON validation, Share & Save buttons
│           └── RecorderViewModel.kt         # State machine tying GPS, store, and serializers
└── app/src/test/java/com/sarx/kmlrecorder/
    ├── KmlSerializerTest.kt                 # Well-formed XML, lon,lat order, escaping, dedup
    ├── TargetsJsonSerializerTest.kt         # Exact JSON schema matching record_targets.py
    └── GeoMathTest.kt                       # Haversine & EN projection accuracy checks
```

> Keeping it in a dedicated directory (or separate repo) ensures zero impact on existing Python/Pi code.

---

## 7. Screen Flow & UX Plan

```mermaid
flowchart LR
    H["Home / New Session"] --> R["Active Recorder (Offline)"]
    R <--> L["List / Edit Points"]
    R -->|"Stop / Quit"| E["Export & Share (.kml / .json)"]
    E -->|"Back to Recording"| R
    E -->|"New Session"| H
```

1. **Home / New Session Screen**
   - Session name input (default: `field_YYYY-MM-DD_HHmm`, sanitized automatically).
   - Quick GPS settings: `Samples per point` (default `5`), `Max accuracy warning` (default `5.0 m`).
   - Resume unfinished session or open previously saved sessions to re-export/re-share.
2. **Active Recorder Screen** (mirrors `record_targets.py`)
   - **Top Status Banner:** Color-coded GPS badge (`READY ±2.4 m • 14 sats` green / `WEAK ±8.1 m` amber / `NO FIX` red) + live `lat`, `lon`, and point count.
   - **Center Offline Plot:** Compose `Canvas` showing recorded points in local East/North meters with path lines, sequential labels (`#1`, `#2`, ...), scale bar, and live user position dot.
   - **Bottom One-Thumb Controls:**
     - **RECORD POINT** (large primary button — shows live averaging progress `3/5`, disables double-taps during capture, fires haptic + optional beep when saved, immediately appends to the session `.kml` and draft)
     - **Undo Last** (removes last point with undo toast/confirmation)
     - **List (N)** (opens Point List screen)
     - **Stop / Quit Recording** (confirms and opens Export & Share screen)
3. **List / Manage Points Screen**
   - Lists every recorded point: `#id`, editable name (default `WP1`, `WP2`, ...), `lat, lon` (7 decimals), `±accuracy`, samples averaged, and **distance from previous point (`+XX.X m from #k`)** just like `record_targets.py:print_targets()`.
   - Actions: rename point, delete single point, drag-to-reorder (with auto-renumbering option for `id` in JSON / `WP<n>` in KML).
4. **Stop / Quit → Export & Share Screen**
   - Summary card: total points, total path distance (m), average GPS accuracy, KML byte size + estimated MAVLink `TUNNEL` chunk count (`swarm_launcher.py` hint), and validation status (`Valid SARX KML`).
   - **Export & Share Actions:**
     - **Share `.kml`** → OS Share Sheet (`application/vnd.google-earth.kml+xml`, plus optional "Generic file" toggle using `application/octet-stream`)
     - **Save `.kml` to Device** → SAF Save As (`<session_name>.kml`)
     - **Share `staged_targets.json`** → OS Share Sheet (`application/json`)
     - **Save `staged_targets.json`** → SAF Save As (`staged_targets.json`)
     - **Copy Coordinates Text** → Clipboard summary for text-only social media apps
   - Navigation: **Resume Recording** or **Start New Session**.

---

## 8. Phased Implementation Roadmap

### Phase 1 — Core Offline Android MVP
1. Scaffold Kotlin + Jetpack Compose project (`minSdk 26`, `targetSdk 35`) with zero internet permission needed (`ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` only).
2. Build `OfflineGnssTracker` (`LocationManager.GPS_PROVIDER` + `GnssStatus.Callback` + `N`-sample fresh-fix averager with accuracy badge and optional outlier drop).
3. Build `GeoMath`, `KmlSerializer` (clean `<Placemark><Point>` OGC KML 2.2 + validator), `TargetsJsonSerializer` (exact `record_targets.py` JSON format), and atomic `SessionRepository`.
4. Build `HomeScreen`, `RecorderScreen` (including offline local EN `Canvas` plot + keep-screen-awake + haptic feedback), `PointListScreen` (Haversine distances, rename, delete, undo), and `ExportShareScreen`.
5. Wire `FileProvider` Share Sheet and SAF Save As for both **`.kml`** and **`staged_targets.json`**, plus clipboard plain-text summary.
6. Write JVM unit tests for `KmlSerializer`, `TargetsJsonSerializer`, and `GeoMath`.

### Phase 2 — Field Polish & Repo Verification
1. Verify exported `.kml` and `staged_targets.json` directly against `sarx-drone` Python parsers (`saketh_servo.parse_kml`, `kml_coverage.parse_kml_boundary_with_kind`, `payload_delivery.load_targets`) and `swarm_launcher.py` KML upload.
2. Add session history list (re-open, re-share, delete old sessions) and drag-to-reorder points.
3. Add configurable audio beep toggle and "Generic MIME type" share toggle for stubborn messaging apps.
4. Outdoor Airplane Mode test walk + real-world sharing test across WhatsApp (Document), Telegram, Gmail, Drive, and Quick Share.

### Phase 3 — Optional Future Enhancements (Out of Scope for Now)
1. Optional `<Polygon>` boundary KML export mode (`<outerBoundaryIs><LinearRing>`) for `scout_sweep.py` / `kml_coverage.py`.
2. Optional online/cached satellite map tile layer when internet happens to be available.
3. Optional point notes (`<description>` tag in KML) and QR/local Wi-Fi transfer directly to the Ground Station laptop.

---

## 9. Verification Checklist (Once Built)

1. **Repo Compatibility Checks (transfer files from phone to PC):**
   - `python -c "import sys; sys.path.insert(0,'pi_scripts'); from saketh_servo import parse_kml; print(parse_kml('app_export.kml', 12.0))"`
   - `python -c "import sys; sys.path.insert(0,'pi_scripts'); from payload_delivery import load_targets; print(load_targets('staged_targets.json', None, 12.0))"`
   - `python -c "import sys; sys.path.insert(0,'pi_scripts'); from payload_delivery import load_targets; print(load_targets(None, 'app_export.kml', 12.0))"`
   - Upload `app_export.kml` through `ground_station/swarm_launcher.py` (`Upload KML...`) and verify `pi_cmd_bridge.py` logs `Saved <name>.kml` with CRC OK.
   - Confirm `app_export.kml` opens cleanly in Google Earth and Mission Planner at the exact field locations.
2. **Offline Field Test:**
   - Enable **Airplane Mode** (GPS stays active), walk 4 points outdoors, record each (averaging 5 fixes), verify `List` Haversine distances match pacing/tape roughly.
   - Force-close and reopen the app mid-session to confirm atomic auto-save recovery.
   - Tap **Stop / Quit Recording** → share both `.kml` and `staged_targets.json` via WhatsApp (Document), Telegram, Email, and Save to `Downloads`.
3. **Edge Cases:**
   - Location permission denied → friendly prompt + button to open app settings.
   - Tap Record while no GPS fix → clear warning, does not append `(0, 0)`.
   - Undo on empty list → safe no-op.
   - Special characters (`&`, `<`, `"`) in session or point name → properly XML-escaped.
   - Quit with 0 points → export buttons disabled or show clear empty warning.
   - Verify `scout_sweep.py` note: remind users to pass `--raw-waypoints` if flying `>= 3` recorded points in exact sequence instead of treating them as a sweep boundary.
