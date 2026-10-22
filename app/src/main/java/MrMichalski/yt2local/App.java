package MrMichalski.yt2local;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;
import android.util.Log;

import com.google.android.material.color.DynamicColors;

import MrMichalski.yt2local.engine.Ytdlp;
import MrMichalski.yt2local.util.Async;

public class App extends Application {

    private static final String TAG = "App";

    public static final String CHANNEL_DOWNLOADS = "downloads";

    @Override
    public void onCreate() {
        super.onCreate();

        DynamicColors.applyToActivitiesIfAvailable(this);

        createNotificationChannel();

        Async.io(() -> {
            try {
                Ytdlp.ensureInit(this);
            } catch (Exception e) {
                Log.e(TAG, "yt-dlp failed to initialise", e);
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.channel_downloads),
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }
}
