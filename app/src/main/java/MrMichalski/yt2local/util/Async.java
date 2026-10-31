package MrMichalski.yt2local.util;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Async {

    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "io");
        t.setDaemon(true);
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Async() {
    }

    public static final class Result<T> {
        @Nullable public final T value;
        @Nullable public final Exception error;

        private Result(@Nullable T value, @Nullable Exception error) {
            this.value = value;
            this.error = error;
        }

        public boolean ok() {
            return error == null;
        }

        public String message() {
            if (error == null) return "";
            String m = error.getMessage();
            return m == null || m.trim().isEmpty() ? error.getClass().getSimpleName() : m.trim();
        }
    }

    public interface Then<T> {
        void accept(Result<T> result);
    }

    public static void io(Runnable work) {
        IO.execute(work);
    }

    public static void main(Runnable work) {
        MAIN.post(work);
    }

    public static <T> void io(Callable<T> work, Then<T> then) {
        IO.execute(() -> {
            Result<T> result;
            try {
                result = new Result<>(work.call(), null);
            } catch (Exception e) {
                result = new Result<>(null, e);
            } catch (LinkageError e) {
                result = new Result<>(null, new RuntimeException(e));
            }
            Result<T> delivered = result;
            MAIN.post(() -> then.accept(delivered));
        });
    }
}
