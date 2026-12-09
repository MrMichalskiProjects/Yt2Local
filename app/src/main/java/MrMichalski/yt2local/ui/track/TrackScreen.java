package MrMichalski.yt2local.ui.track;

import MrMichalski.yt2local.model.Track;

interface TrackScreen {

    void edit(Track track);

    void download(Track track);

    void cancelDownload(Track track);

    void swapRecording(Track track);

    void swapCoverArt(Track track);

    void remove(Track track);
}
