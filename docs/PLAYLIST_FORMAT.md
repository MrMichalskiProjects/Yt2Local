# The Yt2Local playlist format

A playlist is a **folder**, not a file. Everything needed to understand it lives inside, so the
folder can be copied to a PC, a different phone or an SD card and still make sense.

```
Chill Mix/
  Chill Mix.yt2local.json    source of truth
  Chill Mix.m3u8             generated from the JSON on every save
  001 - Rick Astley - Never Gonna Give You Up.opus
  002 - Some Artist - Live Bootleg.flac
  forgotten/
  trash/
```

There is no database. These files are the store. The app keeps only an index of *where* playlists
are (`filesDir/library.json`), and losing that index costs nothing but the list of locations.

## `<name>.yt2local.json`

The old `.sources.json` name is gone. A folder with that suffix is not read and is not converted.
The new format starts at `version` 1.

```json
{
  "format": "yt2local.playlist",
  "version": 1,
  "playlist": {
    "title": "Chill Mix",
    "createdAt": "2026-12-09T10:00:00Z",
    "m3uHash": "5f1c...e2"
  },
  "remotes": {
    "r1": {
      "provider": "youtube",
      "id": "PLxxxx",
      "url": "https://www.youtube.com/playlist?list=PLxxxx",
      "title": "Chill Mix",
      "addedAt": "2026-12-09T10:00:00Z",
      "lastSyncedAt": "2026-12-09T10:00:00Z",
      "onRemoved": "keep"
    }
  },
  "order": ["k3f9a2xq", "p0d7m1zt"],
  "tracks": {
    "k3f9a2xq": {
      "title": "Never Gonna Give You Up",
      "artist": "Rick Astley",
      "durationSec": 213,
      "edited": ["title"],
      "origin": {
        "kind": "remote",
        "remote": "r1",
        "key": "youtube:dQw4w9WgXcQ",
        "occurrence": 1,
        "status": "present",
        "lastSeenAt": "2026-12-09T10:00:00Z",
        "upstream": {
          "title": "Rick Astley - Never Gonna Give You Up (Official Video)",
          "channel": "Rick Astley",
          "durationSec": 213,
          "url": "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
          "thumbnail": "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"
        }
      },
      "media": {
        "key": "youtube:dQw4w9WgXcQ",
        "url": "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
      },
      "file": {
        "name": "001 - Rick Astley - Never Gonna Give You Up.opus",
        "state": "downloaded",
        "format": "251",
        "bytes": 3412233,
        "downloadedAt": "2026-12-09T10:03:02Z"
      }
    },
    "p0d7m1zt": {
      "title": "Live Bootleg",
      "artist": "Some Artist",
      "durationSec": 380,
      "origin": {
        "kind": "manual",
        "addedAt": "2026-12-09T11:00:00Z"
      },
      "media": {
        "key": "file",
        "originalName": "bootleg.flac"
      },
      "file": {
        "name": "002 - Some Artist - Live Bootleg.flac",
        "state": "downloaded"
      }
    }
  },
  "removed": [
    {
      "remote": "r1",
      "key": "youtube:abc123",
      "occurrence": 1,
      "title": "Something I deleted",
      "removedAt": "2026-12-09T12:00:00Z"
    }
  ]
}
```

A track is split into four independent parts:

| Part | Question it answers | Changes when |
|---|---|---|
| `tracks.<id>` | Which track is this? | Never. Eight random base32 characters, generated once. |
| `origin` | Why is it in this playlist? | Never, except status updates from sync. |
| `media` | Where does its audio come from? | Swap recording, revert to original. |
| `file` | What is on disk? | Download, swap, delete, folder scan. |
| position in `order` | Where does it sit? | Reorder, insert, remove. |

Reordering touches only `order`. Swapping a YouTube track's recording to a SoundCloud URL changes
`media` but not `origin`, so the track still matches its YouTube entry on sync. A track whose
`media.key` differs from `origin.key` is overridden.

### Fields

**`playlist`** holds local playlist data. `m3uHash` is the SHA-256 of the m3u8 the app last wrote.

