package MrMichalski.yt2local.usecase;

import MrMichalski.yt2local.model.TrackFileState;

public final class SwapUndo {

    public final TrackFileState before;
    public final String trashedName;

    SwapUndo(TrackFileState before, String trashedName) {
        this.before = before;
        this.trashedName = trashedName;
    }
}
