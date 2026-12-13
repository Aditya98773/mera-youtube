# Mera Youtube — Just Watch. No Ads.

Ad-free YouTube for Android TV / Google TV.

## What's in version 2

- **Family profiles** ("Who's watching?"): separate Home, history, subscriptions, playlists and recommendations.
- **YouTube TV-style Home**: big featured banner for the highlighted video, YouTube TV-size cards; rows for Continue watching, Recommended for you, subscriptions, Shorts, Because you watched…, Trending music, gaming, live.
- **Recommended for you** without a Google account: built from each profile's history, likes and subscriptions (India, Hindi + English).
- **Explore**: Trending, Music, Movies, Gaming, News, Live, Comedy, Sports, Podcasts, Technology.
- **Watch page**: Up next + autoplay card, chapters (marks on the seek bar + Chapters list), preview pictures while skipping, audio-only mode, save to your own playlists, quality/speed, captions, SponsorBlock.
- **My playlists**: make your own playlists on the TV (hold OK on a video → Save to playlist).
- **Search**: on-screen keyboard, live suggestions, voice search (fixed), remote mic/search button, Google Assistant "search on Mera Youtube".
- **Phone page** (`http://<tv-ip>:8765`, QR code in Settings): send a YouTube link to play on the TV, and import your subscriptions from Google Takeout (`subscriptions.csv`).
- **Cast from phone**: YouTube app → Settings → Watch on TV → Enter TV code (shown in Settings). Then choose "Mera Youtube" in the phone's Cast list. Unofficial; works while the app is open.
- **Updates**: GitHub Actions rebuilds every Monday with the newest YouTube library and publishes a release; the app checks daily and shows "Update available → Install". Settings → About & updates → Check for updates.
- Crash reports are saved to `/sdcard/Android/data/com.aditya.adfreetube/files/crash.txt`.

## Install on your TV

1. On the TV: **Settings → System → About → click "Android TV OS build" 7 times** to enable Developer options.
2. **Settings → System → Developer options → turn on USB debugging / Network debugging.**
3. Find the TV's IP: **Settings → Network & Internet → your Wi-Fi**.
4. On the Mac (same Wi-Fi):

   ```sh
   cd ~/AdFreeTube
   ~/Library/Android/sdk/platform-tools/adb connect <TV-IP>:5555   # accept the prompt on the TV
   ./gradlew installRelease   # release build is much smoother than debug
   # Pre-compile for this TV (big smoothness win on slow TV chips, takes ~2 min):
   ~/Library/Android/sdk/platform-tools/adb shell cmd package compile -m speed -f com.aditya.adfreetube
   ```

   On Android TV 11+ with "Wireless debugging", use `adb pair <ip>:<pair-port>` first.

The app shows up as **Mera Youtube** in the TV's app row.

**No-computer alternative:** copy `app/build/outputs/apk/release/app-release.apk` to a USB stick or Google Drive, then install it on the TV with a file manager app (e.g. "Downloader" or "File Commander"). Allow "Install unknown apps" for that file manager.

## Branding

`branding/sharmas-tube-logo.png` (1254×1254) is the official logo. The SVG templates in `branding/` place it into each asset, and `python3 branding/render.py` regenerates the TV banner (up to 1280×720 for 4K), launcher icons, adaptive-icon foreground, splash logo, splash wordmark and the in-app header mark. The earlier vector logo is kept as `branding/sharmas-tube-logo.svg`. Brand colours: #FF3030 (primary), #101010 (background), #FFFFFF (text).

## Backup

Back up this whole `AdFreeTube` folder. `signing/debug.keystore` is a copy of `~/.android/debug.keystore`, the key the installed app is signed with. Updates only install over the existing app (keeping history, subscriptions and settings) if they're signed with this same key. On a new Mac, copy it back to `~/.android/debug.keystore` before building.

## Updates via GitHub

`.github/workflows/build.yml` builds on every push and every Monday, bumps NewPipeExtractor to its latest release, and publishes `mera-youtube.apk` + `update.json` as the latest GitHub release when something changed. It needs one secret, `KEYSTORE_B64` (base64 of `signing/debug.keystore`), so updates are signed with the same key as the installed app. The app reads `https://github.com/<UPDATE_REPO>/releases/latest/download/update.json` (`UPDATE_REPO` is set in `app/build.gradle.kts`).

## Build

```sh
./gradlew assembleRelease         # APK -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest       # live check that YouTube extraction + downloads still work
```

## When videos stop loading

YouTube changes its site often. If videos stop playing, bump the extractor version in `app/build.gradle.kts`
(`com.github.TeamNewPipe:NewPipeExtractor:vX.Y.Z`, see [releases](https://github.com/TeamNewPipe/NewPipeExtractor/releases)), rebuild and reinstall.

## Code map

| File | What it does |
|---|---|
| `data/YouTube.kt` | Home rows, search, video info |
| `data/SponsorBlock.kt` | Fetches segments to skip |
| `data/History.kt` | Local watch/search history |
| `player/StreamPicker.kt` | Picks the best video + audio streams your TV can decode |
| `player/YoutubeDataSource.kt` | Downloads streams the way YouTube's own player does (avoids throttling/403) |
| `ui/*` | Compose for TV screens: Home, Search, Player |

> Note: this uses YouTube without its official API, which is against YouTube's Terms of Service. It's meant for personal use only.
> Don't publish it on the Play Store.
