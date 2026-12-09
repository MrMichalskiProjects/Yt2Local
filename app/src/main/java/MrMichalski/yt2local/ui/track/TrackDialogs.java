package MrMichalski.yt2local.ui.track;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.DialogEditTrackBinding;
import MrMichalski.yt2local.databinding.DialogSingleInputBinding;
import MrMichalski.yt2local.databinding.DialogSwapResultBinding;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.ui.Snackbars;

final class TrackDialogs {

    interface UndoChoice {
        void keep();

        void deletePermanently();

        void revert();

        void dismiss();
    }

    interface RemoveChoice {
        void forget();

        void delete();

        void remove();
    }

    private final Context ctx;
    private final LayoutInflater inflater;
    private final View root;

    TrackDialogs(Context ctx, View root) {
        this.ctx = ctx;
        this.inflater = LayoutInflater.from(ctx);
        this.root = root;
    }

    void chooseSource(@StringRes int title, Runnable fromUrl, Runnable fromFile) {
        String[] options = {
                ctx.getString(R.string.swap_from_url),
                ctx.getString(R.string.swap_from_file),
        };
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(title)
                .setItems(options, (d, which) -> (which == 0 ? fromUrl : fromFile).run())
                .show();
    }

    void askForUrl(@StringRes int title, @StringRes int hint, Consumer<String> onUrl) {
        DialogSingleInputBinding dialog = DialogSingleInputBinding.inflate(inflater);
        dialog.inputLayout.setHint(ctx.getString(hint));

        new MaterialAlertDialogBuilder(ctx)
                .setTitle(title)
                .setView(dialog.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> {
                    String url = textOf(dialog.input.getText());
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        Snackbars.show(root, ctx.getString(R.string.swap_url_invalid));
                        return;
                    }
                    onUrl.accept(url);
                })
                .show();
    }

    void edit(Track track, BiConsumer<String, String> onSave) {
        DialogEditTrackBinding dialog = DialogEditTrackBinding.inflate(inflater);
        dialog.name.setText(track.title);
        dialog.author.setText(track.artist == null ? "" : track.artist);
        dialog.swap.setOnClickListener(v -> {
            CharSequence name = dialog.name.getText();
            dialog.name.setText(dialog.author.getText());
            dialog.author.setText(name);
        });

        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.edit_track)
                .setView(dialog.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> onSave.accept(
                        textOf(dialog.name.getText()), textOf(dialog.author.getText())))
                .show();
    }

    AlertDialog swapResult(UndoChoice choice) {
        DialogSwapResultBinding dialog = DialogSwapResultBinding.inflate(inflater);
        AlertDialog alert = new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.swap_old_recording_title)
                .setView(dialog.getRoot())
                .create();

        dialog.moveToTrash.setOnClickListener(v -> {
            alert.dismiss();
            choice.keep();
        });
        dialog.deletePermanently.setOnClickListener(v -> {
            alert.dismiss();
            choice.deletePermanently();
        });
        dialog.revert.setOnClickListener(v -> {
            alert.dismiss();
            choice.revert();
        });
        alert.setOnCancelListener(d -> choice.dismiss());
        alert.show();
        return alert;
    }

    void remove(Track track, String forgottenPath, RemoveChoice choice) {
        if (!track.isDownloaded()) {
            new MaterialAlertDialogBuilder(ctx)
                    .setTitle(ctx.getString(R.string.remove_track_title, track.title))
                    .setMessage(R.string.remove_track_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.remove_track, (d, which) -> choice.remove())
                    .show();
            return;
        }

        showDestructive(new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.track_action_title, track.title))
                .setNeutralButton(R.string.forget_track,
                        (d, which) -> confirmForget(track, forgottenPath, choice))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_track,
                        (d, which) -> confirmDelete(track, choice))
                .create());
    }

    private void confirmForget(Track track, String forgottenPath, RemoveChoice choice) {
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.forget_track_title, track.title))
                .setMessage(ctx.getString(R.string.forget_track_message, forgottenPath))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.forget_track, (d, which) -> choice.forget())
                .show();
    }

    private void confirmDelete(Track track, RemoveChoice choice) {
        showDestructive(new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.delete_track_title, track.title))
                .setMessage(R.string.delete_track_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_track, (d, which) -> choice.delete())
                .create());
    }

    private void showDestructive(AlertDialog dialog) {
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(MaterialColors.getColor(root, androidx.appcompat.R.attr.colorError)));
        dialog.show();
    }

    private static String textOf(CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }
}
