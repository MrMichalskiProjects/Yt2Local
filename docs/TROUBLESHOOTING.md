# Troubleshooting

## Downloads suddenly fail for everything

Update yt-dlp first: **Settings → Update yt-dlp**. YouTube changes its internals often enough to
break whatever build shipped inside the APK, and the bundled copy ages from the day it is built.
This fixes the majority of sudden, total failures.

## "Sign in to confirm you're not a bot"

YouTube has flagged your IP or your request pattern. The app has no login, so the fixes are all
about looking less like a script:

1. **Raise the delay between requests** in Settings. This is the single most effective knob. Going
   from 1s to 4-5s costs time but gets long runs through.
2. **Lower parallel downloads** to 1 or 2.
3. **Turn off any VPN.** Datacentre IP ranges are flagged far more aggressively than residential
   or mobile ones.
4. **Wait.** The flag is usually temporary, on the order of hours.

Failed tracks stay in the playlist marked `failed`, so once things settle, **Download missing**
picks up exactly where it stopped. Nothing is lost and nothing is re-downloaded.

Note that PO tokens no longer reliably bypass this check, so there is no trick available short of
signing in, which is not implemented yet.

## A specific track fails, the rest work

Tap the track to see the reason. Common causes:

| Message | Meaning |
|---|---|
| `Video unavailable` | Deleted, region-blocked, or made private after the playlist was fetched. |
| `Sign in to confirm your age` | Age-restricted. Needs login, so it is unreachable today. |
| `Private video` | Same. Should have been filtered at fetch time, so this means it changed since. |

Age-restricted and private tracks will keep failing until login exists. Everything else is worth
retrying with **Download again**.

## The playlist fetched fewer tracks than YouTube shows

Private, deleted and blocked entries are filtered out at fetch time, and the count is reported on
the preview card before you save. YouTube also caps enumeration on very large playlists, and
auto-generated Mix or radio playlists (`RD...` ids) are dynamic and cannot be fully enumerated.

## Tracks show "File missing"

The audio file is gone from the folder while the playlist still expects it. Usually it was deleted
or moved outside the app, or the SD card was unmounted.

The state flips back to normal by itself if the file reappears. Otherwise use **Download missing**
to fetch it again.

## A playlist vanished from the library

The library screen drops entries it cannot reach. Two causes:

- **The folder was deleted or the storage unmounted.** Reinsert the card and use **Refresh**.
- **The folder permission was revoked**, which happens if the app's storage access was cleared in
  Android settings. Re-add the playlist by pointing the folder picker at the existing folder. The
  `.sources.json` inside is read back intact, download state and all, so nothing is re-downloaded.

This is the payoff of having no database: the folder is self-describing, so losing the app's index
costs only the list of locations.

## Reordering in another player did not stick

The app adopts an external reorder only when the `.m3u8` accounts for **exactly** the tracks it
believes are downloaded. If the file is stale or partial, the order is left alone rather than
guessed at.

The usual cause is the other player rewriting the m3u8 while a download was in flight, so the two
disagree about what exists. Reopen the playlist once downloads have finished and the reorder is
picked up.

Note that pending tracks are not in the m3u8 at all, by design: listing a file that does not exist
yet would show as a broken entry in every player. Their positions come from the JSON.

## Other music players show file names instead of track titles

Tracks downloaded before tagging was added, or downloaded as WebM fallback on older API levels,
may still have no embedded tags. Current Ogg and M4A downloads get `TITLE` and `ARTIST` written
during import. Metadata also lives in the `.sources.json` and in the m3u8's `#EXTINF` lines.

**Open the `.m3u8` rather than the folder** and players will show proper titles. Browsing the bare
directory falls back to file names, which is why they are `NNN - Artist - Title.ext`.

## Downloads stop when the screen turns off

The queue runs in a foreground service, so this should not happen. Check:

1. **Notification permission.** On Android 13+ the app asks on first launch. Denying it hides the
   progress notification; the service still runs, but you lose all visibility.
2. **Battery optimisation.** Some manufacturers, Xiaomi, Samsung and Huawei especially, kill
   foreground services aggressively. Exempt the app in the system battery settings.
3. **Android 15+** allows `dataSync` foreground services a cumulative 6 hours per 24, which a very
   large playlist can exhaust. The app stops cleanly when it hits the cap rather than being
   killed, and progress is already on disk. **Opening the app resets the allowance**, so reopening
   the playlist and choosing **Download missing** resumes immediately from where it stopped.

## First launch is slow or the first download hangs

The bundled Python runtime is unpacked on first launch, which takes a few seconds and happens in
the background. If a download is started immediately it waits for that to finish. This is once per
install, not once per launch.

## Build fails: "requires compileSdk 37"

An AndroidX dependency was bumped past what is installed. The versions in
`gradle/libs.versions.toml` are deliberately pinned to the newest releases that still compile
against API 36. Either keep them pinned or install SDK platform 37 and raise `compileSdk`.

## The release APK will not install

The `release` build type has no signing config, so it produces an unsigned APK. Add one, or use
the debug build.
