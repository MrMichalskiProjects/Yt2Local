package MrMichalski.yt2local.ui.track;

import android.content.Context;

import java.util.Collections;

import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.ui.DownloadService;
import MrMichalski.yt2local.usecase.DownloadQueue;

final class ServiceDownloadQueue implements DownloadQueue {

    private final Context ctx;

    ServiceDownloadQueue(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    @Override
    public void enqueue(Playlist playlist, Track track) {
        DownloadManager.get(ctx).enqueue(playlist, Collections.singletonList(track));
        DownloadService.start(ctx);
    }

    @Override
    public void cancel(Playlist playlist, Track track) {
        DownloadManager.get(ctx).cancel(playlist, track);
    }
}
