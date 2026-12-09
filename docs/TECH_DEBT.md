# Tech debt regarding Yt2Local project

Agreed follow-ups, none implemented yet. Ordered by payoff.

## 1. Long critical sections (`flushDirty` / UI)

`PlaylistStore.save()` does SAF I/O while holding the playlist monitor, and the Activities
take that monitor on the main thread (`MainActivity:134`, `PlaylistActivity:200/220/237`).

Fix:
- Split `PlaylistStore.save` into `encode(playlist)` (in-memory, caller holds lock) and
  `write(ctx, playlist, snapshot)` (SAF, no lock held).
- `flushDirty` encodes under the lock, writes outside it; dirty flag handles staleness.
- Add `Playlist.stats()` returning counts, so the UI takes the lock for microseconds only.
- Apply the same split at the Activity save sites.

## 2. Lock identity

`synchronized (playlist)` locks a public mutable domain object.

Fix:
- Give `Playlist` a `private final Object lock` with `locked(Runnable)` / `locked(Supplier<T>)`
  accessors and remove external `synchronized (playlist)`.
- Long term: confine playlist mutation to `DownloadManager`'s writer thread and let the UI
  consume snapshots.

## 3. Error model

Domain failures are flattened to strings (`Async.Result.message()`, `Track.error`,
`shortMessage()` scraping yt-dlp stderr).

Fix:
- Add `AppException extends Exception` with `Kind { CANCELLED, NO_ACCESS, NOT_FOUND,
  BAD_FORMAT, STORAGE, NETWORK, ENGINE, UNKNOWN }`.
- Throw it from `Saf`/`PlaylistStore`/`PlaylistCodec`/`Ytdlp` instead of returning null or
  reusing `JSONException` for format errors.
- Store a typed error on `Track` (add `errorKind` to the playlist JSON, keep `error` as detail,
  bump `PlaylistCodec.VERSION`).
- `Async.Result` keeps the exception; add `kind()`; log unexpected exceptions with stack trace.
- Narrow broad `catch (Exception)`; UI maps `Kind` to string resources, never displays raw messages.

## 4. `LibraryRegistry` lost updates (real bug)

`LibraryRegistry` is loaded and saved independently from several `Async.io` tasks
(`PlaylistActivity.confirmDeletePlaylist`, `refreshRegistryCounts`, `MainActivity`,
`AddPlaylistActivity`). Two overlapping read-modify-write cycles can clobber each other and
drop a playlist or stale counts.

Fix: keep one process-wide instance owned by a single executor (or guard the whole
load-modify-save with one lock).
