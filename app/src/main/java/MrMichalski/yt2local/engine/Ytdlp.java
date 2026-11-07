package MrMichalski.yt2local.engine;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLException;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Unit;
import kotlin.jvm.functions.Function3;

public final class Ytdlp {

    private static final String TAG = "Ytdlp";

    private static final Pattern FORMAT_LINE =
            Pattern.compile("Downloading \\d+ format\\(s\\):\\s*(\\S+)");

    private static volatile boolean initialized;

    private Ytdlp() {
    }

    public interface ProgressListener {
        void onProgress(float percent, long etaSeconds, String line);
    }

    public static final class Downloaded {
        public final File file;
        @Nullable public final String formatId;

        Downloaded(File file, @Nullable String formatId) {
            this.file = file;
            this.formatId = formatId;
        }
    }

    public static synchronized void ensureInit(Context ctx) throws YoutubeDLException {
        if (initialized) {
            return;
        }
        YoutubeDL.INSTANCE.init(ctx.getApplicationContext());
        initialized = true;
        Log.i(TAG, "yt-dlp ready, version " + version(ctx));
    }

    public static boolean isInitialized() {
        return initialized;
    }

    @Nullable
    public static String version(Context ctx) {
        try {
            return YoutubeDL.INSTANCE.version(ctx.getApplicationContext());
        } catch (Exception e) {
            return null;
        }
    }

    public static String update(Context ctx) throws YoutubeDLException {
        YoutubeDL.UpdateStatus status = YoutubeDL.INSTANCE.updateYoutubeDL(
                ctx.getApplicationContext(), YoutubeDL.UpdateChannel.STABLE.INSTANCE);
        return status == null ? "unknown" : status.name();
    }

    static YoutubeDLResponse run(YoutubeDLRequest request, @Nullable String processId)
            throws YoutubeDLException, InterruptedException, YoutubeDL.CanceledException {
        return YoutubeDL.INSTANCE.execute(request, processId, false, null);
    }

    public static Downloaded download(String url, File targetDir, String processId,
                                      int sleepRequestsSec, @Nullable ProgressListener listener)
            throws YoutubeDLException, InterruptedException, YoutubeDL.CanceledException {

        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw new YoutubeDLException("cannot create " + targetDir);
        }

        YoutubeDLRequest request = new YoutubeDLRequest(url);
        String format = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? "bestaudio/best"
                : "bestaudio[ext=m4a]/bestaudio/best";
        request.addOption("-f", format);
        request.addOption("--no-playlist");
        request.addOption("-o", new File(targetDir, "audio.%(ext)s").getAbsolutePath());
        request.addOption("--newline");
        request.addOption("--no-part");
        request.addOption("--no-mtime");
        request.addOption("--retries", 3);
        request.addOption("--no-warnings");
        if (sleepRequestsSec > 0) {
            request.addOption("--sleep-requests", sleepRequestsSec);
        }

        Function3<Float, Long, String, Unit> callback = listener == null ? null
                : (progress, eta, line) -> {
                    listener.onProgress(progress, eta, line);
                    return Unit.INSTANCE;
                };

        YoutubeDLResponse response =
                YoutubeDL.INSTANCE.execute(request, processId, false, callback);

        File produced = soleFileIn(targetDir);
        if (produced == null) {
            throw new YoutubeDLException("yt-dlp reported success but produced no file\n"
                    + response.getErr());
        }
        return new Downloaded(produced, formatIdFrom(response.getOut()));
    }

    public static void cancel(String processId) {
        try {
            YoutubeDL.INSTANCE.destroyProcessById(processId);
        } catch (Exception e) {
            Log.w(TAG, "could not cancel " + processId, e);
        }
    }

    @Nullable
    private static File soleFileIn(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        File best = null;
        for (File f : files) {
            if (!f.isFile() || f.length() == 0) continue;
            if (best == null || f.length() > best.length()) best = f;
        }
        return best;
    }

    @Nullable
    private static String formatIdFrom(String stdout) {
        if (stdout == null) return null;
        Matcher m = FORMAT_LINE.matcher(stdout);
        return m.find() ? m.group(1) : null;
    }
}
