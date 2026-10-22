package MrMichalski.yt2local.engine;

import android.content.Context;
import android.content.SharedPreferences;

public final class Settings {

    private static final String PREFS = "yt2local";

    private static final String KEY_PARALLELISM = "parallelism";
    private static final String KEY_SLEEP_REQUESTS = "sleepRequests";

    public static final int MIN_PARALLELISM = 1;
    public static final int MAX_PARALLELISM = 8;
    public static final int DEFAULT_PARALLELISM = 3;

    public static final int MIN_SLEEP_REQUESTS = 0;
    public static final int MAX_SLEEP_REQUESTS = 10;
    public static final int DEFAULT_SLEEP_REQUESTS = 1;

    private Settings() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int parallelism(Context ctx) {
        int v = prefs(ctx).getInt(KEY_PARALLELISM, DEFAULT_PARALLELISM);
        return clamp(v, MIN_PARALLELISM, MAX_PARALLELISM);
    }

    public static void setParallelism(Context ctx, int value) {
        prefs(ctx).edit()
                .putInt(KEY_PARALLELISM, clamp(value, MIN_PARALLELISM, MAX_PARALLELISM))
                .apply();
    }

    public static int sleepRequests(Context ctx) {
        int v = prefs(ctx).getInt(KEY_SLEEP_REQUESTS, DEFAULT_SLEEP_REQUESTS);
        return clamp(v, MIN_SLEEP_REQUESTS, MAX_SLEEP_REQUESTS);
    }

    public static void setSleepRequests(Context ctx, int value) {
        prefs(ctx).edit()
                .putInt(KEY_SLEEP_REQUESTS, clamp(value, MIN_SLEEP_REQUESTS, MAX_SLEEP_REQUESTS))
                .apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
