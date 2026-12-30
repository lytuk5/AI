package vn.jovi.assistant;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.json.JSONObject;

/** Disposable emulator instrumentation only. Do not save any transcript, screen or audio. */
public final class VoiceTrials extends Instrumentation {
    private static final String APP = "vn.jovi.assistant.";
    private String profile;
    private Context ctx;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        profile = b.getString("profile", "");
        start();
    }

    private static Class<?> cls(String name) throws Exception { return Class.forName(APP + name); }

    private static Field field(Class<?> owner, String name) throws Exception {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object call(Object owner, String name, Object... args) throws Exception {
        var type = owner instanceof String ? cls((String) owner) : owner.getClass();
        for (var m : type.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            if (args.length > 0 && !m.getParameterTypes()[0].isPrimitive()
                    && !m.getParameterTypes()[0].isInstance(args[0])) continue;
            m.setAccessible(true);
            return m.invoke(owner instanceof String ? null : owner, args);
        }
        throw new NoSuchMethodException(type.getSimpleName() + "." + name);
    }

    private static Object create(String name, Object... args) throws Exception {
        for (var cons : cls(name).getDeclaredConstructors()) {
            if (cons.getParameterCount() != args.length) continue;
            if (args.length > 0 && !cons.getParameterTypes()[0].isInstance(args[0])) continue;
            cons.setAccessible(true);
            return cons.newInstance(args);
        }
        throw new NoSuchMethodException(name);
    }

    private void event(String type, Object... fields) throws Exception {
        JSONObject payload = new JSONObject().put("event", type);
        for (int i = 0; i < fields.length; i += 2) payload.put((String) fields[i], fields[i + 1]);
        Bundle b = new Bundle();
        b.putString("stream", "VOICE25 " + payload + "\n");
        sendStatus(1, b);
    }

    private static void require(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }

    private short[] sample(String set, int id) throws Exception {
        try (var stream = getContext().getAssets().open(set + "/" + id + ".pcm")) {
            byte[] bytes = stream.readAllBytes();
            short[] pcm = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            return pcm;
        }
    }

    private boolean commandProfile() {
        return profile.equals("commands") || profile.equals("focus");
    }

    private boolean combinedEnabled() throws Exception {
        return (boolean) call("WakeQuery", "requested", ctx);
    }

    private void optOut() throws Exception {
        call("WakeQuery", "setEnabled", ctx, false);
        // Wait for the preference write before instrumentation is torn down.
        require(ctx.getSharedPreferences("wake_settings", 0).edit().commit() && !combinedEnabled(),
                "combined_restore");
        event("restored");
    }

    private void preflight() throws Exception {
        require((boolean) call("PolicyConsent", "accepted", ctx), "policy");
        require(!(boolean) call("QuestionSettings", "onlineEnabled", ctx), "online_lookup");
        require(!(boolean) call("WakeAlias", "systemSpeechEnabled", ctx), "external_recognition");
        require(!ctx.getSharedPreferences("assistant_profile", 0).getBoolean("history", false), "history");
        require("VI".equals(call("VoicePack", "selected", ctx).toString()), "language");
        if (!commandProfile()) {
            require("luna".equals(call("WakeAlias", "selected", ctx)), "test_alias");
            require((boolean) call("WakeService", "requested", ctx), "wake_disabled");
            require((boolean) call("WakeService", "hasAccess", ctx), "wake_permissions");
            require(!combinedEnabled(), "combined_already_enabled");
        }
        event("ready", "pause_ms", call("CommandPause", "read", ctx));
    }

    private boolean beta4;

    @Override public void onStart() {
        try {
            ctx = getTargetContext();
            var info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long code = info.getLongVersionCode();
            beta4 = code == 54 || code == 56 || code == 57;
            boolean debug = (ctx.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
            require((debug && code == 57 && "4.2.0-beta".equals(info.versionName))
                    || (debug && code == 56 && "4.1.1-beta".equals(info.versionName))
                    || (debug && code == 54 && "4.0.0-beta01".equals(info.versionName))
                    || (debug && code == 52 && "3.0.0-beta.25".equals(info.versionName))
                    || (!debug && code == 53 && "3.0.0".equals(info.versionName)), "wrong_apk");
            require(android.os.Build.VERSION.SDK_INT == 36 && android.os.Build.SUPPORTED_ABIS[0].equals("x86_64")
                    && android.os.Process.is64Bit(), "wrong_device");
            if ("restore".equals(profile)) {
                optOut();
            } else {
                preflight();
                switch (profile) {
                    case "commands", "focus" -> commands();
                    case "six", "negative" -> wake();
                    case "combo" -> {
                        event("opting_in");
                        try {
                            call("WakeQuery", "setEnabled", ctx, true);
                            require(combinedEnabled(), "combined_unavailable");
                            wake();
                        } finally { optOut(); }
                    }
                    default -> throw new AssertionError("profile");
                }
                preflight();
            }
            event("done");
            finish(-1, new Bundle());
        } catch (Throwable e) {
            while (e instanceof InvocationTargetException && e.getCause() != null) e = e.getCause();
            try {
                String code = e instanceof AssertionError && String.valueOf(e.getMessage()).matches("[a-z_]+")
                        ? e.getMessage() : e.getClass().getSimpleName();
                var frame = e.getStackTrace()[0];
                event("error", "code", code, "line", frame.getLineNumber(), "method", frame.getMethodName());
            } catch (Exception ignored) { }
            finish(0, new Bundle());
        }
    }

    // Independent ASR test. The recordings contain device actions. Never dispatch them.
    private void commands() throws Exception {
        call("CommandDecoders", "prepare", ctx);
        call("CommandDecoders", "prepareCheck", ctx);
        Thread.sleep(4500);
        try (var reader = new BufferedReader(new InputStreamReader(getContext().getAssets().open("commands.txt")))) {
            for (int id = 0; id < 25; id++) {
                String expected = reader.readLine();
                if ("focus".equals(profile) && id != 3 && id != 7 && id != 12) continue;
                short[] pcm = sample("commands", id);
                var ctor = cls("VietnameseSpeech").getDeclaredConstructor(int.class);
                ctor.setAccessible(true);
                Object speech = ctor.newInstance(call("CommandPause", "read", ctx));
                Object guard = beta4 ? call("SileroGuard", "open", ctx) : null;
                if (beta4) require(field(cls("SileroGuard"), "engine").get(guard) != null, "vad_missing");
                Object pending = null;
                long start = SystemClock.elapsedRealtime();
                try {
                    boolean complete = false;
                    for (int pos = 0; pos < pcm.length; pos += 640) {
                        int n = Math.min(640, pcm.length - pos);
                        short[] frame = Arrays.copyOfRange(pcm, pos, pos + n);
                        call(speech, "append", frame, n);
                        if (guard != null) call(speech, "extendVoice", call(guard, "append", frame, n));
                        if (pending != null && !(boolean) call(pending, "current", speech)) {
                            call(pending, "discard");
                            pending = null;
                        }
                        if (pending == null && (boolean) call(speech, "canDecode"))
                            pending = create("CommandDecoders$Attempt", ctx, speech);
                        long wait = start + (pos + n) / 16 - SystemClock.elapsedRealtime();
                        if (wait > 0 && !commandProfile()) Thread.sleep(wait);
                        if ((boolean) call(speech, "ended")) {
                            complete = true;
                            break;
                        }
                    }
                    long endpoint = SystemClock.elapsedRealtime();
                    var review = new AtomicBoolean();
                    String words = complete && pending != null
                            ? (String) call(pending, "result", speech, (BooleanSupplier) () -> true,
                                    true, (Runnable) () -> review.set(true)) : "";
                    long end = SystemClock.elapsedRealtime();
                    int last = (int) call(speech, "revision");
                    // Compare with the pinned reference independently of any app-side normalization.
                    boolean exact = complete && !review.get() && words.equalsIgnoreCase(expected);
                    boolean abbreviated = !exact && !review.get() && switch (id) {
                        case 2, 12 -> "pin còn bao nhiêu".equalsIgnoreCase(words);
                        case 3, 13 -> "bật đèn pin".equalsIgnoreCase(words);
                        case 7, 17 -> "tắt đèn pin".equalsIgnoreCase(words);
                        default -> false;
                    };
                    event("command", "id", id, "complete", complete, "exact", exact,
                            "abbreviated", abbreviated, "review", review.get(), "empty", words.isEmpty(),
                            "end_ms", endpoint - start - last / 16, "wait_ms", end - endpoint);
                } finally {
                    if (guard != null) call(guard, "close");
                    if (pending != null) call(pending, "discard");
                    call(speech, "reset");
                }
            }
        }
    }

    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicInteger overlap = new AtomicInteger();
    private volatile long lastVoice;
    private volatile int active;

    // This forwards all calls and bytes to and from the app's real AudioRecord implementation.
    private Object observe(Object mic) throws Exception {
        Class<?> api = cls("VoiceRecorder");
        var recording = new AtomicBoolean();
        return Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (p, method, args) -> {
            method.setAccessible(true);
            Object result = method.invoke(mic, args);
            switch (method.getName()) {
                case "startRecording" -> {
                    if (!recording.getAndSet(true) && opened.incrementAndGet() > 1) overlap.incrementAndGet();
                }
                case "release", "stop" -> {
                    if (recording.getAndSet(false)) opened.decrementAndGet();
                }
                case "read" -> {
                    int n = (int) result;
                    if (n > 0) {
                        long power = 0;
                        int off = (int) args[1];
                        short[] data = (short[]) args[0];
                        for (int i = off; i < off + n; i++) power += (long) data[i] * data[i];
                        if (power >= 120L * 120 * n) {
                            active += n;
                            lastVoice = SystemClock.elapsedRealtime();
                        }
                    }
                }
            }
            return result;
        });
    }

    private void wake() throws Exception {
        var factory = field(cls("VoiceRecorder$Devices"), "factory");
        var type = cls("VoiceRecorder$Factory");
        Object real = factory.get(null);
        try (var guest = new GuestInput(this)) {
            guest.open();
            factory.set(null, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, method, args) -> {
                method.setAccessible(true);
                return observe(method.invoke(real, args));
            }));
            var intent = new Intent().setClassName(ctx, APP + "MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            var main = startActivitySync(intent);
            waitForIdleSync();
            Thread.sleep(1750);
            require((boolean) call("WakeService", "enabled"), "wake_not_started");
            if (profile.equals("combo")) require((boolean) call("WakeQuery", "enabled", ctx), "combined_blocked");
            event("home");
            var service = cls("TikTokService");
            Field current = field(service, "active");
            Object access = null;
            for (int i = 0; i < 48 && access == null; i++) {
                Thread.sleep(350);
                access = ((Reference<?>) current.get(null)).get();
            }
            require(access != null, "accessibility");
            Thread.sleep(1850);
            var root = ((android.accessibilityservice.AccessibilityService) access).getRootInActiveWindow();
            require(root != null && String.valueOf(root.getPackageName()).contains("launcher"), "launcher");
            var capture = (AtomicBoolean) field(cls("WakeService"), "capturing").get(null);
            for (int i = 0; i < 90 && !capture.get(); i++) Thread.sleep(150);
            require(capture.get(), "capture");
            event("background");
            Thread.sleep(1200);
            int[] ids = switch (profile) {
                case "six" -> new int[]{25, 26, 28, 29, 32, 33};
                case "combo" -> new int[]{25, 26, 27, 28, 29, 30, 31};
                default -> new int[]{37, 38, 39, 40, 41, 42, 43, 44, 45, 46};
            };
            for (int id : ids) {
                for (int retry = 0; retry < 120 && !capture.get(); retry++) Thread.sleep(150);
                Thread.sleep(580);
                for (int retry = 0; retry < 30 && !capture.get(); retry++) Thread.sleep(100);
                require(capture.get(), "capture_lost");
                require(panel(access) == null, "stale_panel");
                trial(guest, id, access);
                Thread.sleep(1050);
            }
            require(guest.error == null, "audio_write");
            event("overlap", "count", overlap.get());
            runOnMainSync(main::finish);
        } finally { factory.set(null, real); }
    }

    private ArrayList<String> panel(Object access) throws Exception {
        var lines = new AtomicReference<ArrayList<String>>();
        var error = new AtomicReference<Exception>();
        runOnMainSync(() -> {
            try {
                Object overlay = field(access.getClass(), "wakePanel").get(access);
                if (overlay == null) return;
                View panel = (View) field(overlay.getClass(), "panel").get(overlay);
                if (panel == null || !panel.isShown()) return;
                var views = new ArrayList<View>();
                var text = new ArrayList<String>();
                views.add(panel);
                for (int i = 0; i < views.size(); i++) {
                    View v = views.get(i);
                    if (v instanceof ViewGroup group) {
                        for (int j = 0; j < group.getChildCount(); j++) views.add(group.getChildAt(j));
                    } else if (v instanceof TextView label && label.isShown()) {
                        text.add(label.getText().toString());
                    }
                }
                lines.set(text);
            } catch (Exception e) { error.set(e); }
        });
        if (error.get() != null) throw error.get();
        return lines.get();
    }

    private void play(GuestInput guest, String set, int id) throws Exception {
        short[] audio = sample(set, id);
        active = 0;
        lastVoice = 0;
        guest.enqueue(audio);
    }

    private long delay() { return lastVoice > 0 ? SystemClock.elapsedRealtime() - lastVoice : -1; }

    private static String answer(ArrayList<String> lines) {
        for (String s : lines) {
            if (s.matches("Bây giờ là [0-9]{1,2}:[0-9]{2}.*")) return "clock";
            if (s.matches("(?:Thứ \\S+|Chủ [Nn]hật),?\\s+[0-9]{1,2} tháng [0-9]{1,2}.*")) return "date";
            if (s.matches("Pin ở mức [0-9]{1,3}%.*")) return "battery";
            if (s.matches(".*(?:Mình|Tên mình|Em|Tớ|Tôi) là Luna\\b.*")) return "name";
            if (s.contains("chưa nghe rõ") || s.contains("Mình chưa hiểu") || s.contains("Chưa nhận"))
                return "retry";
            if (s.contains("xác nhận") || s.contains("Bạn có muốn") || s.contains("đồng ý không"))
                return "confirmation";
            if (s.startsWith("Đã bật đèn pin") || s.startsWith("Đã tắt đèn pin")) return "device_action";
        }
        return "none";
    }

    private void trial(GuestInput guest, int id, Object access) throws Exception {
        boolean combo = profile.equals("combo");
        boolean six = profile.equals("six");
        int cmd = switch (id) {
            case 26, 33 -> 11;
            case 28 -> 6;
            case 29 -> 8;
            case 32 -> 12;
            default -> 0;
        };
        play(guest, combo ? "combo" : "wake", id);
        boolean shown = false;
        for (int i = 0; i < 46 && !shown; i++) {
            Thread.sleep(140);
            shown = panel(access) != null;
        }
        long wakeDelay = shown ? delay() : -1;
        int wakeMs = active / 16;
        String result = "none";
        long replyDelay = -1;
        boolean sent = false;
        if (shown) {
            for (int t = 0; t < 138 && (six || combo); t++) {
                Thread.sleep(110);
                var view = panel(access);
                if (view == null) break;
                if (six && !sent && view.stream().anyMatch(s -> s.startsWith("Đang nghe"))) {
                    play(guest, "wake", cmd);
                    sent = true;
                    continue;
                }
                result = answer(view);
                if (!result.equals("none")) {
                    replyDelay = delay();
                    break;
                }
                if (combo && view.stream().anyMatch(s -> s.startsWith("Đang nghe"))) {
                    result = "listening";
                    break;
                }
            }
            runOnMainSync(() -> {
                try { call("TikTokService", "dismissWakePanel"); }
                catch (Exception e) { throw new IllegalStateException(e); }
            });
        }
        event("trial", "id", id, "panel", shown, "wake_ms", wakeMs, "panel_delay_ms", wakeDelay,
                "command", sent ? cmd : -1, "command_ms", sent ? active / 16 : 0,
                "reply", result, "reply_ms", replyDelay);
    }
}
