# Architecture

Plain Java, Material 3 views, no Kotlin and no Compose. Everything below follows from two
decisions: **the files on disk are the store**, and **no format conversion ever happens**.

## The shape of it

```
                    ui/                 Activities, adapters, foreground service
                     │
        ┌────────────┼────────────┐
        │                         │
    engine/                    store/
  yt-dlp, queue,          SAF I/O, codecs,
  naming, settings        reconciler, registry
        │                         │
        └────────────┬────────────┘
                  model/
        Playlist, Track, file naming
             (no Android types)
```

`model/` and the codecs in `store/` are free of Android imports, which is why the tricky parts -
the format round trip, the reconciler, the naming heuristics - are covered by ordinary JVM unit
tests rather than instrumentation tests.

`usecase/` sits between `ui/` and the layers below it. Its classes see only small interfaces
(`AudioFolder`, `PlaylistWriter`, `TagWriter`, `DownloadQueue`, `MediaProbe`, `PickedFile`,
`ImageSource`), which `store/`, `engine/` and `ui/track/` implement. The per-track file work is
tested on the JVM against fakes.

## Packages

### `model/` - plain data, no Android

| Class | Role |
|---|---|
| `Track` | One playlist entry. Identity is `id`, never `videoId` or the file name. Holds `title`, `artist`, `durationSec`, `edited`, `origin`, `media` and flat file state. Owns its state changes: pending, redownload of the original, URL or local file swap, rename, `fileState` and `restore`. |
| `TrackFileState` | Snapshot of a track's file fields and `media`, used to undo a recording swap. |
| `Playlist` | Title, remotes, tombstones, ordered tracks, and the SAF folder URI as a string. Owns `move`, `remove`, `findById`, `neighbor`, `addTombstoneFor`, and the `trash` and `forgotten` folder names. |
| `Origin` | Why a track is in the playlist: `remote` (ref, key, occurrence, status, last-seen snapshot) or `manual`. |
| `Media` | Where the current audio comes from: source key, download URL, original file name. |
| `UpstreamSnapshot` | Last-seen upstream title, channel, duration, URL and thumbnail. |
| `UpstreamEntry` | One fetched upstream item, including `available`. |
| `Remote`, `Tombstone` | Upstream playlist registration and deleted-upstream marker. |
| `PlaylistSync` | Merge, adopt-upstream-order and group helpers. Pure JVM code. |
| `SourceKey`, `TrackIds` | Stable provider:id keys, URL fallback, random local ids. |
| `TrackState` | `pending`, `downloading`, `downloaded`, `failed`, `missing`. |
| `FileNames`, `TrackNaming` | Sanitising, extension parsing, artist/title guessing. |
| `MediaTypes` | Audio MIME type by extension and image MIME type by file name. |

### `store/` - the files are the database

| Class | Role |
|---|---|
| `M3uCodec` | Reads and writes the extended M3U. Strictly standard, no custom directives. |
| `PlaylistCodec` | Reads and writes `.yt2local.json`. Refuses a foreign or newer-versioned file. |
| `PlaylistReconciler` | Presence reconciliation, external m3u8 order adoption, untracked file list. |
| `PlaylistStore` | Loads and saves a playlist folder; creates folders; imports downloaded audio; keeps `m3uHash`. |
| `Saf` | Storage Access Framework helpers. Every write in the app goes through here. |
| `SafAudioFolder` | `AudioFolder` over one playlist folder: copy out, import, rename, move to and copy from `trash/` or `forgotten/`, delete. A failed delete throws. |
| `StorePlaylistWriter` | `PlaylistWriter` over `PlaylistStore.save`. |
| `PickedDocument` | `PickedFile` over a document picked with `ACTION_OPEN_DOCUMENT`: display name, MIME type, extension, stream. |
| `Hash` | SHA-256 hex for the m3u8 change check. |
| `LibraryRegistry` | `filesDir/library.json`: where playlists live, plus cached counts. |
| `Timestamps` | ISO-8601 UTC. Uses `SimpleDateFormat` because minSdk 24 predates `java.time`. |

### `engine/` - yt-dlp and the queue

