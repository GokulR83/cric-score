# Cricket Score Widget

Android home-screen live cricket score widget built with Jetpack Glance (`minSdk 26`, 4x3 cells). Currently runs with sample data (Phase 1); tap the `↻` button on the widget to bowl the next ball.

## Design Preview

Once GitHub Pages is enabled in repository settings (`Settings -> Pages -> Source: GitHub Actions`), the interactive sample-data preview is available at:

- `https://GokulR83.github.io/cric-score/`

(The preview uses sample data only and contains no API keys.)

## Download APK

Every push to `main` builds a debug APK and publishes it to the `latest` GitHub Release:

- Stable APK link: `https://github.com/GokulR83/cric-score/releases/download/latest/cricket-widget-debug.apk`
- Or open the **Actions** tab, select the latest **Build Debug APK** run, and download the `cricket-widget-debug-apk` artifact.

## How to install the APK

1. On your Android phone, open the stable `latest` release link above (or download and unzip the artifact from GitHub Actions).
2. Tap the downloaded `cricket-widget-debug.apk` file.
3. If Android asks for permission to install unknown apps from your browser or Files app, tap **Settings** and enable **Allow from this source**, then go back and tap **Install**.
4. After installation finishes, long-press an empty area on your home screen, tap **Widgets**, find **Cricket Widget**, and drag the 4x3 widget onto your home screen.
5. Tap `↻` on the widget to advance the sample match.

## Live Data Setup (Cloudflare Worker)

The `worker/` directory contains a TypeScript Cloudflare Worker that holds your CricketData.org API key as a secret, caches responses for 20 seconds, and serves normalized JSON at `/matches` and `/score`.

1. Install dependencies and log in to Cloudflare (free tier):
   ```powershell
   cd worker
   npm install
   npx wrangler login
   ```
2. Store your API key as a Worker secret (never commit it):
   ```powershell
   npx wrangler secret put CRICKETDATA_API_KEY
   ```
3. Deploy the Worker:
   ```powershell
   npx wrangler deploy
   ```
4. Copy the `https://cric-score-worker.<your-subdomain>.workers.dev` URL into the **Cricket Widget** app (or the widget setup screen when adding a widget), uncheck **Use sample data**, and tap **Save & Refresh Widgets**.

## Project Structure

- `app/src/main/java/com/gokul/cricketwidget/CricketWidget.kt` — Jetpack Glance widget & `CricketWidgetReceiver`
- `app/src/main/java/com/gokul/cricketwidget/ScoreRepository.kt` — Worker API client, `LiveScore` model, and sample-data fallback
- `app/src/main/java/com/gokul/cricketwidget/ScoreSyncWorker.kt` — `WorkManager` 15-minute background refresh fallback
- `app/src/main/java/com/gokul/cricketwidget/CricketWidgetConfigureActivity.kt` — Per-widget live match & favorite team setup screen
- `app/src/main/java/com/gokul/cricketwidget/MainActivity.kt` — App settings screen (Worker URL & sample-mode toggle)
- `worker/src/index.ts` — Cloudflare Worker API proxy with 20s caching
- `docs/index.html` — Live web portal replica of the App & Widget Gallery (no API keys; Live + Sample toggle)
- `BUILD_STORY.md` — Full engineering log of problems encountered, solutions, and API/quota optimizations
- `.github/workflows/build-apk.yml` — Builds debug APK and updates the `latest` GitHub Release
- `.github/workflows/pages.yml` — Deploys `docs/` to GitHub Pages
