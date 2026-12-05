package MrMichalski.yt2local.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

class ReorderCallback extends ItemTouchHelper.SimpleCallback {

    interface Listener {
        void onReorderDragChanged(boolean dragging);
    }

    private final TrackAdapter adapter;
    private final Listener listener;
    private boolean moved;

    ReorderCallback(TrackAdapter adapter, Listener listener) {
        super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        this.adapter = adapter;
        this.listener = listener;
    }

    @Override
    public boolean isLongPressDragEnabled() {
        return false;
    }

    @Override
    public boolean onMove(@NonNull RecyclerView recyclerView,
                          @NonNull RecyclerView.ViewHolder viewHolder,
                          @NonNull RecyclerView.ViewHolder target) {
        int from = viewHolder.getBindingAdapterPosition();
        int to = target.getBindingAdapterPosition();
        if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
        adapter.onItemMoved(from, to);
        moved = true;
        return true;
    }

    @Override
    public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
    }

    @Override
    public void onSelectedChanged(@Nullable RecyclerView.ViewHolder holder, int actionState) {
        super.onSelectedChanged(holder, actionState);
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
            listener.onReorderDragChanged(true);
        } else if (actionState == ItemTouchHelper.ACTION_STATE_IDLE) {
            listener.onReorderDragChanged(false);
        }
    }

    @Override
    public void clearView(@NonNull RecyclerView recyclerView,
                          @NonNull RecyclerView.ViewHolder viewHolder) {
        super.clearView(recyclerView, viewHolder);
        if (moved) {
            moved = false;
            adapter.commitReorder();
        }
    }
}
