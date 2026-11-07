# The Yt2Local playlist format

A playlist is a **folder**, not a file. Everything needed to understand it lives inside, so the
folder can be copied to a PC, a different phone or an SD card and still make sense.

```
Chill Mix/
├── Chill Mix.m3u8           playable by anything, owns the track order
├── Chill Mix.sources.json   where each file came from, owns everything else
├── 001 - Rick Astley - Never Gonna Give You Up.opus
└── 002 - Daft Punk - Around the World.m4a
```

There is no database. These files are the store. The app keeps only an index of *where* playlists
are (`filesDir/library.json`), and losing that index costs nothing but the list of locations.

## `<name>.m3u8` — order and paths

Plain extended M3U, deliberately with no custom directives, so no player is ever confused by it:

```
#EXTM3U
#PLAYLIST:Chill Mix
#EXTINF:213,Rick Astley - Never Gonna Give You Up
001 - Rick Astley - Never Gonna Give You Up.opus
#EXTINF:428,Daft Punk - Around the World
002 - Daft Punk - Around the World.m4a
```

- Paths are **relative**, so the folder stays portable.
- `.m3u8` rather than `.m3u` because the extension implies UTF-8, which titles need.
- **Only downloaded tracks appear here.** Listing a file that does not exist yet would give every
  player a broken entry for the whole duration of a download run.

## `<name>.sources.json` — provenance and state

```json
{
  "format": "yt2local.sources",
  "version": 1,
  "playlist": {
    "title": "Chill Mix",
    "provider": "youtube",
    "id": "PLxxxx",
    "url": "https://www.youtube.com/playlist?list=PLxxxx",
    "importedAt": "2026-07-30T10:00:00Z",
    "lastSyncedAt": "2026-07-30T10:00:00Z"
  },
  "tracks": {
    "dQw4w9WgXcQ": {
      "order": 0,
      "title": "Never Gonna Give You Up",
      "artist": "Rick Astley",
      "durationSec": 213,
      "url": "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
      "channel": "Rick Astley - Topic",
      "file": "001 - Rick Astley - Never Gonna Give You Up.opus",
      "state": "downloaded",
      "format": "251",
      "bytes": 3412233,
      "downloadedAt": "2026-07-30T10:03:02Z"
    }
  }
}
```

`tracks` is an **object keyed by video id**, not an array. That is the single most important
decision in the format:

- Reordering the playlist in another app rewrites the `.m3u8` and never touches this file.
- A track's provenance survives the audio file being renamed or re-downloaded under a different
  container extension.
- Merging is trivial, because entries are addressed rather than positional.

`state` is one of `pending`, `downloading`, `downloaded`, `failed`, `missing`. Download state
lives here rather than in app storage so that it travels with the folder.

## Which file wins

**The `.m3u8` owns the order of downloaded tracks. The JSON owns everything else.**

The m3u8 is the file other programs read *and rewrite*, so it has to be authoritative for the one
thing they can change. On every open, `PlaylistReconciler` compares the two and:

| Situation | What happens |
|---|---|
| m3u8 order differs from the JSON | The m3u8 order is adopted. Pending tracks keep their slots — they are not swept to the end. |
| m3u8 lists fewer tracks than the JSON believes are downloaded | Order is left alone. A partial or stale file is not trusted to reorder anything. |
| An audio file has vanished | The track flips to `missing`, keeping its file name so it can flip back. |
| A file was dropped into the folder by hand and added to the m3u8 | Adopted as a track keyed `local:<filename>` with a null source URL, so the downloader skips it. |
| Anything changed | Both files are rewritten immediately, so a change is absorbed rather than re-detected forever. |

## Audio

Files are copied byte for byte with no re-encode. On API 29 and newer yt-dlp downloads the best
audio stream, usually Opus around 160 kbps in WebM, and the app remuxes it to Ogg Opus with
`MediaExtractor` and `MediaMuxer`. On older API levels it prefers an M4A/AAC stream instead.

There is deliberately no transcoding step and no MP3 option. YouTube never serves MP3, so
producing one would mean decoding lossy audio and re-encoding it to a different lossy codec, which
loses quality and takes real CPU time on a phone. Skipping it also drops the ffmpeg dependency,
worth roughly 33 MB per ABI, most of the APK.

After download, Yt2Local clears the standard tags, writes `TITLE` and `ARTIST`, and embeds a
YouTube cover image fetched from `i.ytimg.com`. Metadata also lives in the JSON and in the m3u8's
`#EXTINF` lines. Players reading the playlist show proper names; players reading the bare
directory see the tags, unless the download stayed WebM.

Swapping the recording from a local file also writes tags. The chosen file is copied to cache, all
standard tags are cleared, and then `TITLE` and `ARTIST` are set to the track values with the
pure-Java Kaned1as jaudiotagger fork. The tagged file is then copied into the playlist folder.
Artwork is left untouched. Artwork is not copied from the replaced file because jaudiotagger's
Android fork uses `javax.imageio`, which does not exist on Android.

The per-track view reads embedded artwork when a file already has it. `Swap cover art` rewrites
that artwork in the audio file for MP3, M4A, FLAC and Ogg Opus. WebM is not supported.

## Trash

Swapping a recording from a local file moves the replaced audio into a `trash/` subfolder before
the new file takes its place. A dialog then offers to keep it there, delete it permanently, or
revert the swap. Kept files are not removed automatically.

## Compatibility notes

- File names are sanitised for FAT32 and exFAT: `/ \ : * ? " < > |` and control characters become
  spaces, runs of whitespace collapse, names are capped at 120 characters and never end in a dot.
- The numeric prefix keeps a directory listing in playlist order for players that ignore the m3u8.
- `version` is checked on read. A file written by a newer build is refused rather than
  misinterpreted.
