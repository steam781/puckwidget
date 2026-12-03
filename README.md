# PuckWidget 🏒

An Android app built with **Kotlin**, **Jetpack Compose (Material 3)**, and **Jetpack Glance** that brings live ice hockey scores, match schedules, and league standings directly to your home screen — starting with **SHL (Svenska Hockeyligan)** and designed around a pluggable multi-league architecture.

---

## Features

### 3 Material You Home Screen Widgets (Jetpack Glance)
All widgets automatically adapt to your Android 12+ wallpaper via **Material You Dynamic Color** (with a Nordic Ice Light/Dark palette on Android 8–11) and include a one-tap refresh button in the header.

- **Games & Live Scores (`4×2`, resizable)**: Scrollable list of today's, live, upcoming, or latest matchday games with club crests, live period & clock (`P2 14:22`, `FINAL OT`, `FINAL SO`), favorite team highlight, and tap-to-open Game Details.
- **Standings Table (`4×3`, scrollable)**: Complete 14-team SHL table (`#`, Team, `GP`, `GD`, `PTS`) with color-coded qualification zone bars (Top 6 Quarterfinals, 7–10 Play-In, 13–14 Relegation Play-Out) and favorite team row highlight.
- **Favorite Team Spotlight (`2×2` compact / `4×2` expanded)**: Tracks your club's live, upcoming, or most recent game alongside its current `#Rank • Points`. Supports per-widget team configuration so you can pin multiple clubs independently.

### Companion Material 3 App
- **Games & Schedule**: Filter by *Matchday*, *Upcoming*, *Results*, or *My Team*, with pull-to-refresh and date grouping.
- **Game Details**: Tap any match (from the app or directly from a widget) for period-by-period scoring, head-to-head team stats (Shots on Goal, Shooting %, Power Play, Penalty Minutes), arena info, and top scorers.
- **Standings**: Full SHL table with zone legend and tap-to-star favorite team.
- **Widgets & Settings**: Live widget previews with one-tap **Add to Home Screen** (`requestPinAppWidget`), favorite team picker, league selector, and Smart Gameday Refresh toggle.

### Smart Gameday Refresh
- Baseline **30-minute** `PeriodicWorkRequest` via WorkManager when idle.
- Automatically accelerates to **2-minute** polling while any match is live or within `[-15 min, +3 h]` of puck drop, fetching live period & clock updates before stepping back down automatically once games end.
- Instant manual refresh directly from every widget header.

---

## Architecture

- **Pluggable Multi-League Layer**: `LeagueDataSource` & `LeagueDataSourceRegistry` decouple UI, widgets, and Room persistence from any single league API, making it straightforward to add HockeyAllsvenskan, SDHL, NHL, or Liiga.
- **SHL Data Source**: Uses public `www.shl.se/api/` JSON endpoints (no API key required) with automatic active-season discovery (`season-series-game-types-filter`).
- **Offline-First Storage**: Room database (`puckwidget.db`) + Jetpack DataStore Preferences + disk-cached `96×96 px` PNG club crests (rasterized from SHL SVG logos via Coil for RemoteViews Binder memory safety).

---

## Building & Testing

**Requirements**: Android SDK 35, JDK 17+, Gradle 8.8 (wrapper included).

```bash
# Run unit tests (15 tests across parser, matchday selector, smart refresh policy, and repository)
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Run Android Lint
./gradlew lintDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Installation

Download the latest `PuckWidget-v1.0.0-debug.apk` from [Releases](../../releases) and install it on Android 8.0+ (API 26+), or install via ADB:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```