**`remotes`** maps short local refs (`r1`, `r2`) to upstream playlists. It is a map so merging
playlists later needs no format change. A purely manual playlist has an empty map. `onRemoved` is
`keep` or `forget` and decides what sync does with tracks that disappeared upstream.

**`order`** is the placement: an array of track ids. It is the only place position exists.

**`tracks`** is keyed by the local `id`. There is no position in a track.

- `title`, `artist`, `durationSec` are what the app shows and tags with.
- `edited` lists fields the user changed by hand. Sync never overwrites these.
- `origin.kind` is `remote` or `manual`.
  - Remote: `remote`, `key` and `occurrence` identify the upstream entry. `status` is `present`,
    `unavailable` (still listed but private or deleted) or `gone` (no longer listed). `upstream` is
    the last-seen snapshot, used to refresh non-edited fields and to restore the original media.
  - Manual: added by the user, with an `addedAt` timestamp.
- `media.key` is the current audio source: `<provider>:<id>`, `url:<normalized url>` when there is
  no id, or `file` for a user-supplied file. `media.url` is what the downloader uses. A `file`
  track has none, so the downloader skips it.
- `file` holds the local audio state. `downloading` is never read back; it loads as `pending`.

**`removed`** holds tombstones for upstream tracks the user deleted locally. Without them every
sync would re-add them. Manual tracks get no tombstone.

### Source keys

`key = <provider>:<id>`, where `provider` is yt-dlp's extractor key lowercased (`youtube`,
`soundcloud`, `bandcamp`) and `id` is yt-dlp's `id`. The key is stable across URL forms
(`youtu.be`, `music.youtube.com`, `&t=`, tracking params), unlike the URL.

The fallback when an entry has no id is `url:<url with the fragment and tracking parameters removed, lowercased host>`. Tracking parameters removed are `si`, `feature` and `utm_*`; other query parameters such as `v=` and `t=` are kept. Only links that differ by tracking parameters normalize to the same key: `watch?v=X`, `watch?v=X&t=42` and `youtu.be/X` are still three different fallback keys. They line up after a download when the track's key is replaced with yt-dlp's `provider:id`.

### Duplicates

A playlist can contain the same video twice. `occurrence` is 1 for the first copy, 2 for the
second, counted in upstream order. Sync matches the n-th upstream copy to the local track with
occurrence n. If the first copy is removed upstream, the second becomes occurrence 1 and matches
the first local track, which is harmless because the media is identical.

## Placement and the neighbour rule

Placement is the `order` array and nothing else. Anchors are derived, never stored:

> The anchor of a track that is not in the current upstream list (manual, gone, or from another
> remote) is the nearest track above it that is in the upstream list, or START if there is none.
> A track plus the non-upstream tracks directly below it form a group.

A stored anchor (`after: <id>`) would dangle as soon as that track is deleted and would need chain
repair. A derived anchor cannot dangle; deleting a neighbour just makes the next track above the
new anchor.

What happens when neighbours of a manual track `m` change:

| Event | Result |
|---|---|
| Track directly above `m` deleted | `m` does not move. Its anchor becomes the next upstream track above. |
| Track directly below `m` deleted | `m` does not move. Below is irrelevant to anchoring. |
| Every track above `m` deleted | `m` is anchored to START and stays at the top. |
| Neighbour removed upstream, `onRemoved: keep` | Neighbour stays, marked `gone`. Nothing moves. |
| Neighbour removed upstream, `onRemoved: forget` | Neighbour leaves `order`; the caller moves its audio to `forgotten/`, then as "deleted" above. |
| User drags the neighbour elsewhere | `m` does not follow. The user ordered explicitly; `m`'s anchor is re-derived. |
| User drags `m` | Its new anchor is whatever upstream track is now above it. |

Anchoring is to the track above, not below, because playlists mostly grow at the end. With
`[.., Z, m]` and a new upstream `Y` after `Z`, the result is `[.., Z, m, Y]`, which keeps the
order in which things were added.

## Sync

`PlaylistSync.merge` in `model/` is a JVM-testable function. It has no UI yet.

Input is the fetched upstream list, in upstream order, each entry carrying `key`, `occurrence`,
metadata and `available`.