| Class | Role |
|---|---|
| `Ytdlp` | Java-facing wrapper over the Kotlin bindings. The only file that touches them. |
| `PlaylistResolver` | Playlist URL to `UpstreamEntry` list, via `--flat-playlist --dump-single-json`. Provider comes from the extractor key. Keeps unavailable entries flagged. |
| `TrackNaming` | Moved to `model/`; guesses artist and title from the video title and channel. |
| `AudioTags` | Clears standard tags and writes title, artist and artwork with the Kaned1as jaudiotagger fork. |
| `AudioTagWriter` | `TagWriter` over `AudioTags`; tagger failures become `IOException`. |
| `RetrieverMediaProbe` | `MediaProbe` that reads the duration of a local file with `MediaMetadataRetriever`. |
| `UrlImageSource` | `ImageSource` that downloads a cover image over HTTP. |
| `AndroidArtwork` | Jaudiotagger artwork implementation using `BitmapFactory` instead of `javax.imageio`. |
| `OggRemuxer` | Remuxes Opus from WebM to Ogg with `MediaExtractor` and `MediaMuxer` on API 29+. |
| `YoutubeCoverArt` | Fetches YouTube covers by key, or the upstream snapshot thumbnail for other providers. |
| `DownloadManager` | The work queue: parallel workers keyed by track `id`, per-track cancel, debounced writes, progress fan-out to `TrackListener` and `QueueListener`. |
| `Settings` | Parallelism and request delay, in SharedPreferences. |

### `usecase/` - per-track operations, no Android

| Class | Role |
|---|---|
| `EditTrack` | Renames a track, `Untitled` for an empty name, and saves. |
| `DownloadTrack` | Marks a track pending, restoring the original media for a file-swapped remote track, and enqueues it; cancels. |
| `SwapRecording` | From URL: points `media` at the URL and enqueues. From file: tags a cache copy, imports it, moves the old file to `trash/`, renames, returns a `SwapUndo`. |
| `RevertSwap` | Restores the old file from `trash/` and the saved `TrackFileState`; discards the trashed copy. |
| `SwapCoverArt` | Writes artwork into a cache copy of the audio and replaces the file under the same name. |
| `RemoveTrack` | Disposes of the audio through an `AudioDisposal` (`ForgetAudio` or `DeleteAudio`), adds a tombstone, removes the track and saves. |
| `Image`, `PickedImageSource` | A loaded cover image with its MIME type, and the `ImageSource` for a picked file. |
| `TrackException` | `NOT_DOWNLOADED` or `UNSUPPORTED_FORMAT`, mapped to string resources by the UI. |

Use cases take the playlist lock only to read or write track fields and to save. SAF copies,
tagging and downloads of cover images run outside it.

### `ui/` - Material 3 views

| Class | Role |
|---|---|
| `MainActivity` | The library. Reads the cached registry, so launching touches no SAF. |
| `AddPlaylistActivity` | URL, folder picker, fetch, preview, save. |
| `PlaylistActivity` | Track list and drag reorder; opens the per-track view. |
| `FastScroller` | Sliding thumb overlay for fast scrolling the playlist, with a row-number bubble. |
| `FastScrollMath` | Thumb position, drag-to-row and bubble label math for FastScroller. |
| `PlaylistSessions` | Returns the attached playlist, or loads and attaches one. |
| `CoverArtLoader` | Decodes embedded artwork for the song screen and the list thumbnails. |
| `CoverArtCache` | In-memory LRU caches for decoded covers and thumbnails, the per-folder document listings, and files known to have none. |
| `SettingsActivity` | The two sliders and the yt-dlp updater. |
| `DownloadService` | Foreground service that keeps the queue alive. |
| `TrackAdapter`, `PlaylistAdapter`, `ReorderCallback` | List plumbing. `TrackAdapter` binds the per-row cover thumbnail. |

### `ui/track/` - the per-track screen

| Class | Role |
|---|---|
| `TrackActivity` | Wires the pieces below together and observes `TrackViewModel`. |
| `TrackViewModel` | Current track, progress, busy state, pending swap undo, messages and the result for `PlaylistActivity`. Runs the use cases and survives rotation. |
| `TrackDependencies` | Builds the use cases with their Android implementations for one playlist. |
| `TrackMenu`, `TrackAction`, `TrackActions` | One class per menu action with its visibility and title rule. |
| `TrackDialogs` | Source chooser, URL input, edit, remove flow and the swap undo dialog. |
| `CoverArtPresenter` | Cover loading, caching, neighbour prefetch and card sizing. |
| `SwipeNavigator` | Horizontal fling detection and the slide animation. |
| `TrackStatusBinder` | Status text, colour and progress bar per `TrackState`. |
| `TrackResult` | `ActivityResultContract` between `PlaylistActivity` and `TrackActivity`. |
| `ServiceDownloadQueue` | `DownloadQueue` over `DownloadManager` and `DownloadService`. |

