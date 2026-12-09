# Refactor plan: `TrackActivity`

Based on `master` (`dac5904`).

## Why this class

`ui/TrackActivity.java` is 1391 lines with 66 methods. The next largest class,
`DownloadManager`, is 434. It imports from every layer (`model`, `store`, `engine`, `util`) plus
`java.net`, `android.media`, `android.provider` and `android.webkit`. The screen, the file system
work and the domain rules all live in one class, so none of it is testable on the JVM.

Smells, with line numbers in the current file:

- `if (isFinishing() || isDestroyed()) return;` 9 times, `binding.loading.setVisibility` 13
  times, `synchronized (p)` 12 times.
- Dead code: `fitSize` (496-501) is unused. `fitCoverCard` calls `CoverArtLoader.fitSize`.
- Copy-paste pairs:
  - `showSwapChooser` / `showSwapCoverArtChooser` (676-715)
  - `showSwapUrlDialog` / `showCoverArtUrlDialog` (717-735, 895-913)
  - `forget` / `deleteTrack` (1248-1276, 1337-1365)
  - `readAll` (842) is a copy of `YoutubeCoverArt.readAll`, and `copyToFile` (1198) is the same
    loop again.
  - The trash block in `swapFromFile` (1001-1017) repeats `PlaylistStore.forgetAudio` with a
    different folder name.
  - "Copy to a temp name, delete the old file, rename" appears 3 times: `writeArtwork` (816-831),
    `swapFromFile` (1021-1031) and `revertSwap` (1125-1145).
- Track state changes are written by hand in 4 places: `download` 652, `swapFromUrl` 921,
  `swapFromFile` 1033-1039 and `revertSwap` 1148-1154. `SwapResult` copies 7 `Track` fields one by
  one, and `revertSwap` writes them back one by one.

## Bugs that the refactor fixes along the way

1. **UI freeze during a cover swap.** `writeArtwork` holds `synchronized (p)` (808-839) while it
   copies the whole audio file out of SAF, tags it and copies it back. `moveTrack` (240) and
   `prefetchNeighbors` (508, 519) take the same lock on the main thread, so a swipe during a cover
   swap blocks the UI until the copy is done. `revertSwap` (1121) and the trash part of
   `swapFromFile` (983) also do SAF copies under the lock.
2. **Delete can fail silently.** `deleteTrack` ignores the `boolean` from
   `PlaylistStore.deleteAudio` (1348). If the SAF delete fails, the track is still removed from the
   playlist, "Deleted" is shown, and the file stays in the folder. `forget` throws in the same
   situation.
3. **Results are lost on rotation.** Every async callback returns early if the Activity is
   destroyed. If you rotate during `swapFromFile`, the swap finishes but the undo dialog never
   appears, so the swap can't be reverted. If you rotate during `saveEdits`, `markChanged` is never
   called and `PlaylistActivity` never refreshes the row. `pendingSwapResult` is also not saved in
   `onSaveInstanceState`.

## SOLID, applied

### S - Single Responsibility

Today the class has 12 separate reasons to change:

| Responsibility | Lines | New home |
|---|---|---|
| Result protocol for `PlaylistActivity` | 63-72, 181-202 | `TrackResult` (an `ActivityResultContract`) |
| Swipe gesture and slide animation | 131-150, 235-280 | `SwipeNavigator` |
| Status text, colour and progress | 312-365 | `TrackStatusBinder` |
| Cover load, cache, prefetch and card sizing | 367-532 | `CoverArtPresenter` |
| Menu visibility and dispatch | 534-590 | `TrackMenu` + `TrackAction` |
| Edit name and author | 592-644 | `EditTrack` use case |
| Download and cancel | 646-674 | `DownloadTrack` use case |
| Cover art swap (HTTP, file, tagging, SAF) | 717-893 | `SwapCoverArt` use case |
| Recording swap from URL or file | 915-1064 | `SwapRecording` use case |
| Swap undo: keep, delete, revert | 1066-1196 | `RevertSwap` use case |
| Remove: forget or delete | 1248-1365 | `RemoveTrack` use case |
| Content and media helpers | 1198-1246 | `util/Streams`, `PickedFile`, `MediaProbe` |

Every dialog moves to `TrackDialogs`. `TrackActivity` then only wires these pieces together and
observes a `TrackViewModel`.

### O - Open/Closed

- **Menu.** Adding an action today means editing `onPrepareOptionsMenu`, `onMenu` and adding new
  methods. Make each action an object and let the menu loop over a list:

```java
interface TrackAction {
    int menuId();
    boolean isVisible(Track t);
    @StringRes int title(Track t);
    void run(TrackScreen screen, Track t);
}

final class TrackMenu {
    private final List<TrackAction> actions;

    void prepare(Menu menu, @Nullable Track t) {
        for (TrackAction a : actions) {
            MenuItem item = menu.findItem(a.menuId());
            item.setVisible(t != null && a.isVisible(t));
            if (t != null) item.setTitle(a.title(t));
        }
    }

    boolean dispatch(MenuItem item, TrackScreen screen, Track t) {
        for (TrackAction a : actions) {
            if (a.menuId() == item.getItemId()) {
                a.run(screen, t);
                return true;
            }
        }
        return false;
    }
}
```

