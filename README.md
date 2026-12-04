# PuckWidget 🏒

An Android app built with **Kotlin**, **Jetpack Compose (Material 3)**, and **Jetpack Glance** that brings live ice hockey scores, match schedules, a **real-time Live Standings table**, a **multi-league Match Center with a 3-stage Cinematic Shot-to-Goal Animation**, **Goal-Cage Zone Heatmaps**, **12-player on-ice tracking**, **NHL 10Hz passing & goal replays**, and **After-Game Summary & Insights** to your phone — supporting **SHL**, **NHL**, **Finnish Liiga**, and **Norwegian EHL**.

---

## Features

### 4 Supported Leagues with Verified Public Tracking Feeds
Switch leagues right from the **Games** and **Standings** screens:
- **SHL (Svenska Hockeyligan)**: Calibrated StatNet `0.925 dm/unit` IIHF rink coordinates, verified shot outcomes (`Goal`, `Saved`, `Blocked`, `Wide`, `Post`), `+ / −` on-ice players (`pop`/`nep`), shootout attempts, extended team stats, and goalie matchups.
- **NHL (`NHL • Replay`)**: Regulation `200×85 ft` NHL rink, NHL `2–2–1–0` live standings, and lazy **10Hz NHL EDGE Goal Replays** with smooth 60fps interpolated 12-player movement, puck trails, **reconstructed directed passing lines** (`Primary` / `Secondary` / `Rebound`), speed (`0.5x / 1x / 2x`), and timeline scrubbing.
- **Finnish Liiga (`Liiga • 12P`)**: Wisehockey shotmaps with **12-player on-ice start positions** on every shot type (`Goal`, `Saved`, `Blocked`, `Missed`) plus skating and passing stats.
- **Norwegian EHL (`EHL • Net Map`)**: Wisehockey 2D **`shotDirection` Goal-Cage Zone Heatmap** (3×2 on-net + 3 off-target surround zones), shot speed (`km/h`), `xG`, screeners, and lateral-pass indicators.

### 3-Stage Choreographed Shot-to-Goal Cinematic Animation
Tap any shot or goal dot on the rink (with `Auto-Animate` enabled, or press **▶ Replay Shot** anytime):
1. **Stage 1 — Glide & Zoom Down Ice**: Smoothly zooms and pans the rink camera toward the shooter and target net.
2. **Stage 2 — Puck Flight & Impact**: Animates the puck along its shot trajectory from release point to goal with a glowing trail and impact pulse (or scrubs the live 10Hz NHL tracking replay).
3. **Stage 3 — Goal-Cage Tilt & Morph** *(when verified 2D net-face coordinates exist, e.g. EHL)*: Tilts smoothly into a front-facing 1.5:1 hockey cage view showing the exact landing zone, off-target callout, and shot speed.
Includes `Reset View`, `▶ Replay Shot`, and `Auto-Animate / Static Map` controls.

