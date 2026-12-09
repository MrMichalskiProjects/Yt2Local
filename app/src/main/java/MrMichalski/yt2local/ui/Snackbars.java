package MrMichalski.yt2local.ui;

import android.view.View;

import com.google.android.material.snackbar.Snackbar;

public final class Snackbars {

    private Snackbars() {
    }

    public static void show(View root, String message) {
        Snackbar bar = Snackbar.make(root, message, Snackbar.LENGTH_LONG);
        View text = bar.getView().findViewById(
                com.google.android.material.R.id.snackbar_text);
        if (text instanceof android.widget.TextView) {
            ((android.widget.TextView) text).setMaxLines(5);
        }
        bar.show();
    }
}
