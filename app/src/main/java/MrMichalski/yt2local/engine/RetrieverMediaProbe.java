package MrMichalski.yt2local.engine;

import android.media.MediaMetadataRetriever;

import java.io.File;

import MrMichalski.yt2local.usecase.MediaProbe;

public final class RetrieverMediaProbe implements MediaProbe {

    @Override
    public int durationSec(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return ms == null ? 0 : (int) Math.round(Long.parseLong(ms) / 1000.0);
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }
}