### 7 Adaptive Multi-League Material You Home Screen Widgets (Jetpack Glance — `v2.3.0`)
Every widget adapts to Android 12+ **Material You Dynamic Color**, includes a one-tap refresh button, lets you **tap the league pill (`SHL/NHL/Liiga/EHL`) to switch leagues independently per widget**, deep-links straight into **Team Profiles** & league-scoped **Match Center** games, and scales dynamically as you resize it:
1. **Live Shot Tracker & Animated Rink (`2×2` → `5×5`)** *(NEW in `v2.3.0`)*: Animates shots zooming down regulation IIHF/NHL rinks directly on your home screen via a zero-CPU-loop `<ViewFlipper>`, plus **exact 2D Goal-Cage landing animations & zone heatmaps** whenever verified net coordinates are available (e.g., Norwegian EHL). Automatically updates as new shots happen (1–2 min WorkManager default + optional user-toggled **`● 20s` Live Fast Mode**), and scales from a compact `2×2` animated rink up to a `4×4`/`5×5` full match shot hub with `‹/›` shot replay, `Goals / All` filter, `▶/❚❚` static shot-map pause, SOG/outcome breakdown, and a tappable recent-shots ticker.
2. **All-in-One Hockey Hub (`3×3` → `5×5`)**: Club banner with GF/GA splits & top Team Insight + 4 interactive tabs (**Overview / Games / Live / Clubs** across all your favorite teams in SHL, NHL, Liiga & EHL).
3. **Favorite Team Spotlight (`2×1` → `4×4`)**: Pin any league + team; scrollable hub with **Club Stats & Insights** (`GF/G`, `GA/G`, Home/Away splits, top insight), Last 5 Form, **Upcoming Games**, **Recent Results**, and a **3-team Live Table slice** tapping straight to Team Profiles.
4. **Live Standings Table (`2×2` → `5×5`)**: Real-time Live Table with `▲/▼` rank deltas, league-specific zone legends, per-widget league switcher, and tap-any-row Team Profile links.
5. **Games & Live Scores (`2×2` → `5×5`)**: Per-widget league switcher; compact ticker scaling up to full match cards with arenas, rounds, live clocks, and league-scoped Match Center links.
6. **Mini Score & Countdown Pill (`2×1` → `5×1`)**: Pin any club from SHL, NHL, Liiga, or EHL as a 1-row strip with live score/clock or countdown.
7. **Playoff & Cutline Races (`3×2` → `5×4`)**: Multi-league cutlines across SHL (Top 6 & Play-Out), NHL (Top 16), Liiga (Top 4 & Top 12), and EHL (Top 8), with tap-to-Team-Profile rows.

### 4-Tab Team Profile, Lineups & Player Stats (`v2.1.0`)
Tap any club row in **Standings** (or tap either team in the **Match Center** scoreboard header) to open its full **Team Profile**:
- **Overview & Insights**: Rank, record, Last-5 form, Home/Away splits, Offense/Defense league ranks, Special Teams (`PP%`, `PK%`), Faceoffs (`FO%`), Attendance (SHL), auto-generated team insights, and tappable upcoming/recent games.
- **Lineup Depth Chart**: Visual hockey line cards (Forward Lines 1–4 `LW/C/RW`, Defense Pairs 1–3 `LD/RD`, Goalies) using official game lineups (SHL & Liiga) or TOI-ranked lines (NHL & EHL).
- **Sortable Player Stats**: Skaters & Goalies leaderboards sortable by `PTS`, `G`, `A`, `+/-`, `SOG`, `TOI`, `PIM`, EHL `km/h`, `SV%`, `GAA`, `W`, and `SO`.
- **Full Roster & Player Info Sheet**: Grouped club directory (`Forwards`, `Defensemen`, `Goaltenders`) with headshots (NHL & Liiga), jersey numbers, age, height, weight, shoots/catches, nationality, `C`/`A` & injury badges, plus a tappable **Player Detail Bottom Sheet**.
- **Per-League Favorite Teams**: Save **1 independent favorite team per league** (via the ★ icon in Standings, Team Profile, or Widgets & Settings).

### 3-Tab Match Center (Companion App)
- **After-Game Summary & Insights**: Period scoring grid, attendance, auto-generated match recap narrative, Form/Streak/Home-Away/H2H facts, Team Stats comparison, Goalie Matchup, and Top Performers.
- **Interactive Rink Map & Net Heatmap**: IIHF (`60×30 m`) and NHL (`200×85 ft`) rinks, 5 distinct shot-outcome shapes (`Goal`, `Saved`, `Blocked`, `Wide`, `Post`), period/team/outcome filters, 12-player overlays, NHL passing arrows, and interactive EHL Goal-Cage Zone Heatmap.
- **Play-by-Play Timeline**: Chronological feed (`↑ 1st → Final` / `↓ Latest` sort toggle) with period end markers and tap-to-jump-to-rink.

---

## Building & Testing

**Requirements**: Android SDK 35, JDK 17+, Gradle 8.8 (wrapper included).

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
```

## Installation

Download the latest `PuckWidget-v*.apk` from [Releases](../../releases) directly onto your Android 8.0+ (API 26+) phone.
