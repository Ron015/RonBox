# RonBox


**RonBox** is a modern Android media streaming app built with Kotlin and Jetpack Compose featuring a sky-blue dark theme, all providers unlocked, Live TV, Music, offline downloads to `Download/RonBox`, and advanced video player controls.

## Features

- **All Providers Unlocked (No Time Limits)**
  - **MovieBox** — Movies, Series, Anime, and regional catalogs
  - **AniFam** — Anime catalog with Sub/Dub servers and Watch Together
  - **Castle** — Movies, Series, and Anime catalogs
  - **MX Player** — Curated shows and movies with multi-audio detection
  - **PikaShow** — Web Series, Hollywood, and Bollywood catalogs
  - **K-Drama** — Korean drama series, movies, romance, and thrillers
  - **Micro Drama** — Binge-worthy short vertical dramas, romance, and revenge series
  - **Music** — Integrated music hub (YT Music, JioSaavn, Gaana)
- **Live TV** — Global & regional IPTV channels with category browsing
- **Modern Navigation UI**
  - Clean top bar with dedicated **Profile** and **Settings** actions
  - Compact, icon-only floating bottom navigation bar with smooth spring transitions
- **Offline Downloads (`Download/RonBox`)**
  - Saves downloads directly inside the system `Download/RonBox` folder
  - Requests file storage permission cleanly on Android
- **Advanced Video Player**
  - **Two-finger pinch-to-zoom** & pan across the full player viewport (**Fit**, **Crop**, **Stretch**, and **Custom** zoom from 50% to 300%) in online, offline, and Live TV players
  - **Internal player media notification** with rich system controls (Play/Pause, Previous/Rewind 10s, Next/Forward 10s, artwork, and Close) for movies, series, anime, offline downloads, and Live TV
  - Sleep timer, A–B repeat loop, fine playback speed control (`0.25x–3.0x`), 5-band EQ, subtitle styling, and night dimmer
  - Audio boost loudness slider (`0–200%`) and precision step-seek (`-5s / -1s / +1s / +5s`)
- **Streamlined External Player Overlay**
  - Compact draggable floating toolbar with **Previous** and **Next** episode controls, minimize, and close
  - Clean foreground notification with **Prev** and **Next** controls
- **Built-in Update Checker**
  - Checks `@ron015/ronbox` on GitHub for new releases

## Building the APK

### Local Build

```bash
chmod +x gradlew
./gradlew :app:assembleDebug
```

The debug APK is generated in `app/build/outputs/apk/debug/`.

### GitHub Actions

This repository includes `.github/workflows/build-apk.yml` (**Fast Android Multi-Architecture Release**):
- Runs on GitHub's `ubuntu-latest` runner on manual **Run workflow** (`workflow_dispatch`) or pushes to `main` (with Gradle & Android SDK caching)
- Detects `versionName` automatically, generates `SHA256SUMS.txt`, and verifies APK signatures with `apksigner`
- Always builds, uploads, and publishes a GitHub Release for the **Debug APK** (`v<version>-debug`)
- Also builds, uploads, and publishes a signed **Release APK** (`v<version>`) whenever `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD` (or `RELEASE_KEYSTORE_PASSWORD`), and `KEY_PASSWORD` (or `RELEASE_KEY_PASSWORD`) secrets are set

## Links & Updates

- **Instagram:** [@Ron015_](https://www.instagram.com/Ron015_/)
- **GitHub:** [Ron015](https://github.com/Ron015)
- **Updates / Releases:** [@ron015/ronbox](https://github.com/ron015/ronbox/releases)