- **Sources.** "From URL" and "From file" are hardcoded `if (which == 0)` branches, once for
  recordings and once for images. Put them behind `ImageSource` and `PickedFile`, so a new source
  (clipboard, upstream thumbnail) is a new class and the swap code stays unchanged.
- **Status.** Replace the `switch` in `bindState` with a small `TrackState -> StatusStyle` table
  (text, colour attribute, progress visible). A new state then means adding one table entry.

### L - Liskov Substitution

The new abstractions only help if every implementation keeps the same contract.

- **`AudioDisposal`** merges `forget` and `deleteTrack` into one `RemoveTrack` use case:

```java
interface AudioDisposal {
    /** Afterwards the track's file is no longer in the playlist folder. Throws if not. */
    void dispose(Playlist p, Track t) throws IOException;
}

final class ForgetDisposal implements AudioDisposal { ... }   // moves into forgotten/
final class DeleteDisposal implements AudioDisposal { ... }   // must throw on failure
```

  With today's `deleteAudio`, `DeleteDisposal` would break the contract: forget fails with an
  error, delete fails silently and loses the track entry. Swapping one for the other would change
  what `RemoveTrack` does, which is bug 2. `DeleteDisposal` has to throw.
- **`ImageSource`** (`UriImageSource`, `UrlImageSource`) returns non-empty bytes and an `image/*`
  MIME type, or throws `IOException`. Neither may return `null` or a non-image MIME type. Both
  already use the same fallback (`imageMime` from the name), so keep that logic in one shared
  place.
- **Test fakes** (`FakeAudioFolder` and the others below) follow the same rules: a missing file
  throws the same way the SAF version does. Otherwise tests pass against behaviour the real app
  doesn't have.

### I - Interface Segregation

`DownloadManager.Listener` forces 3 methods on everyone:

- `TrackActivity.onQueueChanged` is empty (1388).
- `MainActivity.onTrackProgress` is empty.
- `DownloadService.onTrackProgress` and `onTrackFinished` are both empty.

Split it:

```java
public interface TrackListener {
    void onTrackProgress(String folderUri, String videoId, float percent, long etaSeconds);
    void onTrackFinished(String folderUri, String videoId, TrackState state, @Nullable String error);
}

public interface QueueListener {
    void onQueueChanged(int remaining, int active);
}
```

`TrackActivity` (later `TrackViewModel`) registers only a `TrackListener`, and only for its own
folder and track id, which removes the filtering at 1369 and 1377.

The same rule applies to the new interfaces. A use case should depend only on the methods it
calls. For example, `EditTrack` needs `PlaylistWriter.save` and nothing from `AudioFolder`.

### D - Dependency Inversion

Use cases depend on small interfaces, not on static singletons (`DownloadManager.get`,
`DownloadService.start`, `PlaylistStore`, `Saf`, `AudioTags`, `CoverArtCache`, `HttpURLConnection`,
`MediaMetadataRetriever`). The interfaces use file names, not `android.net.Uri`, so the use cases
compile and run on the plain JVM. `Uri` is a stub in `android.jar`.

```java
public interface AudioFolder {
    void copyOut(String name, File target) throws IOException;
    String importAs(File source, String desiredName) throws IOException;  // returns the actual name
    String moveToSubfolder(String name, String subfolder) throws IOException;
    String restoreFromSubfolder(String subfolder, String name, String desiredName) throws IOException;
    String replace(String name, File content) throws IOException;         // temp copy, delete, rename
    void delete(String name) throws IOException;
}

public interface PlaylistWriter { void save(Playlist p) throws IOException; }
public interface TagWriter      { boolean supports(String ext); void write(File f, String title, @Nullable String artist) throws IOException; void writeArtwork(File f, byte[] image, String mime) throws IOException; }
public interface DownloadQueue  { void enqueue(Playlist p, Track t); void cancel(Playlist p, Track t); }
public interface MediaProbe     { int durationSec(String name); }
```

Example use case:

```java
public final class SwapCoverArt {
    private final AudioFolder folder;
    private final TagWriter tags;
    private final PlaylistWriter writer;
    private final File scratchDir;

    public SwapCoverArt(AudioFolder folder, TagWriter tags, PlaylistWriter writer, File scratchDir) {
        this.folder = folder;
        this.tags = tags;
        this.writer = writer;
        this.scratchDir = scratchDir;
    }

    public void swap(Playlist p, Track t, ImageSource source) throws IOException {
        Image image = source.load();
        String file;
        synchronized (p) { file = t.file; }
        if (file == null) throw new IOException("not downloaded");

        File tagged = File.createTempFile("art-", "." + FileNames.extensionOf(file, "m4a"), scratchDir);
        try {
            folder.copyOut(file, tagged);                          // no lock held
            tags.writeArtwork(tagged, image.bytes, image.mime);
            String finalName = folder.replace(file, tagged);
            synchronized (p) {                                     // lock only for the fields
                t.file = finalName;
                t.bytes = tagged.length();
            }
            writer.save(p);
        } finally {
            tagged.delete();
        }
    }
}
```

