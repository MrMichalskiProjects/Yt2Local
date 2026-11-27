package MrMichalski.yt2local.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ItemTrackBinding;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

class TrackAdapter extends RecyclerView.Adapter<TrackAdapter.VH> {

    interface Callbacks {
        void onTrackClicked(Track track);

        void onReorderCommitted();
    }

    private final List<Track> tracks;
    private final String folderUri;
    private final Callbacks callbacks;
    private final Map<String, Float> progress = new HashMap<>();
    private final int thumbSizePx;

    private ItemTouchHelper touchHelper;

    TrackAdapter(Context ctx, List<Track> tracks, String folderUri, Callbacks callbacks) {
        this.tracks = tracks;
        this.folderUri = folderUri;
        this.callbacks = callbacks;
        this.thumbSizePx = ctx.getResources().getDimensionPixelSize(R.dimen.track_cover_size);
        setHasStableIds(true);
    }

    int thumbSizePx() {
        return thumbSizePx;
    }

    void setTouchHelper(ItemTouchHelper helper) {
        this.touchHelper = helper;
    }

    @Override
    public long getItemId(int position) {
        return tracks.get(position).videoId.hashCode();
    }

    void setProgress(String videoId, float percent) {
        progress.put(videoId, percent);
        int index = indexOf(videoId);
        if (index >= 0) notifyItemChanged(index, "progress");
    }

    void clearProgress(String videoId) {
        progress.remove(videoId);
        int index = indexOf(videoId);
        if (index >= 0) notifyItemChanged(index);
    }

    void notifyTrackChanged(String videoId) {
        int index = indexOf(videoId);
        if (index >= 0) notifyItemChanged(index);
    }

    void notifyTrackRemoved(int position) {
        if (position >= 0 && position <= tracks.size()) notifyItemRemoved(position);
    }

    private int indexOf(String videoId) {
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).videoId.equals(videoId)) return i;
        }
        return -1;
    }

    void onItemMoved(int from, int to) {
        if (from < to) {
            for (int i = from; i < to; i++) {
                Collections.swap(tracks, i, i + 1);
            }
        } else {
            for (int i = from; i > to; i--) {
                Collections.swap(tracks, i, i - 1);
            }
        }
        notifyItemMoved(from, to);
    }

    void commitReorder() {
        callbacks.onReorderCommitted();
        notifyDataSetChanged();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemTrackBinding binding;

        VH(ItemTrackBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemTrackBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Track t = tracks.get(position);
        ItemTrackBinding b = holder.binding;

        b.title.setText(t.title);
        b.subtitle.setText(subtitleFor(t));
        b.index.setText(String.format(Locale.US, "%03d", position + 1));

        if (t.file == null || t.state == TrackState.MISSING) {
            CoverArtLoader.detach(b.cover);
            b.cover.setImageResource(R.drawable.ic_track_placeholder);
        } else {
            CoverArtLoader.loadThumbnail(b.cover, folderUri, t.file, t.downloadedAt, thumbSizePx);
        }

        bindState(holder, t);

        holder.itemView.setOnClickListener(v -> callbacks.onTrackClicked(t));
        b.handle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && touchHelper != null) {
                touchHelper.startDrag(holder);
            }
            return false;
        });
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        CoverArtLoader.detach(holder.binding.cover);
        super.onViewRecycled(holder);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains("progress")) {
            bindState(holder, tracks.get(position));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    private void bindState(VH holder, Track t) {
        ItemTrackBinding b = holder.binding;
        android.content.Context ctx = holder.itemView.getContext();
        Float pct = progress.get(t.videoId);

        int accent = MaterialColors.getColor(b.status, androidx.appcompat.R.attr.colorPrimary);
        int error = MaterialColors.getColor(b.status, androidx.appcompat.R.attr.colorError);
        int muted = MaterialColors.getColor(
                b.status, com.google.android.material.R.attr.colorOnSurfaceVariant);

        switch (t.state) {
            case DOWNLOADING:
                b.progress.setVisibility(View.VISIBLE);
                if (pct == null || pct <= 0f) {
                    b.progress.setIndeterminate(true);
                } else {
                    b.progress.setIndeterminate(false);
                    b.progress.setProgress(Math.round(pct));
                }
                b.status.setVisibility(View.VISIBLE);
                b.status.setText(R.string.track_downloading);
                b.status.setTextColor(accent);
                break;

            case FAILED:
                b.progress.setVisibility(View.GONE);
                b.status.setVisibility(View.VISIBLE);
                b.status.setText(ctx.getString(R.string.track_failed,
                        t.error == null ? "" : t.error));
                b.status.setTextColor(error);
                break;

            case MISSING:
                b.progress.setVisibility(View.GONE);
                b.status.setVisibility(View.VISIBLE);
                b.status.setText(R.string.track_missing);
                b.status.setTextColor(error);
                break;

            case PENDING:
                b.progress.setVisibility(View.GONE);
                b.status.setVisibility(View.VISIBLE);
                b.status.setText(R.string.track_pending);
                b.status.setTextColor(muted);
                break;

            case DOWNLOADED:
            default:
                b.progress.setVisibility(View.GONE);
                b.status.setVisibility(View.GONE);
                break;
        }
    }

    private static String subtitleFor(Track t) {
        StringBuilder sb = new StringBuilder();
        if (t.artist != null && !t.artist.isEmpty()) {
            sb.append(t.artist);
        }
        if (t.durationSec > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(String.format(Locale.US, "%d:%02d", t.durationSec / 60, t.durationSec % 60));
        }
        return sb.toString();
    }

    @Override
    public int getItemCount() {
        return tracks.size();
    }
}
