package MrMichalski.yt2local.ui;

import android.content.Context;
import android.net.Uri;

import org.json.JSONException;

import java.io.IOException;

import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.store.PlaylistStore;

public final class PlaylistSessions {

    private PlaylistSessions() {
    }

    public static Playlist loadOrAttach(Context ctx, String folderUri)
            throws IOException, JSONException {
        DownloadManager dm = DownloadManager.get(ctx);
        Playlist attached = dm.attached(folderUri);
        if (attached != null) return attached;
        Playlist loaded = PlaylistStore.load(ctx, Uri.parse(folderUri));
        return dm.attach(loaded);
    }
}
