package vn.jovi.assistant;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only system audio loopback. Only recorders belonging to this AVD app UID get these samples. */
final class GuestInput implements AutoCloseable {
    private final Instrumentation runner;
    private UiAutomation automation;
    private AudioManager manager;
    private Object policy;
    private AudioTrack output;
    private Thread writer;
    private volatile boolean stopped;
    private final AtomicReference<short[]> next = new AtomicReference<>();
    volatile String error;

    GuestInput(Instrumentation runner) { this.runner = runner; }
    private static Class<?> api(String name) throws Exception {
        return Class.forName("android.media.audiopolicy." + name);
    }
    void open() throws Exception {
        Context ctx = runner.getTargetContext();
        manager = ctx.getSystemService(AudioManager.class);
        automation = runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        automation.adoptShellPermissionIdentity("android.permission.MODIFY_AUDIO_ROUTING");
        try {
            Class<?> rb = api("AudioMixingRule$Builder");
            Object ruleBuilder = rb.getConstructor().newInstance();
            rb.getMethod("setTargetMixRole", int.class).invoke(ruleBuilder, 1); // MIX_ROLE_INJECTOR
            rb.getMethod("addMixRule", int.class, Object.class).invoke(ruleBuilder, 4, android.os.Process.myUid());
            Object rule = rb.getMethod("build").invoke(ruleBuilder);
            Class<?> mb = api("AudioMix$Builder");
            Object mixBuilder = mb.getConstructor(api("AudioMixingRule")).newInstance(rule);
            AudioFormat fmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(16000).build();
            mb.getMethod("setFormat", AudioFormat.class).invoke(mixBuilder, fmt);
            mb.getMethod("setRouteFlags", int.class).invoke(mixBuilder, 2); // ROUTE_FLAG_LOOP_BACK
            Object mix = mb.getMethod("build").invoke(mixBuilder);
            Class<?> pb = api("AudioPolicy$Builder");
            Object builder = pb.getConstructor(Context.class).newInstance(ctx);
            pb.getMethod("addMix", api("AudioMix")).invoke(builder, mix);
            Object candidate = pb.getMethod("build").invoke(builder);
            int rc = (int) AudioManager.class.getMethod("registerAudioPolicy", api("AudioPolicy")).invoke(manager, candidate);
            if (rc != 0) throw new IllegalStateException("registerAudioPolicy returned " + rc);
            policy = candidate;
            output = (AudioTrack) api("AudioPolicy").getMethod("createAudioTrackSource", api("AudioMix")).invoke(policy, mix);
            if (output == null || output.getState() != AudioTrack.STATE_INITIALIZED) throw new IllegalStateException("track unavailable");
            output.play();
        } finally {
            automation.dropShellPermissionIdentity();
        }
        writer = new Thread(this::writeLoop, "Jovi QA audio");
        writer.start();
    }
    void enqueue(short[] pcm) {
        if (error != null) throw new IllegalStateException(error);
        if (!next.compareAndSet(null, pcm)) throw new IllegalStateException("PCM already queued");
    }
    private void writeLoop() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        short[] data = new short[0];
        short[] idle = new short[320];
        for (int i=0; i<idle.length; i++) idle[i]=(short) (i%17-8);
        int offset = 0;
        try {
            while (!stopped) {
                if (offset == data.length) {
                    data = next.getAndSet(null);
                    if (data == null) data = idle;
                    offset = 0;
                }
                int written = output.write(data, offset, Math.min(320,data.length-offset), AudioTrack.WRITE_BLOCKING);
                if (written <= 0) throw new IllegalStateException("AudioTrack.write returned " + written);
                offset += written;
            }
        } catch (RuntimeException failure) { if (!stopped) error = failure.toString(); }
    }
    @Override public void close() throws Exception {
        stopped = true;
        try {
            if (output != null) {
                if (output.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) output.stop();
                if (writer != null) writer.join(1500);
                output.release();
            }
        } finally {
            if (policy != null) {
                automation.adoptShellPermissionIdentity("android.permission.MODIFY_AUDIO_ROUTING");
                try {
                    AudioManager.class.getMethod("unregisterAudioPolicy",api("AudioPolicy")).invoke(manager,policy);
                } finally { automation.dropShellPermissionIdentity(); }
            }
        }
    }
}
