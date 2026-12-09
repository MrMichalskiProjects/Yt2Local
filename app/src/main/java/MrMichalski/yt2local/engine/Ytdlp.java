package MrMichalski.yt2local.engine;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.SourceKey;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLException;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import java.io.File;

import kotlin.Unit;
import kotlin.jvm.functions.Function3;

public final class Ytdlp {

    private static final String TAG = "Ytdlp";

    private static volatile boolean initialized;

    private Ytdlp() {
    }

    public interface ProgressListener {
        void onProgress(float percent, long etaSeconds, String line);
    }

    public static final class Downloaded {
        public final File file;
        @Nullable public final String formatId;
        @Nullable public final String sourceKey;

        Downloaded(File file, @Nullable String formatId, @Nullable String sourceKey) {
            this.file = file;
            this.formatId = formatId;
            this.sourceKey = sourceKey;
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
        request.addOption("--progress");
        request.addOption("--print",
                "after_move:YT2LOCAL %(extractor_key)s %(id)s %(format_id)s");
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
        return new Downloaded(produced, formatIdFrom(response.getOut()),
                sourceKeyFrom(response.getOut()));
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
        String[] parts = markerLine(stdout);
        if (parts == null || parts.length < 4) return null;
        return notMissing(parts[3]);
    }

    @Nullable
    static String sourceKeyFrom(@Nullable String stdout) {
        String[] parts = markerLine(stdout);
        if (parts == null || parts.length < 3) return null;

        String provider = notMissing(parts[1]);
        String id = notMissing(parts[2]);
        if (provider == null || id == null) return null;

        int colon = provider.indexOf(':');
        if (colon >= 0) provider = provider.substring(0, colon);
        provider = provider.trim().toLowerCase(java.util.Locale.US);
        if (provider.isEmpty()) return null;
        return SourceKey.build(provider, id);
    }

    @Nullable
    private static String[] markerLine(@Nullable String stdout) {
        if (stdout == null) return null;
        for (String rawLine : stdout.split("\r\n|\r|\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("YT2LOCAL ")) continue;
            return line.split("\\s+");
        }
        return null;
    }

    @Nullable
    private static String notMissing(@Nullable String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("NA")) return null;
        return trimmed;
    }
}
