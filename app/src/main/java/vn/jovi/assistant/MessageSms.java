package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Toast;

/** A direct SMS is opt-in. Pin the default SIM and show the number of billable parts. */
final class MessageSms {
    private static final String PREF = "direct_sms";
    private static final int REQUEST = 161;

    static void addSettings(Activity activity, LinearLayout parent) {
        var toggle = new CheckBox(activity);
        toggle.setTag(PREF);
        toggle.setFilterTouchesWhenObscured(true);
        toggle.setText(R.string.sms_enable);
        toggle.setChecked(enabled(activity));
        toggle.setOnClickListener(v -> {
            boolean enable = toggle.isChecked();
            if (enable && !granted(activity)) {
                setEnabled(activity, false);
                toggle.setChecked(false);
                activity.requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQUEST);
            } else setEnabled(activity, enable);
        });
        parent.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
    }

    static boolean permissionResult(Activity activity, int code) {
        if (code != REQUEST) return false;
        setEnabled(activity, granted(activity));
        boolean enabled = enabled(activity);
        CheckBox toggle = activity.getWindow().getDecorView().findViewWithTag(PREF);
        if (toggle != null) toggle.setChecked(enabled);
        Toast.makeText(activity, enabled ? R.string.sms_enabled : R.string.sms_denied,
                Toast.LENGTH_LONG).show();
        return true;
    }

    private static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(PREF, enabled).apply();
    }

    private static boolean granted(Context context) {
        return context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean enabled(Context context) {
        return PolicyConsent.accepted(context) && granted(context)
                && context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(PREF, false);
    }

    record Plan(int subscriptionId, int parts) {
        boolean matches(int currentSubscription, int currentParts) {
            return subscriptionId >= 0 && subscriptionId == currentSubscription && parts > 0 && parts == currentParts;
        }
    }

    @SuppressWarnings("deprecation")
    private static SmsManager manager(Context context, int id) {
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager base = context.getSystemService(SmsManager.class);
            return base == null ? null : base.createForSubscriptionId(id);
        }
        return SmsManager.getSmsManagerForSubscriptionId(id);
    }

    static Plan plan(Context context, String body) {
        if (!enabled(context) || !MessageDraft.validBody(body)) return null;
        try {
            int id = SubscriptionManager.getDefaultSmsSubscriptionId();
            if (!SubscriptionManager.isValidSubscriptionId(id) || id == SubscriptionManager.DEFAULT_SUBSCRIPTION_ID) return null;
            SmsManager sms = manager(context, id);
            if (sms == null) return null;
            int parts = sms.divideMessage(body).size();
            return parts < 1 ? null : new Plan(id, parts);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static boolean send(Context context, String app, Plan reviewed, String number, String body) {
        if (reviewed == null || number == null || !number.equals(MessageDraft.phone(number))
                || !WakeService.canHearCommand(context) || !reviewed.equals(plan(context, body))) return false;
        try {
            if (app == null || !app.equals(Telephony.Sms.getDefaultSmsPackage(context))
                    || !AppPolicy.canInteract(context, app)) return false;
            SmsManager sms = manager(context, reviewed.subscriptionId());
            if (sms == null) return false;
            var parts = sms.divideMessage(body);
            if (!body.equals(String.join("", parts)) || !enabled(context)
                    || !app.equals(Telephony.Sms.getDefaultSmsPackage(context))
                    || !WakeService.canHearCommand(context) || !AppPolicy.canInteract(context, app)
                    || !reviewed.matches(SubscriptionManager.getDefaultSmsSubscriptionId(), parts.size())) return false;
            if (parts.size() == 1) sms.sendTextMessage(number, null, body, null, null);
            else sms.sendMultipartTextMessage(number, null, parts, null, null);
            // This reports submission to Android only. The carrier may still reject it.
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }
}
