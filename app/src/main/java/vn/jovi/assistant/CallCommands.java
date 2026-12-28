package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static android.telephony.TelephonyManager.CALL_STATE_IDLE;
import static android.telephony.TelephonyManager.CALL_STATE_RINGING;

/** Run only after the common confirmation step. All callbacks are on the main thread. */
@SuppressWarnings("deprecation")
final class CallCommands {
    private static final int PHONE_PERMISSIONS = 221;
    private static final int FILTER_ROLE = 222;
    static final long RING_TIMEOUT = 25_000;
    private static Ringing ringing;

    static boolean handles(String phrase) { return CallInput.parse(phrase) != null; }

    private static boolean allowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean unlocked(Context context) {
        var lock = context.getSystemService(KeyguardManager.class);
        return PolicyConsent.accepted(context) && lock != null && !lock.isKeyguardLocked() && !lock.isDeviceLocked();
    }

    // Invalidate if ringing stops on the original SIM or if a second SIM becomes active.
    // TelecomManager exposes no call identifier to an ordinary non-dialer application.
    private static final class Ringing {
        final CallInput.Action action;
        final long deadline = SystemClock.elapsedRealtime() + RING_TIMEOUT;
        final Handler handler = new Handler(Looper.getMainLooper());
        Runnable invalidated;
        final Runnable timeout = this::invalidate;

        void invalidate() {
            if (ringing != this) return;
            cancelRinging();
            if (invalidated != null) invalidated.run();
        }
        final List<Watch> watches = new ArrayList<>();
        boolean observed;

        Ringing(CallInput.Action action) { this.action = action; }

        private final class Watch extends PhoneStateListener {
            final TelephonyManager sim;
            final int expected;

            Watch(TelephonyManager sim, int expected) {
                super(handler::post);
                this.sim = sim;
                this.expected = expected;
            }

            @Override public void onCallStateChanged(int state, String ignored) {
                if (ringing != Ringing.this) return;
                if (state != expected) invalidate();
                else if (state == CALL_STATE_RINGING) observed = true;
            }
        }

        // Permission is checked before preparing the prompt and again before dispatch.
        // A concurrent revocation throws SecurityException and cancels the command.
        @android.annotation.SuppressLint("MissingPermission")
        boolean start(Context context) {
            var phones = context.getApplicationContext().getSystemService(TelephonyManager.class);
            if (phones == null || !phones.isVoiceCapable() || phones.getCallState() != CALL_STATE_RINGING) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 31) {
                var subscriptions = context.getSystemService(SubscriptionManager.class);
                var active = subscriptions == null ? null : subscriptions.getActiveSubscriptionInfoList();
                if (active == null) return false;
                int count = 0;
                for (var sub : active) {
                    var sim = phones.createForSubscriptionId(sub.getSubscriptionId());
                    int state = sim.getCallStateForSubscription();
                    if (state == CALL_STATE_RINGING) count++;
                    else if (state != CALL_STATE_IDLE) return false;
                    watches.add(new Watch(sim, state));
                }
                if (count != 1) return false;
            } else {
                watches.add(new Watch(phones, CALL_STATE_RINGING));
            }
            for (var watch : watches) watch.sim.listen(watch, PhoneStateListener.LISTEN_CALL_STATE);
            handler.postDelayed(timeout, RING_TIMEOUT);
            return true;
        }

        @android.annotation.SuppressLint("MissingPermission")
        boolean current(CallInput.Action requested) {
            if (!observed || action != requested || SystemClock.elapsedRealtime() >= deadline) return false;
            for (var watch : watches) {
                if (Build.VERSION.SDK_INT >= 31 && watch.sim.getCallStateForSubscription() != watch.expected) {
                    return false;
                }
            }
            return watches.get(0).sim.getCallState() == CALL_STATE_RINGING;
        }

