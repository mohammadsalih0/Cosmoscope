# Cosmoscope

**Cosmoscope is an Android sky viewer.** Fly across real survey imagery of the whole sky, look up objects by name, overlay NASA and ESA pictures where they belong in the sky, and point your phone at the real night sky to see what is there.

It is dark-only by design (frosted-glass panels over deep-space imagery), works offline for the things that can work offline, and always shows where its pictures and data come from.

<https://github.com/mohammadsalih0/Cosmoscope>

---

## What you can do with it

**Explore the sky**
- Pan and zoom through all-sky surveys streamed as [HiPS](https://www.ivoa.net/documents/HiPS/) tiles. Built-in surveys: **DSS2 colour** (whole sky, optical), **DESI Legacy Surveys DR10** (deeper optical imaging), and **DECaPS DR1** (the southern Milky Way plane).
- Switch on a coordinate grid, constellation lines, and catalogue object markers.
- Tap an object to see its details, mark favourites, and revisit places you have been.

**Find things**
- Search by name, for example `M31`, `NGC 7000` or `Orion Nebula`. The bundled [OpenNGC](https://github.com/mattiaverga/OpenNGC) catalogue works offline.
- Optional online name lookup through the CDS Sesame resolver (SIMBAD / NED), used only when you ask.

**Use the phone as a window onto the sky**
- **Point at the sky:** the view follows where you hold the phone (compass and motion sensors plus a coarse location fix that is never uploaded).
- **Camera behind sky:** show the live camera picture behind the sky with an adjustable opacity. The picture is never saved or sent anywhere.
- **Headset mode:** two side-by-side copies of the sky for a phone-in-a-viewer headset, with lens-distortion correction, eye-distance adjustment, saved viewer profiles, look-to-select, and a reminder to rest your eyes every 20 minutes.
- **Game controller** support for looking around, zooming and recentring.

**Gallery**
- Search NASA's Image and Video Library and the ESA/Hubble and ESA/Webb archives.
- Open pictures in a deep-zoom viewer, place them on the sky at the right position, fade them in and out, or compare two pictures of the same region with a movable divider.
- Credit lines are shown exactly as the source states them. Pictures with third-party or missing credit are flagged as *not cleared for reuse or export*.

**Colorizer Lab**
- Load FITS files (one per filter) from your own device, let the app align them, and compose a colour picture using presets and per-channel controls. Export up to 2048 px. Files stay on your device.

**Take it with you**
- **Offline areas:** save the part of the sky you are looking at for use without a connection.
- **Live wallpaper:** use the current sky view as your phone's wallpaper.
- **Wi-Fi only** switch, adjustable tile-cache size, and a one-tap "delete saved tiles".

**Works with MuCephei (optional)**
Cosmoscope can be paired with the companion notebook app [MuCephei](https://github.com/mohammadsalih0/MuCephei). Once linked, you can show markers where your notes point, ask MuCephei's AI about the object you are looking at, and send pictures to it. Pairing is explicit, MuCephei gets a short closed list of permissions (by default only offline object-name lookup), and nothing is shared until you link the two apps.

**Open it from elsewhere**

```
cosmoscope://sky?ra=<deg>&dec=<deg>&fov=<deg>&survey=<dss2|desi|decaps>&name=<label>
```

Any app or web page can use a link like this to open the sky at a given place.

---

## Privacy and permissions

| Permission | Why |
|---|---|
| Internet | Streaming survey tiles, gallery searches, optional name lookup, update checks |
| Network state | Powers the "Wi-Fi only" setting (checks whether the connection is metered) |
| Coarse location | Only for "Point at the sky", to work out which part of the sky is overhead. Last known fix, never uploaded |
| Camera | Only for "Camera behind sky". Live picture on screen, never saved or sent |
| Install packages | Lets the in-app updater hand a downloaded, verified update to the system installer. You still confirm the install |

Network requests happen when you use a feature that needs them. What you type into gallery or online name searches is sent to NASA, ESA or CDS only when you tap to search.

## Updates

Cosmoscope checks a `version.json` file in this repository (at most every six hours). If a newer version exists it offers to download it, verifies the file's SHA-256 checksum, confirms that the APK is this app at the announced version, and then hands it to Android's installer. Downloads resume if interrupted. You can postpone an update unless a release is marked as required.

## Credits and data

The in-app **More → Credits & licenses** panel lists the full attributions for whichever survey you are viewing. In summary:

- **Sky imagery:** HiPS surveys from ESA, STScI/MAST, CSIRO, China-VO and CDS (Strasbourg), each credited as the survey itself states.
- **Object catalogue:** [OpenNGC](https://github.com/mattiaverga/OpenNGC) by Mattia Verga, licensed **CC BY-SA 4.0**. The data files are shipped unmodified and kept separate because the share-alike licence applies to them. Its sources include NED, HyperLeda and SIMBAD.
- **Constellation lines:** from [celestial_data](https://github.com/dieghernan/celestial_data), Copyright (c) 2023 Olaf Frohn & Diego Hernangómez, derived from [d3-celestial](https://github.com/ofrohn/d3-celestial) by Olaf Frohn (BSD 3-Clause). The full licence text ships in `app/src/main/assets/licenses/` and in the app's credits panel.
- **Gallery pictures:** NASA Image and Video Library, ESA/Webb and ESA/Hubble.

## Project layout

Cosmoscope is a Gradle multi-module project:

```
Cosmoscope/
├── app/                     Android app (module :app)
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/          Bundled OpenNGC catalogue and constellation lines
│       ├── res/             Icons, theme, wallpaper and file-share config
│       └── kotlin/app/cosmoscope/
│           ├── MainActivity.kt   Entry point, cosmoscope:// links, gamepad input
│           ├── sky/              Surveys, HiPS tile loading and rendering, offline areas
│           ├── search/           Offline catalogue search and online name lookup
│           ├── sensor/           Point-at-the-sky controller and camera backdrop
│           ├── gallery/          NASA/ESA picture search, saved images, deep zoom
│           ├── lab/              Colorizer Lab (FITS loading, alignment, export)
│           ├── link/             MuCephei pairing, permissions and Link API
│           ├── wallpaper/        Live wallpaper service
│           ├── update/           In-app update check, download and verification
│           ├── settings/, data/  Preferences and network policy (Wi-Fi only)
│           ├── places/, errors/  Favourites and history; plain-language errors
│           └── ui/               Jetpack Compose screens and the glass theme
├── core/                    Pure Kotlin/JVM library with no Android imports (module :core)
│   └── src/{main,test}/     HEALPix and HiPS maths, tile selection, disk cache, sky camera,
│                            catalogue parsing, name resolution, NASA/ESA clients,
│                            FITS reading, colour composition, sky-pointing maths
├── desktop/                 Minimal Linux/desktop viewer (module :desktop)
├── docs/                    Project plan and Python reference scripts
└── gradle/                  Version catalogue and Gradle wrapper
```

The split is deliberate: everything that can be platform-independent lives in `core`, so it can be unit-tested without a device and reused by the desktop viewer. The Android app handles the user interface, sensors, camera, permissions and storage.

## Building

**Requirements:** the Gradle wrapper included in the repository (Gradle 9.6), which fetches the JDK it needs automatically; the modules target Java 17. For the Android app, use a recent Android Studio. The app runs on Android 12 (API 31) or newer.

Key versions, from `gradle/libs.versions.toml`: Kotlin 2.3.21, Android Gradle Plugin 9.3.2, Compose BOM 2026.11.01 (Material 3), Haze 2.1.0 (frosted-glass effect), kotlinx-serialization-json 1.11.0.

```bash
# Run the unit tests for the shared library (about 250 tests)
./gradlew :core:test

# Run the desktop viewer
./gradlew :desktop:run

# Build the Android app (or open the project in Android Studio and press Run)
./gradlew :app:assembleDebug
```

## Desktop viewer

`desktop/` is a deliberately small Linux/desktop viewer built on Swing and Java2D. You drag to pan and use the mouse wheel to zoom over the DSS2 colour survey, with the same tile mirrors and credit line as the phone app. It does not yet have search, the gallery, the Colorizer Lab, offline areas or settings. Package it with `./gradlew :desktop:installDist` (it needs a Java 17+ runtime on the target machine).

## Docs and reference scripts

- `docs/PROJECT_PLAN.md` and `docs/PROJECT_PLAN_history.md` are the working plan and session log kept while the app was built. They are development notes, not user documentation.
- `docs/reference/` holds small Python scripts that mirror the HEALPix, tile-selection and fly-to maths. They were used to validate the Kotlin algorithms and are a handy oracle if the Kotlin code ever misbehaves. Run them with `python3 sel_ref.py`.

## Contributing

Issues and pull requests are welcome at <https://github.com/mohammadsalih0/Cosmoscope>. By contributing you agree that your contributions are licensed under Apache 2.0. Please keep the credit and licence behaviour intact: pictures and data should always show their source, anything without clear credit should stay flagged as not cleared for reuse, and share-alike data should stay in its own asset files. Keep platform-independent logic in `core/` with no Android imports.

## Licence

Cosmoscope's source code is licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Mohammad Salih. See [NOTICE](NOTICE) for attributions.

The licence covers the code only. Third-party data keeps its own licences, as listed under *Credits and data*. In particular, the OpenNGC files in `app/src/main/assets/catalog/` are CC BY-SA 4.0 and must stay unedited and separate from the app's own code and assets.