1. **Match only.** Assign upstream copies to local tracks before changing anything. Per key,
   local tracks take copies first, in their old occurrence order, then tombstones take the next
   copies, and the rest are new. The upstream occurrence is written back to each matched track and
   tombstone, so duplicates stay aligned when one copy disappears upstream.
2. **Safety check.** If the fetch returned 0 entries, or fewer than half of the tracks currently
   `present` for this remote could be matched, abort with a suspicious result. Nothing is changed.
   A broken fetch must never mark a whole playlist `gone`. A `force` flag skips the check after the
   user confirms a real bulk change.
3. **Apply matches.** Set `status`, `lastSeenAt` and the `upstream` snapshot, and refresh `title`,
   `artist` and `durationSec` except fields in `edited` and except the duration of an overridden
   recording. `media` is left alone, so an overridden recording stays overridden.
4. **Skip tombstoned copies.** A copy assigned to a tombstone is not added back.
5. **Insert** remaining available entries as new `pending` tracks, walking upstream order: find
   the nearest preceding upstream entry that exists locally and insert after its group. If none,
   insert after the START group. Entries inserted earlier in the same pass count as existing, so a
   block of new tracks keeps its upstream order. Unavailable entries are never inserted; they only
   keep an existing matched track from going `gone`.
6. **Gone.** Local tracks of this remote that were not matched become `gone`, or are removed when
   `onRemoved` is `forget`. The removed ids are returned in `forgottenIds`, so the caller can move
   their audio to `forgotten/`.
7. **Tombstone cleanup.** Drop every tombstone that was not assigned an upstream copy in this pass.
8. **Local order is kept.** Upstream reordering is ignored by default.

`PlaylistSync.adoptUpstreamOrder` is a separate action. It emits the START group, then each
upstream track in upstream order followed by its group. Manual and gone tracks travel with their
anchors.

Unavailable entries (`[Private video]`, `[Deleted video]`, `[Unavailable video]`) are returned by
the resolver with `available = false` rather than dropped, otherwise sync would treat them as
removed.

## `<name>.m3u8`

Generated from `order` on every save, downloaded tracks only, in the same plain extended M3U as
before:

```
#EXTM3U
#PLAYLIST:Chill Mix
#EXTINF:213,Rick Astley - Never Gonna Give You Up
001 - Rick Astley - Never Gonna Give You Up.opus
```

Paths are relative, so the folder stays portable. Only downloaded tracks appear, because listing a
file that does not exist yet gives every player a broken entry.

On open, if the m3u8's hash differs from `playlist.m3uHash`, another app changed it. Opening does
not rewrite the m3u8. The loaded playlist records the difference in `externalM3uChange` and the
parsed paths in `externalM3uPaths`; a prompt can then adopt the m3u8 order by file name
(`adoptExternalOrder`) or overwrite it. Overwriting happens on the next save. If the m3u8 text
already equals `M3uCodec.write(playlist)`, it is treated as unchanged, so a failed save does not
look like an external edit.

## Folder reconciliation

Opening a playlist keeps the presence part of the old reconciler:

- `downloaded` with the file gone becomes `missing`.
- `missing` with the file back becomes `downloaded`.

Audio files that no track references are not adopted silently. `PlaylistReconciler.untrackedFiles`
returns them so a screen can offer to add them as `manual` tracks with `media.key = file`.

## Audio

Files are copied byte for byte with no re-encode. On API 29 and newer yt-dlp downloads the best
audio stream, usually Opus around 160 kbps in WebM, and the app remuxes it to Ogg Opus with
`MediaExtractor` and `MediaMuxer`. On older API levels it prefers an M4A/AAC stream instead.

After download, Yt2Local clears the standard tags, writes `TITLE` and `ARTIST`, and embeds cover
art. A `youtube:` media key is resolved through `i.ytimg.com`; any other key uses the upstream
snapshot thumbnail.

## Compatibility notes

- File names are sanitised for FAT32 and exFAT: `/ \ : * ? " < > |` and control characters become
  spaces, runs of whitespace collapse, names are capped at 120 characters and never end in a dot.
- The numeric prefix keeps a directory listing in playlist order for players that ignore the m3u8.
- `version` is checked on read. A file written by a newer build is refused rather than
  misinterpreted.
