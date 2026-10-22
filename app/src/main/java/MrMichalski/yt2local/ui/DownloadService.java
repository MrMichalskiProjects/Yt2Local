package MrMichalski.yt2local.ui;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import MrMichalski.yt2local.App;
import MrMichalski.yt2local.R;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.TrackState;

public class DownloadService extends Service implements DownloadManager.Listener {

    private static final int NOTIFICATION_ID = 1;
    private static final String ACTION_STOP = "MrMichalski.yt2local.STOP";

    private DownloadManager manager;

    public static void start(Context ctx) {
        ContextCompat.startForegroundService(ctx, new Intent(ctx, DownloadService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        manager = DownloadManager.get(this);
        manager.addListener(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            manager.cancelAll();
            stopSelf();
            return START_NOT_STICKY;
        }

        startForegroundCompat(buildNotification(manager.remaining(), manager.activeCount()));

        if (!manager.isBusy()) {
            stopSelf();
        }
        return START_STICKY;
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(int remaining, int active) {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent stopPending = PendingIntent.getService(this, 1,
                new Intent(this, DownloadService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int total = remaining + active;
        return new NotificationCompat.Builder(this, App.CHANNEL_DOWNLOADS)
                .setContentTitle(getString(R.string.notif_downloading))
                .setContentText(getString(R.string.notif_progress, active, remaining))
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(Math.max(total, 1), active, true)
                .addAction(0, getString(R.string.notif_stop), stopPending)
                .build();
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        manager.cancelAll();
        stopSelf();
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
        if (remaining + active == 0) {
            stopSelf();
            return;
        }
        android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification(remaining, active));
        }
    }

    @Override
    public void onTrackProgress(String folderUri, String videoId, float percent, long eta) {
    }

    @Override
    public void onTrackFinished(String folderUri, String videoId, TrackState state,
                                @Nullable String error) {
    }

    @Override
    public void onDestroy() {
        manager.removeListener(this);
        manager.flushNow();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
