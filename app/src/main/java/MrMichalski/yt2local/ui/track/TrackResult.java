package MrMichalski.yt2local.ui.track;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public final class TrackResult
        extends ActivityResultContract<TrackResult.Request, TrackResult.Outcome> {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_TRACK_ID = "trackId";
    private static final String EXTRA_CHANGED_IDS = "changedIds";
    private static final String EXTRA_REMOVED = "removed";
    private static final String EXTRA_REMOVED_POSITION = "removedPosition";

    public static final class Request {
        public final String folderUri;
        public final String trackId;

        public Request(String folderUri, String trackId) {
            this.folderUri = folderUri;
            this.trackId = trackId;
        }
    }

    public static final class Outcome {
        static final Outcome NONE = new Outcome(Collections.emptyList(), false, -1);

        public final List<String> changedIds;
        public final boolean removed;
        public final int removedPosition;

        Outcome(Collection<String> changedIds, boolean removed, int removedPosition) {
            this.changedIds = Collections.unmodifiableList(new ArrayList<>(changedIds));
            this.removed = removed;
            this.removedPosition = removedPosition;
        }
    }

    @NonNull
    @Override
    public Intent createIntent(@NonNull Context ctx, Request request) {
        return new Intent(ctx, TrackActivity.class)
                .putExtra(EXTRA_FOLDER, request.folderUri)
                .putExtra(EXTRA_TRACK_ID, request.trackId);
    }

    @Override
    public Outcome parseResult(int resultCode, @Nullable Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) return Outcome.NONE;
        String[] ids = data.getStringArrayExtra(EXTRA_CHANGED_IDS);
        return new Outcome(ids == null ? Collections.emptyList() : Arrays.asList(ids),
                data.getBooleanExtra(EXTRA_REMOVED, false),
                data.getIntExtra(EXTRA_REMOVED_POSITION, -1));
    }

    static Request requestOf(Intent intent) {
        return new Request(intent.getStringExtra(EXTRA_FOLDER),
                intent.getStringExtra(EXTRA_TRACK_ID));
    }

    static Intent toIntent(Outcome outcome) {
        return new Intent()
                .putExtra(EXTRA_CHANGED_IDS, outcome.changedIds.toArray(new String[0]))
                .putExtra(EXTRA_REMOVED, outcome.removed)
                .putExtra(EXTRA_REMOVED_POSITION, outcome.removedPosition);
    }
}
