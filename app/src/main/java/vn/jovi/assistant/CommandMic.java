package vn.jovi.assistant;

import android.media.AudioRecord;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Prepare exactly one live input before displaying the listening prompt.
 * No retries are allowed once the user may have started an instruction. */
final class CommandMic {
    private static final int FIRST_READ_TRIES = 40;
    private static final int POLL_MS = 15;

    static final class Silenced extends Exception {}

    private CommandMic() {}

    static VoiceRecorder open(VoiceRecorder handoff, boolean speechSource, int bufferBytes,
                              VoiceRecorder.Factory devices, BooleanSupplier active)
            throws InterruptedException, Silenced {
        short[] probe = new short[1600];
        try {
            for (int attempt = 0; ; attempt++) {
                VoiceRecorder mic = handoff;
                handoff = null;
                boolean acquired = false;
                try {
                    if (!active.getAsBoolean()) return null;
                    boolean continuing = mic != null;
                    if (continuing) speechSource = mic.speechSource();
                    else mic = devices.open(speechSource, bufferBytes);
                    if (mic.getState() != AudioRecord.STATE_INITIALIZED)
                        throw new IllegalStateException("Microphone not initialized");
                    if (!active.getAsBoolean()) return null;
                    if (!continuing) mic.startRecording();
                    if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                        throw new IllegalStateException("Microphone unavailable");
                    if (mic.silenced()) throw new Silenced();
                    // An inherited recorder may still contain the wake word, the user's
                    // previous sentence or samples queued while attaching the panel.
                    if (continuing) {
                        for (int i = 0; i < 24; i++) {
                            if (read(mic, probe) == 0) break;
                            if (!active.getAsBoolean()) return null;
                            if (i == 23) {
                                // A private or preempted route may still drain
                                // queued audio. Never retry it as a stale input.
                                if (mic.silenced()) throw new Silenced();
                                throw new IllegalStateException("Wake microphone backlog");
                            }
                        }
                    }
                    if (continuing && mic.silenced()) throw new Silenced();
                    // RECORDSTATE_RECORDING alone is not proof that Android is delivering
                    // samples. Digital silence still counts as a working route here.
                    for (int i = 0; i < FIRST_READ_TRIES; i++) {
                        if (!active.getAsBoolean()) return null;
                        if (read(mic, probe) > 0) {
                            if (mic.silenced()) throw new Silenced();
                            if (!active.getAsBoolean()) return null;
                            acquired = true;
                            return mic;
                        }
                        Thread.sleep(POLL_MS);
                    }
                    if (mic.silenced()) throw new Silenced();
                    throw new IllegalStateException("Microphone not delivering samples");
                } catch (IllegalStateException | IllegalArgumentException unavailable) {
                    if (attempt != 0) throw unavailable;
                    // Retry only an unavailable route, never a privacy mute or denied permission.
                    speechSource = !speechSource;
                } finally {
                    if (!acquired && mic != null) mic.release();
                }
                if (!active.getAsBoolean()) return null;
                Thread.sleep(40);
            }
        } finally {
            Arrays.fill(probe, (short) 0);
        }
    }

    private static int read(VoiceRecorder mic, short[] buffer) {
        int count = mic.read(buffer, 0, buffer.length, AudioRecord.READ_NON_BLOCKING);
        if (count < 0) throw new IllegalStateException("Microphone disconnected");
        return count;
    }
}
