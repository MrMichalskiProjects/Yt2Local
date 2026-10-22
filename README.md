# Yt2Local

Downloads a YouTube playlist to a folder on your phone as real audio files, plus a playlist file
any music player can open.

A playlist becomes a self-describing folder: the audio, an `.m3u8` that VLC or Poweramp will play
directly, and a `.sources.json` recording which video each file came from. Copy the folder to a
PC and nothing is lost. There is no database, so the app can never disagree with the disk.

```
Music/Yt2Local/Chill Mix/
├── Chill Mix.m3u8                                  play this anywhere
├── Chill Mix.sources.json                          where each file came from
├── 001 - Rick Astley - Never Gonna Give You Up.opus
└── 002 - Daft Punk - Around the World.m4a
```

## Status

Builds clean, and 34 unit tests cover the playlist codecs, the reconciler and the artist/title
heuristics. **The app has not been run on a device yet** - no hardware or emulator was available
during development, so the SAF folder picker, the yt-dlp process, the foreground service and every
screen are unverified. See [First run](#first-run) for what to check.

## What it does

- Fetch any public or unlisted YouTube playlist, or a single video, from a pasted link or a link
  shared from the YouTube app.
- Download the audio with no re-encoding, so nothing is lost to a second lossy pass.
- Save to any folder you choose, and remember where every playlist lives.
- Reorder tracks by dragging, remove tracks, optionally deleting the audio file with them.
- Pick up edits made in other apps: reorder the playlist in VLC and this app adopts it.
- Keep downloading in the background with a progress notification.
- Tune how hard it hits YouTube, with live-adjustable parallelism.

## What it does not do

| | Why |
|---|---|
| No login | Not implemented yet. Private playlists, Watch Later, Liked and age-restricted tracks are unreachable. See [Adding login](docs/ARCHITECTURE.md#adding-login-later). |
| No MP3 conversion | YouTube never serves MP3, so producing one means re-encoding lossy audio into a different lossy codec. Dropping the converter also removes ffmpeg, roughly 33 MB per ABI. |
| No embedded tags | Follows from having no ffmpeg. Metadata lives in the JSON and the m3u8, and files are named `NNN - Artist - Title.ext`. A pure-Java tagger would fix this for about 1 MB. |

## Requirements

| | |
|---|---|
| Device | Android 7.0 (API 24) or newer, `armeabi-v7a`, `arm64-v8a`, `x86` or `x86_64` |
| Build | JDK 21 (the Gradle toolchain fetches it), Android SDK platform 36 or 36.1 |
| Toolchain | Gradle 9.4.1 and AGP 9.2.1, both via the wrapper |

## Build

```bash
./gradlew :app:assembleDebug        # APKs, one per ABI plus a universal
./gradlew :app:testDebugUnitTest    # unit tests
./gradlew :app:installDebug         # build and install to a connected device
```

APKs land in `app/build/outputs/apk/debug/`. Install the one matching your device, almost always
`app-arm64-v8a-debug.apk`.

| APK | Size |
|---|---|
| `app-arm64-v8a-debug.apk` | 25.7 MB |
| `app-armeabi-v7a-debug.apk` | 24.3 MB |
| `app-universal-debug.apk` | 65.6 MB |

Most of that is the bundled Python runtime and yt-dlp, which is why per-ABI splits are on. For
comparison, Seal, the best known app built on the same engine, ships arm64 at 43 MB because it
also bundles ffmpeg.

The `release` build type currently has optimization disabled and no signing config, so it produces
an unsigned, unminified APK. Add a signing config before using it for anything real.

## Using it

**Add a playlist.** Tap Add, paste a playlist link, choose a destination folder, tap Fetch
playlist. You get the title and track count before anything is written, so a bad link never leaves
an empty folder behind. Then save, with or without starting downloads immediately.

You can also share a link straight from the YouTube app into Yt2Local.

**The folder you choose** is granted through Android's folder picker, and the grant is persisted,
so it survives reboots. Any folder works. `Music/` is a good default because media scanners index
it, which makes the playlist visible to other music apps.

**Manage a playlist.** Open it to see every track and its state. Drag the handle to reorder, which
rewrites the `.m3u8` when you let go. Tap a track for: download again, remove from playlist, or
remove and delete the file.

**Settings** has two sliders:

| Setting | Default | What it does |
|---|---|---|
| Parallel downloads | 3 | How many tracks download at once. Applied to the running pool immediately, so you can change it mid-download. Past 3 or so the bottleneck stops being your device and the rate-limiting risk keeps climbing. |
| Delay between requests | 1s | Seconds yt-dlp waits between requests. The most effective defence against being asked to confirm you are not a bot partway through a large playlist. |

There is also a yt-dlp version readout and an update button. YouTube changes often enough to break
whatever build shipped inside the APK, so if downloads suddenly start failing, update first.

## How long a big playlist takes

Roughly **5-15 seconds per track**, split between yt-dlp resolving the video and the audio
transfer itself. For 1000 tracks that is around 1.5-4 hours sequentially, or roughly 30-70 minutes
at 3-4 parallel. Both figures swing hard with your network and phone, so benchmark 20 tracks
before trusting them for a thousand.

Being logged out costs reliability rather than speed. A thousand back-to-back extractions from one
IP is exactly the pattern that triggers YouTube's bot check. If you hit it, raise the request
delay and lower parallelism.

## First run

Since nothing has been exercised on hardware yet, this is the order worth testing:

1. Launch. First start unpacks the bundled Python runtime, which takes a few seconds in the
   background.
2. Add a short public playlist, five or ten tracks, and pick a folder.
3. Confirm audio files appear beside a valid `.m3u8` and `.sources.json`.
4. Open the `.m3u8` in another music player and confirm it plays.
5. Reorder the playlist in that other player, reopen it here, and confirm the new order is adopted.
6. Delete an audio file outside the app and reopen: the track should show as missing.

## Documentation

- [Playlist format](docs/PLAYLIST_FORMAT.md) - the on-disk format and the rules for resolving
  disagreements between the two files.
- [Architecture](docs/ARCHITECTURE.md) - code layout, threading, storage model and the reasoning
  behind the main decisions.
- [Troubleshooting](docs/TROUBLESHOOTING.md) - download failures, bot checks, lost folder access.

## A note on use

This is a personal tool for making local copies of playlists. Downloading from YouTube is against
its Terms of Service, and what is lawful depends on your jurisdiction and on the rights to the
material. That call is yours.
