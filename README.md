# Mera Youtube — Just Watch. No Ads.

Ad-free YouTube for Android TV / Google TV.

Personal-use TV app. No ads, no Google account, no tracking. Your history stays on the TV.

- **No ads**: videos are fetched directly with [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), so YouTube's ad system is never involved.
- **Sponsor skipping**: [SponsorBlock](https://sponsor.ajay.app) auto-skips sponsor reads, self-promo, "like & subscribe" reminders, intros and outros.
- YouTube TV look & feel: side menu (Search, Home, Shorts, Subscriptions, Library, Settings), topic chips, shelves with channel avatars, views and upload time, YouTube-style "pivot" scrolling where the focused row/card glides to a fixed spot.
- Fast: videos start loading while you hover a card, thumbnails are disk-cached, rows appear as they load, and lists keep loading as you scroll.
- Home rows: Continue watching (red progress bars), subscriptions, "Because you watched…", Shorts, recent searches, Watch later, Gaming, Live, Podcasts.
- **Shorts**: vertical player, ↑/↓ to swipe, likes, subscribe; Shorts shelf on Home and a Shorts tab.
- **Playlists**: in search results and channel pages; Play all (queue), Save playlist.
- **Watch later / Liked videos / History** in Library. Hold OK on any video for a menu (Watch later, Like, Go to channel, Remove from history).
- Channel pages with Videos / Shorts / Live / Playlists tabs. Local subscriptions (no Google account).
- YouTube TV style search: built-in on-screen keyboard (no system keyboard covering the screen), live suggestions and results as you type, voice, channels + playlists mixed into the results.
- Player: YouTube-style controls, red seek bar with SponsorBlock segments in green, quality + playback speed menu, captions, like, Watch later, description panel, resume where you left off, Up next / queue and autoplay countdown.
- Remote: OK = play/pause, ←/→ = seek 10s (hold to scrub faster), ↓ = controls / related videos, Back = hide controls → side menu → exit, → from the side menu jumps back to content.

Note: some TV chips (e.g. Realtek) can't decode vertical video taller than 1088px, so Shorts play at 480p on them; normal videos play up to 1080p/4K.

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
