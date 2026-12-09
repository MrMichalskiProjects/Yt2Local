package MrMichalski.yt2local.ui.track;

import java.util.Arrays;
import java.util.List;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.engine.AudioTags;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

final class TrackActions {

    private TrackActions() {
    }

    static List<TrackAction> all() {
        return Arrays.asList(
                new EditAction(),
                new DownloadAction(),
                new CancelDownloadAction(),
                new SwapRecordingAction(),
                new SwapCoverArtAction(),
                new RemoveAction());
    }

    private static boolean downloading(Track track) {
        return track.state == TrackState.DOWNLOADING;
    }

    static final class EditAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_edit;
        }

        @Override
        public boolean isVisible(Track track) {
            return true;
        }

        @Override
        public int title(Track track) {
            return R.string.edit_track;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.edit(track);
        }
    }

    static final class DownloadAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_download;
        }

        @Override
        public boolean isVisible(Track track) {
            return !downloading(track) && track.canDownload();
        }

        @Override
        public int title(Track track) {
            if (track.needsOriginal()) return R.string.redownload_original;
            return track.isDownloaded() ? R.string.redownload : R.string.download;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.download(track);
        }
    }

    static final class CancelDownloadAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_cancel_download;
        }

        @Override
        public boolean isVisible(Track track) {
            return downloading(track);
        }

        @Override
        public int title(Track track) {
            return R.string.cancel_download;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.cancelDownload(track);
        }
    }

    static final class SwapRecordingAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_swap_recording;
        }

        @Override
        public boolean isVisible(Track track) {
            return !downloading(track);
        }

        @Override
        public int title(Track track) {
            return track.isDownloaded() ? R.string.swap_recording : R.string.insert_recording;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.swapRecording(track);
        }
    }

    static final class SwapCoverArtAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_swap_cover_art;
        }

        @Override
        public boolean isVisible(Track track) {
            return track.isDownloaded() && AudioTags.supportsFile(track.file);
        }

        @Override
        public int title(Track track) {
            return R.string.swap_cover_art;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.swapCoverArt(track);
        }
    }

    static final class RemoveAction implements TrackAction {
        @Override
        public int menuId() {
            return R.id.action_remove_track;
        }

        @Override
        public boolean isVisible(Track track) {
            return !downloading(track);
        }

        @Override
        public int title(Track track) {
            return R.string.action_remove_track;
        }

        @Override
        public void run(TrackScreen screen, Track track) {
            screen.remove(track);
        }
    }
}
