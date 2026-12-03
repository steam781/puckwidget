# PuckWidget 🏒

An Android app built with **Kotlin**, **Jetpack Compose (Material 3)**, and **Jetpack Glance** that brings live ice hockey scores, match schedules, a **real-time Live Standings table**, an **interactive Hockey Rink Shot Map & Play-by-Play**, and **After-Game Summary & Insights** to your phone — starting with **SHL (Svenska Hockeyligan)** and architected for multi-league expansion.

---

## Features

### 6 Distinct Adaptive Material You Home Screen Widgets (Jetpack Glance)
Every widget adapts to Android 12+ **Material You Dynamic Color** (with a Nordic Ice Light/Dark palette on Android 8–11), includes a one-tap refresh button, and **scales its information and features dynamically as you resize it**:

1. **All-in-One Hockey Hub (`3×3` → `5×5`)**: Combines your club banner, live scores, and live table with interactive **Overview / Games / Live Table** tab pills directly on your home screen.
2. **Favorite Team Spotlight (`2×1` → `4×4`)**: Unified scrollable club hub scaling from a 1-row strip (`2×1`) → compact card (`2×2`) → wide card with Last 5 form & streak (`4×2`) → full scrollable hub (`4×3`/`4×4`) with **Upcoming Games**, **Recent Results**, **Last 5 Form**, and a **3-team Live Table slice**.
3. **Live Standings Table (`2×2` → `5×5`)**: Automatically switches to **Live Table** during matches with `▲/▼` rank changes and `+3/+2/+1` live points. Scales from a `2×2` compact slice up to `5×5` with `W`, `GF:GA`, and zone legend.
4. **Games & Live Scores (`2×2` → `5×5`)**: Scales from a compact match ticker to expanded cards with full club names, arenas, rounds, and live period/clock pills.
5. **Mini Score & Countdown Pill (`2×1` → `5×1`)**: Single-row strip showing live score & clock or countdown to puck drop (`in 45m`), expanding to show crests, live ranks, and refresh.
6. **Playoff & Relegation Cutlines (`3×2` → `5×4`)**: Live race around SHL **Top 6 Quarterfinals**, **Play-In (7–10)**, and **Relegation Play-Out (13–14)** cutlines with point gaps and dual view when tall.

### 3-Tab Match Center (Companion App)
Tap any game (or use the quick-jump Match Center banner on the Games screen) for:
- **After-Game Summary & Insights**: Period scoring grid, attendance, auto-generated match recap narrative, **Form / Streak / Home-Away / Head-to-Head** facts, full **Team Stats** (SOG, Shooting %, Faceoffs %, Power Play, Hits, Blocked Shots, Saves, PIM), **Goalie Matchup** (Saves, SOGA, SV%), and Top Performers.
- **Interactive IIHF Hockey Rink & Shot Map**: Regulation 60×30 m hockey rink plotting real SHL shot & goal coordinates (`locationX`, `locationY`), filterable by period, team, and goals-only — tap any dot on the ice for shooter, time, situation (`EQ`/`PP1`/`SH1`/`EN`), and assists.
- **Play-by-Play Timeline**: Filterable feed of goals, penalties, goalkeeper changes, periods, and shots — tap any shot/goal to jump directly to its location on the rink.

### Live Standings & Smart Gameday Refresh
- **Live Table Engine**: Official SHL **3–2–1–0** live point rules with double-count protection and official tiebreakers, plus a `Live | Official` toggle in the app.
- **Smart Gameday Refresh**: WorkManager polls every 30 min when idle and accelerates to 2 min during active games, plus instant tap-to-refresh on every widget.

---

## Building & Testing

**Requirements**: Android SDK 35, JDK 17+, Gradle 8.8 (wrapper included).

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
```

## Installation

Download the latest `PuckWidget-v*.apk` from [Releases](../../releases) directly onto your Android 8.0+ (API 26+) phone.
