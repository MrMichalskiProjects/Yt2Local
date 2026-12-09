package MrMichalski.yt2local.ui.track;

import android.content.Context;

import java.io.File;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.engine.AudioTagWriter;
import MrMichalski.yt2local.engine.RetrieverMediaProbe;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.store.SafAudioFolder;
import MrMichalski.yt2local.store.StorePlaylistWriter;
import MrMichalski.yt2local.usecase.AudioFolder;
import MrMichalski.yt2local.usecase.DeleteAudio;
import MrMichalski.yt2local.usecase.DownloadQueue;
import MrMichalski.yt2local.usecase.DownloadTrack;
import MrMichalski.yt2local.usecase.EditTrack;
import MrMichalski.yt2local.usecase.ForgetAudio;
import MrMichalski.yt2local.usecase.PlaylistWriter;
import MrMichalski.yt2local.usecase.RemoveTrack;
import MrMichalski.yt2local.usecase.RevertSwap;
import MrMichalski.yt2local.usecase.SwapCoverArt;
import MrMichalski.yt2local.usecase.SwapRecording;
import MrMichalski.yt2local.usecase.TagWriter;

final class TrackDependencies {

    final EditTrack editTrack;
    final DownloadTrack downloadTrack;
    final SwapRecording swapRecording;
    final RevertSwap revertSwap;
    final SwapCoverArt swapCoverArt;
    final RemoveTrack forgetTrack;
    final RemoveTrack deleteTrack;

    private TrackDependencies(Context ctx, Playlist playlist) {
        AudioFolder folder = new SafAudioFolder(ctx, playlist.folderUri);
        PlaylistWriter writer = new StorePlaylistWriter(ctx);
        TagWriter tags = new AudioTagWriter();
        DownloadQueue queue = new ServiceDownloadQueue(ctx);
        File cache = ctx.getCacheDir();

        editTrack = new EditTrack(writer, ctx.getString(R.string.track_untitled));
        downloadTrack = new DownloadTrack(queue);
        swapRecording = new SwapRecording(folder, tags, new RetrieverMediaProbe(), writer, queue,
                new File(cache, "swap"));
        revertSwap = new RevertSwap(folder, writer);
        swapCoverArt = new SwapCoverArt(folder, tags, writer, new File(cache, "artwork"));
        forgetTrack = new RemoveTrack(writer, new ForgetAudio(folder));
        deleteTrack = new RemoveTrack(writer, new DeleteAudio(folder));
    }

    static TrackDependencies create(Context ctx, Playlist playlist) {
        return new TrackDependencies(ctx.getApplicationContext(), playlist);
    }
}