`SafAudioFolder`, `StorePlaylistWriter`, `JaudiotaggerTagWriter`, `ManagerDownloadQueue` and
`RetrieverMediaProbe` are the Android implementations. One `TrackDependencies` factory builds them
by hand, no DI library. Tests pass in fakes.

## Model changes

`Track` stays Android-free and gets the transitions that are scattered through the Activity:

```java
public void markPending() { state = TrackState.PENDING; error = null; }

public void rename(String title, @Nullable String artist) { ... }   // "Untitled" / null rules move here

public FileState fileState() { return new FileState(file, bytes, format, durationSec, downloadedAt, state, error); }
public void restore(FileState s) { ... }

public void attachFile(String file, long bytes, int durationSec, String now) { ... }  // swap from file
```

`SwapResult` becomes `FileState` plus the name of the trashed file, not a `Uri`.

## Target layout

```
ui/track/
  TrackActivity        wiring, observes the ViewModel          ~180
  TrackViewModel       playlist, track, progress, busy, events  ~200
  TrackDialogs         chooser, URL input, edit, remove, undo   ~180
  TrackMenu            + one small class per TrackAction        ~60 + 6 x ~25
  CoverArtPresenter    load, cache, prefetch, card size         ~140
  SwipeNavigator       gesture + slide animation                ~70
  TrackStatusBinder    state table -> views                     ~50
  TrackResult          ActivityResultContract                   ~60
usecase/
  EditTrack, DownloadTrack, SwapRecording, RevertSwap, SwapCoverArt, RemoveTrack
  AudioFolder, PlaylistWriter, TagWriter, DownloadQueue, MediaProbe, ImageSource, PickedFile, AudioDisposal
store/   SafAudioFolder, StorePlaylistWriter
engine/  JaudiotaggerTagWriter, ManagerDownloadQueue, RetrieverMediaProbe, UrlImageSource
util/    Streams (readAll, copy)
```

## Steps

Each step builds, keeps the app working, and is one commit. Run
`./gradlew :app:testDebugUnitTest` after each.

1. **Cleanup, no behaviour change.** Delete `fitSize`. Add `util/Streams` and use it in
   `TrackActivity` and `YoutubeCoverArt`. Merge the two chooser dialogs into
   `chooseSource(title, onUrl, onFile)` and the two URL dialogs into `askForUrl(title, hint, onUrl)`.
2. **Model.** Add `markPending`, `rename`, `FileState`, `fileState()`, `restore()` and
   `attachFile()` to `Track`, with JVM tests. Replace the hand-written field changes.
3. **Store.** Generalise `forgetAudio` into `moveToSubfolder(name, folder)` and use it for
   `trash/`. Extract the temp-copy, delete, rename sequence into one method. Make delete throw on
   failure (bug 2).
4. **Use cases and interfaces (S, D, L).** Move the `Async.io` bodies into the six use cases. Keep
   SAF copies outside `synchronized (p)` (bug 1). Write JVM tests with fakes, especially for the
   swap failure paths: tagging fails, the trash move fails, the track is removed mid-swap.
5. **ViewModel.** `lifecycle-viewmodel` and `lifecycle-livedata` are already in
   `app/build.gradle.kts` but nothing uses them. Move `playlist`, `track`, `progressPercent`,
   `changedIds` and the pending swap result into `TrackViewModel`. Expose state as `LiveData` and
   one-shot events (snackbar, show the undo dialog, finish) as a single-consumption event. The 9
   `isFinishing` guards and `pendingSwap` go away (bug 3).
6. **UI split (S, O).** Extract `CoverArtPresenter`, `SwipeNavigator`, `TrackStatusBinder`,
   `TrackMenu` with the `TrackAction` classes, `TrackDialogs` and `TrackResult`. Switch
   `PlaylistActivity` to `TrackResult` instead of reading the `RESULT_*` extras by hand.
7. **Listener split (I).** Split `DownloadManager.Listener` into `TrackListener` and
   `QueueListener`, and remove the empty methods in `MainActivity` and `DownloadService`.
8. **Docs.** Update the `ui/` table in `docs/ARCHITECTURE.md`, add the `usecase/` package, and
   update `docs/TRACK_VIEW.md`.

## Relation to `docs/TECH_DEBT.md`

- **#1 Long critical sections and #2 Lock identity.** After step 4 the use cases are the only code
  on this screen that takes the playlist lock. Switching to `Playlist.locked(...)` and the
  encode/write split of `PlaylistStore.save` then touches those classes only.
- **#3 Error model.** The use cases are where `AppException` with a `Kind` would be thrown. The
  ViewModel maps `Kind` to string resources, which replaces `result.message()` in the UI.
