package vn.jovi.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicReference;

/** One reviewed, in-memory plan. A Settings handoff never counts as confirmation of a change. */
final class SequenceReview {
    static final String EXTRA = "vn.jovi.assistant.REVIEW_SEQUENCE";
    private static final long TIMEOUT = 45_000L;
    private record Ticket(long issued, CommandSequence plan) {}
    private static final AtomicReference<Ticket> pending = new AtomicReference<>();

    static int open(Context context, CommandSequence plan) {
        if (!plan.startsInSettings() || !WakeService.canHearCommand(context)) return R.string.wake_unlock;
        // No transcript, pending approval or action is placed in an Intent or saved state.
        var ticket = new Ticket(SystemClock.elapsedRealtimeNanos(), plan);
        pending.set(ticket);
        Intent intent = new Intent(context, RoutineActivity.class).putExtra(EXTRA, ticket.issued());
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            new Handler(Looper.getMainLooper()).postDelayed(() -> pending.compareAndSet(ticket, null), TIMEOUT);
            return R.string.sequence_review_hint;
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException unavailable) {
            pending.compareAndSet(ticket, null);
            return R.string.routine_unavailable;
        }
    }

    private final Activity activity;
    private final TextView summary, status;
    private final Button confirm, cancel;
    private final CommandSession.Confirmation gate = new CommandSession.Confirmation();
    private final Runnable timeout = () -> stop(R.string.routine_expired);
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { stop(R.string.routine_expired); }
    };
    private boolean watching, resumed;
    private long expiresAt;
    private final Runnable enable = () -> enableButton();
    private final Handoff handoff = new Handoff();

    // The only permitted pause is the one caused by opening Bluetooth settings.
    static final class Handoff {
        private enum State { REVIEW, OPENING, AWAY, RETURNED, STOPPED }
        private State state = State.REVIEW;
        void opening() { if (state == State.REVIEW) state = State.OPENING; }
        void pause() { state = state == State.OPENING ? State.AWAY : State.STOPPED; }
        void resume() { if (state == State.AWAY) state = State.RETURNED; }
        boolean canApprove() { return state == State.REVIEW || state == State.RETURNED; }
        boolean stopped() { return state == State.STOPPED; }
        void stop() { state = State.STOPPED; }
    }

    SequenceReview(Activity activity) {
        this.activity = activity;
        summary = activity.findViewById(R.id.sequence_overview);
        status = activity.findViewById(R.id.routine_status);
        confirm = activity.findViewById(R.id.routine_review);
        cancel = activity.findViewById(R.id.routine_close);
        confirm.setFilterTouchesWhenObscured(true);
        cancel.setFilterTouchesWhenObscured(true);
        cancel.setOnClickListener(v -> {
            close();
            activity.finish();
        });
    }

    void start() {
        Ticket ticket = pending.get();
        if (ticket == null || activity.getIntent().getLongExtra(EXTRA, -1) != ticket.issued()
                || !pending.compareAndSet(ticket, null)
                || SystemClock.elapsedRealtimeNanos() - ticket.issued() >= TIMEOUT * 1_000_000L) {
            stop(R.string.routine_expired);
            return;
        }
        // ACTION_SCREEN_OFF is a protected system broadcast. Invalidate even while Settings is in front.
        activity.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        watching = true;
        CommandSequence plan = ticket.plan();
        plan.runReviewed(activity, gate, step -> step.local(activity), (index, review) -> {
            if (index == 1) handoff.opening();
            summary.setText(review.plan());
            String question = activity.getString(R.string.sequence_review_step, index + 1,
                    plan.steps().size(), review.label());
            status.setText(index == 0 ? question : review.prior() + "\n\n" + question);
            confirm.setText(index == 0 ? R.string.sequence_open_settings
                    : index == 1 ? R.string.sequence_checked : R.string.sequence_approve);
            confirm.setEnabled(false);
            confirm.setOnClickListener(v -> {
                if (!canProceed() || !resumed || !handoff.canApprove() || !activity.hasWindowFocus()) return;
                confirm.setEnabled(false);
                if (!gate.consume("confirm", SystemClock.elapsedRealtime())) stop(R.string.routine_expired);
            });
            confirm.removeCallbacks(timeout);
            expiresAt = SystemClock.elapsedRealtime() + TIMEOUT;
            confirm.postDelayed(timeout, TIMEOUT);
            if (resumed) scheduleEnable();
        }, this::finish);
    }

    private boolean canProceed() {
        if (!gate.pending() || handoff.stopped()) return false;
        if (SystemClock.elapsedRealtime() >= expiresAt) stop(R.string.routine_expired);
        else if (!WakeService.canHearCommand(activity)) stop(R.string.wake_unlock);
        return gate.pending();
    }

    private void scheduleEnable() {
        confirm.removeCallbacks(enable);
        if (handoff.canApprove() && canProceed()) confirm.postDelayed(enable, 500);
    }

    private void enableButton() {
        confirm.setEnabled(resumed && handoff.canApprove() && canProceed());
    }

    void resume() {
        resumed = true;
        handoff.resume();
        scheduleEnable();
    }

    void pause() {
        resumed = false;
        confirm.setEnabled(false);
        confirm.removeCallbacks(enable);
        handoff.pause();
        if (handoff.stopped() && gate.pending()) stop(R.string.routine_expired);
    }

    private void stop(int reason) { finish(activity.getString(reason)); }

    private void finish(String report) {
        close();
        status.setText(report);
        confirm.setVisibility(View.GONE);
        cancel.setText(R.string.routine_close);
    }

    void close() {
        handoff.stop();
        gate.clear();
        confirm.removeCallbacks(enable);
        confirm.removeCallbacks(timeout);
        confirm.setOnClickListener(null);
        if (watching) {
            activity.unregisterReceiver(screenOff);
            watching = false;
        }
    }
}
