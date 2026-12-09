package MrMichalski.yt2local.store;

import android.content.Context;

import org.json.JSONException;

import java.io.IOException;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.usecase.PlaylistWriter;

public final class StorePlaylistWriter implements PlaylistWriter {

    private final Context ctx;

    public StorePlaylistWriter(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    @Override
    public void save(Playlist playlist) throws IOException {
        try {
            PlaylistStore.save(ctx, playlist);
        } catch (JSONException e) {
            throw new IOException(e.getMessage(), e);
        }
    }
}