Each `PlaylistActivity` row shows a 48dp `centerCrop` thumbnail of the embedded artwork, or the
placeholder. Thumbnails are decoded on 2 to 4 background-priority threads (half the cores),
cropped to exactly the square, and kept in a separate LRU sized for the open playlist: one exact
thumbnail per track with a file, plus 25%, between 4MB and a quarter of `Runtime.maxMemory()`. The
cache is trimmed when the app goes to the background and emptied under memory pressure. Files
without artwork are remembered so they are not read again while scrolling, and rows in the
`missing` state skip loading entirely. Keys include `downloadedAt`, so a redownload gets a fresh
entry instead of stale art, and a per-file version bumped on a cover swap replaces only that
track's entry.

## Storage: why downloads are copied, not written directly

The user picks a folder through `ACTION_OPEN_DOCUMENT_TREE` and the grant is persisted, so it
survives reboots. This works identically from API 24 to 36 and needs no runtime permission, which
is what makes "remember where playlists are saved" a solved problem rather than a scoped-storage
fight.

The catch: **yt-dlp is a native process and cannot write to a `content://` URI.** So every
download goes to a private cache directory, which is a real filesystem path, and is then streamed
into the SAF tree and the temp copy deleted. For a four-minute track this costs a few megabytes of
copying, which is noise next to the download.

Two consequences worth knowing:

- Each download gets its own temp directory, because the container extension is not known until
  yt-dlp finishes. The produced file is identified by listing that directory afterwards.
- Directory listings use a single `DocumentsContract` cursor query rather than
  `DocumentFile.listFiles()`, which issues one query per child and is unusably slow for a folder
  of a thousand tracks.

## Threading

| Thread | What runs there |
|---|---|
| Main | All UI. Every `DownloadManager` callback is posted here. |
| `Async.IO` (cached pool) | SAF reads and writes, playlist resolution, one-off work from activities. |
| `yt-dl-worker` × N | One yt-dlp process each. N is the parallelism slider, resized live. |
| `playlist-writer` (single) | Every playlist file write. Serialised by construction. |
| yt-dlp reader threads | Inside the library; progress is forwarded and posted to main. |

Two locks, both narrow:

- `synchronized (playlist)` guards mutation of a playlist's track list. Workers, the writer thread
  and the UI all share one `Playlist` instance per folder, handed out by `DownloadManager.attach`,
  so opening a playlist mid-download shows live state instead of a stale snapshot.
- `synchronized (this)` on `DownloadManager` guards the sessions map.

### Writes are debounced

Completing a track does not write the playlist. It marks the session dirty, and the writer thread
flushes every 5 seconds plus once when the queue drains. Rewriting a 1000-track JSON document
through SAF once per track would take longer than the downloads.

The trade is a crash losing at most 5 seconds of state, which costs nothing: the reconciler
rebuilds the truth from the folder contents on next open.

## Data flow

**Adding a playlist.** Resolve with `--flat-playlist` first, which reads listing pages only and
never touches individual videos, so a thousand items resolve in seconds. Show the user the title
and count. Only then create the folder, register one remote, write both files with every track
`pending`, record the location in the registry, and enqueue.

**Downloading a track.** Mark `downloading`, run yt-dlp into a private temp dir, copy into the SAF
folder as `NNN - Artist - Title.ext`, delete any stale file from a previous attempt under a
different extension, record file name, size, format id and timestamp, then mark the session dirty.
The download uses `media.url`, and workers find their track by local `id`. Failures record the
first `ERROR:` line from yt-dlp's stderr and mark the track `failed`.

**Opening a playlist.** If it is mid-download, reuse the instance the workers are mutating.
Otherwise read both files, list the folder, reconcile presence, and write back immediately if
anything changed or the m3u8 hash no longer matches.

**Reordering.** Dragging only moves `Track` objects in the in-memory list, which is the placement
order. `ReorderCallback` fires once when the gesture ends, then both files are written. Dragging
across fifty rows is one write, not fifty.

**Syncing.** Not exposed in the UI yet. `PlaylistSync.merge` takes a fetched `UpstreamEntry` list,
matches by remote/key/occurrence and edits the playlist in place; `adoptUpstreamOrder` reorders it.

## Decisions and why

**No database.** The playlist folder already contains everything. A database would be a second
source of truth that can disagree with the disk, and would make a folder copied to another device
meaningless. `library.json` is a pure index of locations plus cached counts; deleting it loses
nothing but the list.

**A track has a local id, an origin and a media source.** `id` never changes and survives file
renames and redownloads. `origin` is why the track is in the playlist and is what sync matches.
`media` is where the audio comes from, so replacing the recording does not detach the track from
its upstream entry.

**The JSON owns order, the m3u8 is an export.** `order` is an array of local ids and the only
place position exists. The m3u8 is rewritten from it on every save and carries a hash. If another
program changes the m3u8, the app can adopt its order by file name through
`PlaylistReconciler.adoptExternalOrder`. A stale m3u8 that does not account for every downloaded
track is not trusted to reorder anything.

