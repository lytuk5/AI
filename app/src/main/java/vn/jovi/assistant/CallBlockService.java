package vn.jovi.assistant;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telecom.TelecomManager;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** The user explicitly selects this service in Android's call screening role dialog. */
public final class CallBlockService extends CallScreeningService {
    private static final String KEY = "numbers";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("jovi_call_filter", MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        RoleManager manager = context.getSystemService(RoleManager.class);
        return manager != null && manager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)
                && manager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
    }

    static Set<String> numbers(Context context) {
        return new TreeSet<>(prefs(context).getStringSet(KEY, Collections.emptySet()));
    }

    // Compare complete numbers only. A common suffix is never enough to block a call.
    static String canonical(Context context, String number) {
        String digits = CallInput.numeric(number);
        if (digits.isEmpty()) return "";
        TelephonyManager phones = context.getSystemService(TelephonyManager.class);
        String country = phones != null ? phones.getSimCountryIso() : "";
        if (country == null || country.isEmpty()) {
            country = context.getResources().getConfiguration().getLocales().get(0).getCountry();
        }
        if (country == null || country.isEmpty()) return digits;
        String international = PhoneNumberUtils.formatNumberToE164(digits, country.toUpperCase(java.util.Locale.ROOT));
        return international == null ? digits : international;
    }

    static void change(Context context, String number, boolean block) {
        if (number.isEmpty()) return;
        var list = numbers(context);
        if (block) list.add(number);
        else list.remove(number);
        prefs(context).edit().putStringSet(KEY, list).apply();
    }

    @Override public void onScreenCall(Call.Details details) {
        if (details.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        boolean reject = false;
        try {
            // Cancel even if the user has since withdrawn consent for call handling.
            CallCommands.invalidateRinging();
            Uri uri = details.getHandle();
            if (PolicyConsent.accepted(this) && uri != null && "tel".equals(uri.getScheme())
                    && details.getHandlePresentation() == TelecomManager.PRESENTATION_ALLOWED
                    && !details.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE)
                    && enabled(this)) {
                String number = canonical(this, uri.getSchemeSpecificPart());
                reject = !number.isEmpty() && numbers(this).contains(number);
            }
        } catch (RuntimeException unavailable) {
            // Fail open if the service, credentials or number metadata are unavailable.
        }
        respondToCall(details, new CallResponse.Builder()
                .setDisallowCall(reject).setRejectCall(reject).build());
    }
}
