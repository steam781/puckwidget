# PuckWidget 🏒

An Android app built with **Kotlin**, **Jetpack Compose (Material 3)**, and **Jetpack Glance** that brings live ice hockey scores, match schedules, and a **real-time Live Standings table** directly to your home screen — starting with **SHL (Svenska Hockeyligan)** and designed around a pluggable multi-league architecture.

---

## Features

### 7 Adaptive Material You Home Screen Widgets (Jetpack Glance)
Every widget automatically adapts to your Android 12+ wallpaper via **Material You Dynamic Color** (with a Nordic Ice Light/Dark palette on Android 8–11), includes a one-tap refresh button, and **scales its information and features dynamically as you resize it**:

1. **All-in-One Hockey Hub (`3×3` → `5×5`)**: Combines your favorite team banner, matchday scores, and live standings with interactive **Overview / Games / Live Table** tab pills directly on the home screen.
2. **Favorite Team Spotlight (`2×1` → `4×4`)**: Progressive multi-tier card:
   - `2×1` strip: crest, club code, live `#Rank` (`▲/▼`), and live score/kickoff.
   - `2×2` compact: rank & points pill + featured matchup card.
   - `4×2` wide: full club name, streak badge, `W-L-GD` record, and **Last 5 Form dots**.
   - `4×3` / `4×4` large: adds **Upcoming Fixtures** and a **3-team Live Table slice** centered on your club.
3. **Live Standings Table (`2×2` → `5×5`)**: Automatically switches to a **Live Table** during SHL games with `▲/▼` rank changes and `+3/+2/+1` live points. Scales from a `2×2` compact slice to a `5×5` full table with `W`, `GF:GA`, and zone legend.
4. **Games & Live Scores (`2×2` → `5×5`)**: Scales from a compact match ticker to expanded cards showing full club short names, arenas, rounds, and live period/clock pills.
5. **Mini Score & Countdown Pill (`2×1` → `5×1`)**: Single-row home screen strip showing live score & clock or countdown to puck drop (`in 45m`), expanding to display crests, live ranks, and refresh.
6. **Team Form & Schedule (`3×2` → `5×4`)**: Dedicated club tracker with Last 5 form dots, current win/loss streak, recent scores (in tall mode), and upcoming fixtures.
7. **Playoff & Relegation Cutlines (`3×2` → `5×4`)**: Tracks the live SHL **Top 6 Quarterfinals**, **Play-In (7–10)**, and **Relegation Play-Out (13–14)** cutlines with point gaps and interactive switching (or dual simultaneous view when tall).

### Live Standings During Matches
- Automatically computes live SHL standings during ongoing games using official **3–2–1–0** point rules (with double-count protection and official tiebreakers: Points → GD → GF → Regulation Wins).
- Displays **`LIVE`** badges, green `▲` / red `▼` rank deltas, and `+3/+2/+1` live points across the companion app (with a `Live | Official` toggle) and all table widgets.

### Companion Material 3 App
- **Games & Schedule**: Filter by *Matchday*, *Upcoming*, *Results*, or *My Team*, with pull-to-refresh and date grouping.
- **Game Details**: Tap any match (from the app or directly from a widget) for period-by-period scoring, Shots on Goal, Shooting %, Power Play, Penalty Minutes, arena info, and top scorers.
- **Standings**: Full SHL Live & Official table with zone legend and tap-to-star favorite team.
- **Widgets & Settings**: Live previews of all 7 widgets with one-tap **Add to Home Screen** (`requestPinAppWidget`), favorite team picker, league selector, and Smart Gameday Refresh toggle.

### Smart Gameday Refresh
- Baseline **30-minute** `PeriodicWorkRequest` via WorkManager when idle.
- Automatically accelerates to **2-minute** polling while any match is live or within `[-15 min, +3 h]` of puck drop, fetching live period & clock updates before stepping back down automatically once games end.

---

## Building & Testing

**Requirements**: Android SDK 35, JDK 17+, Gradle 8.8 (wrapper included).

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Run Android Lint
./gradlew lintDebug
```

## Installation

Download the latest `PuckWidget-v*.apk` from [Releases](../../releases) directly onto your Android 8.0+ (API 26+) phone, or install via ADB:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```
