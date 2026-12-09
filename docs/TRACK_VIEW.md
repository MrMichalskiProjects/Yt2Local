# Per-track view

`ui/track/TrackActivity` is the single-track screen. It opens when a row is tapped in
`PlaylistActivity` and replaces the old options dialog.

Screen state lives in `TrackViewModel`, so a rotation keeps the current track, a running action,
and a pending swap undo dialog. The file work is done by the classes in `usecase/`.

## Layout

Everything below the toolbar is centred on the X axis in a scroll view:

```
[ cover art placeholder or embedded artwork ]
              Track name
              Author
       Origin: Chill Mix
          status text
        progress bar
```

- The cover art card takes the artwork's own aspect ratio, fitted inside a box of the content width
  by 280dp. Wide artwork fills the content width unless the 280dp height limit is reached first, as
  happens in landscape or on a tablet. A portrait cover is 280dp tall and narrower. The placeholder
  and square artwork stay a 280dp square. `centerCrop` only hides rounding differences.
- The placeholder is a single vector: a square outline with an X. There is no per-track artwork
  data in the model and no sidecar file.
- Status text shows `Downloading...`, `Not downloaded`, `Failed: ...` or `File missing`.
- The progress bar sits directly under the status text and is visible only while the track is
  downloading.
- The origin line names the remote playlist, says `added by you` for a manual track, and notes
  when an upstream entry is unavailable or gone.

Horizontal swipes move through the playlist. Swipe left goes to the next track, swipe right to the
previous one. At the first or last track the gesture does nothing. Vertical scrolling is unaffected
because the fling is only accepted when horizontal movement dominates.

The current content slides out and the next track slides in. Cover art for the previous and next
tracks is prefetched into `CoverArtCache`, an in-memory `LruCache`, so the incoming cover usually
appears immediately.

Actions are in the toolbar overflow menu, not in the body:

| Item | Visible when |
|---|---|
| Edit name and author | always, as a toolbar pencil |
| Download | not downloaded and not downloading |
| Swap recording | downloaded |
| Remove... | not downloading; opens the remove flow |

## Shared playlist

`TrackViewModel` loads the playlist through `PlaylistSessions.loadOrAttach`. It returns the
`Playlist` instance already attached to `DownloadManager`, or loads it through `PlaylistStore` and
attaches it. This keeps one object per folder, so downloads and the UI see the same live state.

Mutations still use `synchronized (playlist)`, matching the rest of the app.

## Artwork

Artwork is read with `MediaMetadataRetriever.getEmbeddedPicture()` from the SAF document URI of the
audio file. Decoding lives in `CoverArtLoader`, which the song screen and the playlist list share.
On the song screen it runs on `Async.io` with `inSampleSize` sized for the fitted card, so the
decoded image covers the box without being oversampled. Prefetch into `CoverArtCache` uses the same
target. The cache key includes `downloadedAt` and the box width, so a redownload and a rotate each
decode the cover again.

No cover-art field is added to `Track` and `PlaylistCodec` stores only the upstream thumbnail URL.
Nothing is written next to the audio.

Consequences:

- Files without embedded artwork show the X placeholder. Downloads normally get a YouTube cover
  during import; a failed cover download leaves the placeholder.
- Opus and WebM support for embedded pictures varies by Android version. A null result is handled
  by the placeholder.
- `Swap cover art` rewrites the artwork in the audio file through `AudioTags` and
  `AndroidArtwork`. It works for MP3, M4A, FLAC and Ogg Opus. WebM is rejected because
  jaudiotagger cannot read the container.
- For unsupported containers, the song screen shows a small red warning that metadata cannot
  be changed, and hides the `Swap cover art` menu item.

## Editing name and author

The pencil action opens one dialog with Name and Author fields.

On save:

1. Empty Name becomes `Untitled`, empty Author becomes `null`.
2. `title` and `artist` are updated under the playlist lock, and both names are added to the
   track's `edited` set so sync never overwrites them.
3. `PlaylistStore.save` rewrites both the playlist JSON and the m3u8, so other players see the new
   display name.

The audio file on disk is not renamed yet.

## Actions

### Download

Sets the track to pending, enqueues it through `DownloadManager`, and starts `DownloadService`.
Works for pending, failed and missing tracks. For downloaded tracks the same action is labelled
`Redownload` and replaces the existing audio. A remote track with a file-swapped recording has no
download URL, so the action becomes `Redownload original`: it restores `media` from the origin key
and upstream URL first. When the new download replaces a file-swapped recording, the user's old
file is moved to `trash/`, not deleted. A manual file track has nothing to download, so the item
is hidden. On API
29+ the WebM download is remuxed to Ogg, then `TITLE`, `ARTIST` and a YouTube cover image are
written into the file. Older versions prefer M4A.

### Cancel download

Visible while the track is downloading. `DownloadManager.cancel` marks the track pending again and
cancels its yt-dlp process. Queued downloads for the track are skipped.

### Swap recording

A chooser offers `From URL` or `From file`. For a track that is not downloaded, the same action
is labelled `Insert recording`.

- **From URL** writes the new URL to `media.key` and `media.url`, marks the track pending and
  enqueues it. The old audio stays on disk until the new download succeeds. Because `origin` is
  untouched, the track still matches its upstream entry. After the download, a `url:` media key
  that differs from the origin key is replaced with the `<provider>:<id>` that yt-dlp reports, so
  pasting the original URL stops counting as an override.
- **From file** picks an audio document and copies it to an app cache file. All standard tags are
  cleared, then `TITLE` and `ARTIST` are set to the track values through `AudioTags`. Artwork is
  left as-is, so the new file keeps its own. The tagged file is copied into the playlist folder
  under a temporary
  `swap-<trackId>.<ext>` name, outside the playlist lock.
  Only after the copy succeeds is the old file moved into `trash/` (a missing old file is fine) and
  the copy renamed to the canonical track name. If tagging or copying fails the old file is
  untouched. `media` becomes `{ key: "file", originalName }`, `format` becomes null; `bytes`,
  `downloadedAt` and `durationSec` (when readable) are updated, and the track becomes downloaded.
  The extension comes from the display name, falling back to the document's MIME type, then `m4a`.
  Formats without tagger support, such as WebM, are rejected.

After a swap that replaced an existing recording, a dialog offers:

- **Move to trash**: leave the old file in `trash/`. It will not be deleted automatically.
- **Delete permanently**: delete the trashed copy.
- **Revert recording swap**: delete the new file, restore the old file from `trash/`, and restore
  the track fields `file`, `bytes`, `format`, `durationSec`, `downloadedAt`, `state`, `error` and
  `media`.

Dismissing the dialog keeps the old file in `trash/`.

### Remove

The `Remove...` menu item has two flows.

For a downloaded track it opens a dialog with `Forget`, `Delete` and `Cancel`.

- **Forget** opens a second confirmation dialog showing the full path of the playlist's
  `forgotten/` folder, then moves the audio there through `ForgetAudio`, removes the track and
  saves. A remote track also gets a tombstone so a later sync does not add it back.
- **Delete** opens a second confirmation dialog, then deletes the audio through `DeleteAudio`,
  removes the track and saves. A remote track also gets a tombstone. If the file cannot be
  deleted, the track stays and an error is shown.

For a track that is not downloaded it skips the choice and asks for a single `Remove` confirmation.

All paths finish the activity with `RESULT_OK`, so `PlaylistActivity` refreshes its list and the
cached library counts.

## Deferred

- Renaming the audio file when name or author changes.
- Origin text and metadata.
- Automatic cover art fetching from YouTube.
- Appending tracks to another playlist.
