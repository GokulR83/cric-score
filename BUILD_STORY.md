# CricScore — Build Story & Engineering Log

This document records how **CricScore** (an Android Jetpack Glance home-screen widget + Cricbuzz-style companion app + Cloudflare Worker + GitHub Pages live replica) was built **without Android Studio** on **100% free tiers**, including every problem we hit and how we solved it.

> **Security Note:** No API keys or secrets are stored anywhere in this repository or on GitHub Pages. All upstream keys live strictly inside Cloudflare Worker secrets (`CRICKETDATA_API_KEY`, `SPORTMONKS_API_KEY`).

---

## Architecture

```
[CricketData.org (Primary, 100 hits/day)]
                  │
                  ▼ (fallback on error / quota)
[Sportmonks Cricket API (Backup)]
                  │
                  ▼
[Cloudflare Worker — cric-score-worker]
   • Adaptive caching (30s live / 10m idle)
   • 24h stale-while-error fallback
   • Normalized JSON (/matches, /score, /health)
                  │
      ┌───────────┴───────────┐
      ▼                       ▼
[Android App & Widget]   [GitHub Pages Replica]
(Jetpack Compose/Glance)  (docs/index.html)
```

---

## Problems We Encountered & How We Solved Them

### 1. Building an Android APK Without Android Studio
- **Problem:** No Android Studio, no local Android SDK, and no local Gradle installed.
- **Solution:** Created a standard Gradle Kotlin DSL project (`JDK 17`, `minSdk 26`, `compileSdk 35`, AGP `8.7.3`, Kotlin `2.0.21`, Glance `1.1.1`) and a GitHub Actions workflow (`.github/workflows/build-apk.yml`) that builds `app-debug.apk` in the cloud on every push to `main` and publishes it to a single stable GitHub Release (`latest`).

### 2. GitHub Pages Returned 404 After Enabling Settings
- **Problem:** After switching `Settings → Pages → Source` to **GitHub Actions**, the Pages site still returned `404` because the workflow only auto-triggered on changes to `docs/`.
- **Solution:** Manually triggered **Deploy GitHub Pages** (`workflow_dispatch`) from the Actions tab; every subsequent push touching `docs/` deploys automatically.

### 3. Cloudflare Wrangler Onboarding URL Returned 404
- **Problem:** When deploying the Worker for the first time, Wrangler printed a legacy link (`/workers/onboarding`) that returned `404` in Cloudflare's updated dashboard.
- **Solution:** Registered the free `workers.dev` subdomain directly via **Compute → Workers & Pages** in the dashboard, then ran `npx wrangler deploy` and stored the API key with `npx wrangler secret put CRICKETDATA_API_KEY`.

### 4. CricketData.org Free Plan Limits & Missing Ball-by-Ball
- **Problem:** Testing with `scripts/inspect-cricapi.mjs` showed:
  - `currentMatches` returns team shortnames, scores, overs, and status.
  - `match_scorecard` works only when `fantasyEnabled` is `true` (gives batting & bowling rows).
  - `match_bbb` returned `ERR: Not able to get BBB` (`bbbEnabled: false` across current matches).
- **Solution:** Normalized the Worker output and updated `CricketWidget.kt` to **cleanly hide any row the API cannot supply** (e.g., ball-by-ball chips) while keeping the exact screenshot design intact and keeping a **Sample Mode** toggle to demo every feature anytime.

### 5. Plain Android Settings Screen Didn't Feel Like a Live Cricket App
- **Problem:** The initial `MainActivity` was just a minimal `LinearLayout` with an input box and button.
- **Solution:** Rebuilt `MainActivity.kt` and `CricketWidgetConfigureActivity.kt` in **Jetpack Compose Material 3** with a Cricbuzz-style dark UI: live match count top bar, swipeable `HorizontalPager` featured carousel, `Live / Recent / All` tabs with one-by-one vertical match cards, a tap-to-open scorecard bottom sheet, and settings tucked behind a gear icon.

### 6. Android Widgets Cannot Smoothly Swipe Left-to-Right
- **Problem:** Android home-screen widgets (`Glance` / `RemoteViews`) don't support free-scroll horizontal `ViewPager` gestures directly on the launcher, nor continuous animations (so the red Live dot stays static).
- **Solution:**
  - Inside the **App** and **Web Portal**, users get true left-to-right horizontal swiping.
  - On the **Home-Screen Widget**, added compact **`‹`**, **`›`**, **`☆`/`★` (Pin/Unpin)**, and **`↻`** buttons so users can browse live matches like a gallery, pin any match they like, and refresh on demand.

### 7. Widget Stayed on Default Blue Instead of Team Colors
- **Problem:** Only 6 teams (`IND`, `AUS`, `CSK`, `MI`, `ENG`, `PAK`) were defined in `TEAM_THEMES`, so other teams fell back to India blue.
- **Solution:** Expanded `TEAM_THEMES` with **20+ international teams** (plus common API short-code aliases like `SA`/`RSA`, `SL`/`SRI`, `WI`/`WIN`, `BAN`/`BGD`, `NZ`/`NZL`) and **all 10 IPL teams**, normalized via `themeForTeam(code)` across both the widget and app, and mirrored the same palette in `docs/index.html`.

### 8. Testing the APK on Desktop Without an Emulator
- **Problem:** No Android SDK, `adb`, `scrcpy`, or Windows Subsystem for Android on the desktop machine.
- **Solution:** Used **Appetize.io** in the browser with the compiled `cricket-widget-debug.apk` from the `latest` release, plus updated `docs/index.html` into a live web replica connected to the Cloudflare Worker (with zero exposed keys).

### 9. Stretching Free API Quotas (RapidAPI vs CricketData.org vs Sportmonks)
- **Problem:**
  - Unofficial Cricbuzz APIs risk breaking without notice, `403` blocks, and ToS issues.
  - Free RapidAPI cricket plans tested were limited to **200 requests/month** per API (~6–7 hits/day) — far lower than CricketData.org's **100 hits/day (~3,000/month)**.
  - Even with no Cron Trigger on Cloudflare, Android `WorkManager` running every 15 minutes in the background (~96 checks/day) could push a single day close to 100 hits.
- **Solution:**
  1. **Adaptive caching** in `worker/src/index.ts`: **30 seconds** when a match is live, **10 minutes** when no match is live.
  2. **24-hour stale-while-error fallback**: if an upstream API fails or hits quota, serve the last cached score instead of an error.
  3. **Multi-provider fallback**: added **Sportmonks Cricket API** (`SPORTMONKS_API_KEY` Worker secret) as an automatic backup behind CricketData.org — returns matches, scores, overs, batting, and bowling using the exact same normalized JSON format.
  4. **Quota telemetry**: `/matches` and `/score` responses now expose `source`, `cacheTtlSeconds`, and `quota: { hitsUsed, hitsLimit }`.
  5. **Background sync optimization**: raised `ScoreSyncWorker` interval from **15 minutes → 30 minutes** (cutting background hits in half while keeping instant manual `↻` refreshes).
