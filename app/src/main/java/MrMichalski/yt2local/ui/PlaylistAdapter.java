package MrMichalski.yt2local.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ItemPlaylistBinding;
import MrMichalski.yt2local.store.LibraryRegistry;
import MrMichalski.yt2local.store.Saf;

import java.util.ArrayList;
import java.util.List;

class PlaylistAdapter extends RecyclerView.Adapter<PlaylistAdapter.VH> {

    interface OnClick {
        void onPlaylistClicked(LibraryRegistry.Entry entry);
    }

    private final List<LibraryRegistry.Entry> items = new ArrayList<>();
    private final OnClick onClick;

    PlaylistAdapter(OnClick onClick) {
        this.onClick = onClick;
        setHasStableIds(true);
    }

    void submit(List<LibraryRegistry.Entry> entries) {
        items.clear();
        items.addAll(entries);
        notifyDataSetChanged();
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).folderUri.hashCode();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemPlaylistBinding binding;

        VH(ItemPlaylistBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemPlaylistBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        LibraryRegistry.Entry e = items.get(position);
        holder.binding.title.setText(e.title);
        holder.binding.location.setText(Saf.describe(e.folder()));
        holder.binding.counts.setText(holder.itemView.getContext()
                .getString(R.string.playlist_progress, e.downloadedCount, e.trackCount));

        holder.binding.progress.setMax(Math.max(1, e.trackCount));
        holder.binding.progress.setProgress(e.downloadedCount);

        holder.itemView.setOnClickListener(v -> onClick.onPlaylistClicked(e));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }
}
