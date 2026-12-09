package MrMichalski.yt2local.usecase;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.model.UpstreamSnapshot;

final class Fixtures {

    static final String OLD_FILE = "001 - Band - Song.m4a";
    static final String KEY = "youtube:abc";
    static final String URL = "https://www.youtube.com/watch?v=abc";

    private Fixtures() {
    }

    static Track downloadedRemoteTrack() {
        Track t = new Track();
        t.id = "t1";
        t.title = "Song";
        t.artist = "Band";
        t.durationSec = 100;
        t.origin = Origin.remote("r1", KEY, 1, Origin.STATUS_PRESENT, "then",
                new UpstreamSnapshot("Song", "Band", 100, URL, null));
        t.media = new Media(KEY, URL, null);
        t.file = OLD_FILE;
        t.bytes = 3;
        t.format = "140";
        t.downloadedAt = "then";
        t.state = TrackState.DOWNLOADED;
        return t;
    }

    static Playlist playlistWith(Track... tracks) {
        Playlist p = new Playlist();
        p.title = "P";
        p.slug = "p";
        p.folderUri = "content://folder";
        for (Track t : tracks) p.tracks.add(t);
        return p;
    }
}