**Anchors are derived, not stored.** A manual or gone track stays put when a neighbour is deleted,
because its anchor is recomputed from the nearest upstream track above it. No chain repair is
needed.

**No ffmpeg.** It exists to convert formats and write tags. Conversion is unwanted, and tags can be
had from a pure-Java tagger. Dropping it removes about 33 MB per ABI, roughly three quarters of
what a comparable app ships. The engine still sets `--ffmpeg-location`, which is harmless because
nothing requests postprocessing.

**A foreground service, not WorkManager.** The queue is a long-lived in-memory object with live
progress and a user-adjustable worker count. WorkManager's per-item scheduling model fits that
badly. Hours of downloading needs a foreground service either way.

Android 15+ allows a `dataSync` service a cumulative six hours per 24 and then calls
`Service.onTimeout`, killing the app if it does not stop within seconds. `DownloadService`
implements it by cancelling the queue and stopping. That is safe because progress is on disk, and
bringing the app to the foreground resets the allowance.

**ABI splits.** The bundled Python runtime and yt-dlp are about 14 MB per architecture. A
universal APK carries four copies.

## Testing

113 JVM unit tests, no instrumentation tests yet.

```bash
./gradlew :app:testDebugUnitTest
```

Covered: playlist codec round trips, foreign and newer input, source keys and URL normalization,
track id generation, every sync step (match before mutation, edited fields kept, overridden
duration kept, duplicates and tombstones, insertion after a group and after START, gone with keep
and forget, safety aborts and forced apply, unavailable entries), adopt-upstream-order, every row
of the neighbour table, presence reconciliation, external order adoption, untracked files, the
m3u8 hash, yt-dlp source-key parsing and NA handling, artist/title heuristics, file name
sanitising, reorder arithmetic, fast scroller thumb and jump math, track and playlist state
changes, and every per-track use case against fakes (swap from file and its failure paths, revert,
cover swap, forget, delete, edit, download).

Not covered: anything touching Android. SAF I/O, the yt-dlp process, the service and the UI have
no automated coverage and have not been run on a device.

`android.jar` stubs `org.json` so every method throws, which is why `org.json:json` is a
`testImplementation` dependency - it supplies a real implementation for JVM tests.

## Extension points

### Adding login later

`Ytdlp.download` and `PlaylistResolver.resolve` both build a `YoutubeDLRequest` in one place. Login
means writing a Netscape `cookies.txt` and adding `--cookies <path>` to both, which needs no
structural change.

The cookies come from signing in through a WebView and reading `CookieManager`. Google sometimes
blocks embedded sign-in with "this browser or app may not be secure", usually worked around by
spoofing a desktop user agent, so an import path for a `cookies.txt` exported from desktop Firefox
is a worthwhile fallback. Note that PO tokens no longer reliably bypass the bot check, so cookies
plus a residential IP is the mechanism that actually works.

### Tags

`CoverArtLoader` reads embedded artwork with `MediaMetadataRetriever.getEmbeddedPicture()`, so files
tagged elsewhere show a cover today. `Swap recording -> From file` clears the standard tags and
writes `TITLE` and `ARTIST` through `AudioTags`, which wraps the Kaned1as jaudiotagger fork. The
file is tagged in app cache because the tagger needs a real `File`, then copied into the SAF
folder. `Swap cover art` uses the same flow and writes artwork through `AndroidArtwork`.

`AndroidArtwork` replaces the fork's `StandardArtwork` image handling with `BitmapFactory`, because
`StandardArtwork` calls `javax.imageio`, which Android does not ship. Formats jaudiotagger supports
work; WebM is rejected.

Downloads are tagged in `DownloadManager.runOne` before `PlaylistStore.importAudio` copies the
file into SAF. On API 29+ a WebM Opus download is first remuxed to Ogg, so the tagger can handle
it. On older versions yt-dlp prefers M4A. The app then writes `TITLE`, `ARTIST` and cover art. A
`youtube:` media key resolves the cover through `i.ytimg.com`; other providers use the upstream
snapshot thumbnail. A remux or tagging failure does not fail the download; WebM then stays
untagged.

### Supporting other sites

yt-dlp handles a thousand sites already. `PlaylistResolver` takes the provider from the entry's
extractor key and builds `provider:id` source keys, so YouTube is no longer hardcoded. `TrackNaming`
still contains YouTube-specific heuristics, and `YoutubeCoverArt` uses the YouTube image host only
for `youtube:` keys. Everything else downstream is source-agnostic.
