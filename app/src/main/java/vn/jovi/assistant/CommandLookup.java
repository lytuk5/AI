package vn.jovi.assistant;

import android.content.Context;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

/** Only the current request may deliver a result to the UI. Session state stays on the main thread. */
final class CommandLookup {
    private static final java.util.concurrent.ExecutorService WORKERS = Executors.newFixedThreadPool(2);
    static final long TIMEOUT = 9000;
    private CancellationSignal current;
    private Runnable timeout;

    boolean active() { return current != null; }

    static boolean valid(boolean same, long elapsed, boolean unlocked) {
        return same && elapsed >= 0 && elapsed < TIMEOUT && unlocked;
    }

    void cancel() {
        var previous = current;
        current = null;
        if (timeout != null) new Handler(Looper.getMainLooper()).removeCallbacks(timeout);
        timeout = null;
        if (previous != null) previous.cancel();
    }

    <T> void start(Context context, Function<CancellationSignal,T> query, Consumer<T> deliver,
                   Consumer<String> feedback) {
        cancel();
        var signal = new CancellationSignal();
        current = signal;
        var main = new Handler(Looper.getMainLooper());
        var start = SystemClock.elapsedRealtime();
        timeout = () -> {
            if (current != signal) return;
            cancel();
            if (WakeService.canHearCommand(context)) feedback.accept(context.getString(R.string.lookup_failed));
        };
        main.postDelayed(timeout, TIMEOUT);
        WORKERS.execute(() -> {
            if (signal.isCanceled()) return;
            T value;
            try {
                value = query.apply(signal);
            } catch (RuntimeException error) {
                value = null;
            }
            final T result = value;
            main.post(() -> {
                if (current != signal) return;
                main.removeCallbacks(timeout);
                timeout = null;
                current = null;
                boolean unlocked = WakeService.canHearCommand(context);
                if (valid(!signal.isCanceled(), SystemClock.elapsedRealtime() - start, unlocked) && result != null) {
                    deliver.accept(result);
                } else if (unlocked) feedback.accept(context.getString(R.string.lookup_failed));
            });
        });
    }
}