        @android.annotation.SuppressLint("MissingPermission")
        void stop() {
            handler.removeCallbacks(timeout);
            for (var watch : watches) {
                try { watch.sim.listen(watch, PhoneStateListener.LISTEN_NONE); }
                catch (RuntimeException ignored) { /* Permission or subscription changed. */ }
            }
        }
    }

    static void invalidateRinging() {
        if (ringing != null) ringing.invalidate();
    }

    static void cancelRinging() {
        Ringing old = ringing;
        ringing = null;
        if (old != null) old.stop();
    }

    /** Called before the common prompt, never in response to a confirmation itself. */
    static boolean prepare(Context context, String phrase, Consumer<String> feedback, Runnable invalidated) {
        invalidateRinging();
        var input = CallInput.parse(phrase);
        if (input == null) return false;
        int message;
        try {
            if (!unlocked(context)) message = R.string.wake_unlock;
            else if (!input.incoming()) {
                if (input.number().isEmpty()) message = R.string.calls_invalid;
                else if (input.action() == CallInput.Action.BLOCK && !CallBlockService.enabled(context)) {
                    message = R.string.calls_need_role;
                } else return true;
            } else if (!allowed(context)) message = R.string.calls_need_phone;
            else {
                ringing = new Ringing(input.action());
                if (ringing.start(context)) {
                    ringing.invalidated = invalidated;
                    return true;
                }
                message = R.string.calls_not_ringing;
            }
        } catch (RuntimeException unsupported) {
            message = R.string.calls_unsupported;
        }
        cancelRinging();
        feedback.accept(context.getString(message));
        return false;
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        CallInput input = CallInput.parse(phrase);
        if (input == null) return false;
        int message;
        try {
            if (!unlocked(context)) message = R.string.wake_unlock;
            else if (input.incoming()) message = incoming(context, input.action());
            else if (input.number().isEmpty()) message = R.string.calls_invalid;
            else {
                boolean block = input.action() == CallInput.Action.BLOCK;
                if (block && !CallBlockService.enabled(context)) message = R.string.calls_need_role;
                else {
                    String number = CallBlockService.canonical(context, input.number());
                    if (number.isEmpty()) message = R.string.calls_invalid;
                    else if (block == CallBlockService.numbers(context).contains(number)) {
                        message = block ? R.string.calls_already : R.string.calls_not_blocked;
                    } else {
                        CallBlockService.change(context, number, block);
                        message = block ? R.string.calls_blocked : R.string.calls_unblocked;
                    }
                }
            }
        } catch (RuntimeException unsupported) {
            message = R.string.calls_unsupported;
        } finally {
            cancelRinging();
        }
        feedback.accept(context.getString(message));
        return true;
    }

    @android.annotation.SuppressLint("MissingPermission")
    private static int incoming(Context context, CallInput.Action action) {
        if (!allowed(context)) return R.string.calls_need_phone;
        var telecom = context.getSystemService(TelecomManager.class);
        if (telecom == null || ringing == null || !ringing.current(action)) return R.string.calls_not_ringing;
        if (!unlocked(context)) return R.string.wake_unlock;
        if (action == CallInput.Action.ANSWER) {
            telecom.acceptRingingCall();
            return R.string.calls_answer_requested;
        }
        return telecom.endCall() ? R.string.calls_reject_requested : R.string.calls_unsupported;
    }

    static void addSettings(Activity activity, LinearLayout parent) {
        TextView hint = new TextView(activity);
        hint.setText(R.string.calls_hint);
        hint.setTextSize(15);
        hint.setTextColor(0xff405953);
        int space = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        hint.setPadding(0, space, 0, space / 2);
        parent.addView(hint);
        option(activity, parent, R.string.calls_permission, () -> {
            if (allowed(activity)) toast(activity, R.string.calls_permitted);
            else activity.requestPermissions(new String[]{
                    Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS}, PHONE_PERMISSIONS);
        });
        option(activity, parent, R.string.calls_role, () -> {
            var roles = activity.getSystemService(RoleManager.class);
            if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                toast(activity, R.string.calls_unsupported);
            } else if (CallBlockService.enabled(activity)) {
                toast(activity, R.string.calls_role_active);
            } else {
                activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), FILTER_ROLE);
            }
        });
        option(activity, parent, R.string.calls_manage, () -> manage(activity));
    }

    private static void option(Activity activity, LinearLayout parent, int text, Runnable action) {
        var button = new Button(activity);
        button.setAllCaps(false);
        button.setFilterTouchesWhenObscured(true);
        button.setText(text);
        button.setTextColor(0xff172d29);
        button.setBackgroundTintList(ColorStateList.valueOf(0xffe0f0e8));
        parent.addView(button, new LinearLayout.LayoutParams(-1, -2));
        button.setOnClickListener(view -> {
            if (!unlocked(activity)) {
                toast(activity, R.string.wake_unlock);
                return;
            }
            try { action.run(); }
            catch (RuntimeException unsupported) { toast(activity, R.string.calls_unsupported); }
        });
    }

    private static void toast(Activity activity, int message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    private static void manage(Activity activity) {
        String[] numbers = CallBlockService.numbers(activity).toArray(new String[0]);
        if (numbers.length == 0) {
            toast(activity, R.string.calls_empty);
            return;
        }
        AlertDialog list = new AlertDialog.Builder(activity).setTitle(R.string.calls_manage)
                .setItems(numbers, (d, index) -> {
                    String number = numbers[index];
                    AlertDialog confirm = new AlertDialog.Builder(activity)
                            .setMessage(activity.getString(R.string.calls_remove, number))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.calls_remove_button, (a, which) -> {
                                if (!unlocked(activity)) {
                                    toast(activity, R.string.wake_unlock);
                                    return;
                                }
                                CallBlockService.change(activity, number, false);
                                toast(activity, R.string.calls_unblocked);
                            }).create();
                    secureShow(confirm);
                }).setNegativeButton(android.R.string.cancel, null).create();
        secureShow(list);
    }

    private static void secureShow(AlertDialog dialog) {
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        if (dialog.getListView() != null) dialog.getListView().setFilterTouchesWhenObscured(true);
        var confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (confirm != null) confirm.setFilterTouchesWhenObscured(true);
    }
}
