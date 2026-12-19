# Cricket Score Widget

Android home-screen live cricket score widget built with Jetpack Glance (`minSdk 26`, 4x3 cells). Currently runs with sample data (Phase 1); tap the `↻` button on the widget to bowl the next ball.

## Design Preview

Once GitHub Pages is enabled in repository settings (`Settings -> Pages -> Source: GitHub Actions`), the interactive sample-data preview is available at:

- `https://<your-github-username>.github.io/<your-repo-name>/`

(The preview uses sample data only and contains no API keys.)

## Download APK

Every push to `main` builds a debug APK and publishes it to the `latest` GitHub Release:

- Stable APK link: `https://github.com/<your-github-username>/<your-repo-name>/releases/download/latest/cricket-widget-debug.apk`
- Or open the **Actions** tab, select the latest **Build Debug APK** run, and download the `cricket-widget-debug-apk` artifact.

## How to install the APK

1. On your Android phone, open the stable `latest` release link above (or download and unzip the artifact from GitHub Actions).
2. Tap the downloaded `cricket-widget-debug.apk` file.
3. If Android asks for permission to install unknown apps from your browser or Files app, tap **Settings** and enable **Allow from this source**, then go back and tap **Install**.
4. After installation finishes, long-press an empty area on your home screen, tap **Widgets**, find **Cricket Widget**, and drag the 4x3 widget onto your home screen.
5. Tap `↻` on the widget to advance the sample match.

## Project Structure

- `app/src/main/java/com/gokul/cricketwidget/CricketWidget.kt` — Jetpack Glance widget & `CricketWidgetReceiver`
- `app/src/main/java/com/gokul/cricketwidget/MainActivity.kt` — Minimal launcher activity
- `app/src/main/res/xml/cricket_widget_info.xml` — 4x3 app widget provider metadata
- `docs/index.html` — Static design preview (sample data only)
- `.github/workflows/build-apk.yml` — Builds debug APK and updates the `latest` GitHub Release
- `.github/workflows/pages.yml` — Deploys `docs/` to GitHub Pages
- `scripts/inspect-cricapi.mjs` — Phase 2 inspection script for CricketData.org API fields
