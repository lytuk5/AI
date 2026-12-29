package vn.jovi.assistant;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/** One 16 kHz mono input owned and released by its recording thread. */
interface VoiceRecorder {
    default boolean speechSource() { return false; }
    void startRecording();
    int getState();
    int getRecordingState();
    int read(short[] data, int offset, int count, int mode);
    boolean silenced();
    void stop();
    void release();

    interface Factory {
        VoiceRecorder open(boolean speechSource, int bytes);
    }

    // Keep the Android device boundary separate from the recognition and session logic.
    final class Devices {
        private static volatile Factory factory = AndroidMic::new;

        private Devices() {}

        static VoiceRecorder acquire(boolean speechSource, int bytes) {
            return factory.open(speechSource, bytes);
        }
    }

    final class AndroidMic implements VoiceRecorder {
        private final AudioRecord mic;
        private final boolean speechSource;

        @android.annotation.SuppressLint("MissingPermission")
        AndroidMic(boolean speechSource, int bytes) {
            this.speechSource = speechSource;
            int source = speechSource ? MediaRecorder.AudioSource.VOICE_RECOGNITION
                    : MediaRecorder.AudioSource.MIC;
            mic = new AudioRecord(source, 16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, bytes);
        }

        public boolean speechSource() { return speechSource; }
        public void startRecording() { mic.startRecording(); }
        public int getState() { return mic.getState(); }
        public int getRecordingState() { return mic.getRecordingState(); }
        public int read(short[] data, int offset, int count, int mode) {
            return mic.read(data, offset, count, mode);
        }
        public boolean silenced() {
            var config = mic.getActiveRecordingConfiguration();
            return config != null && config.isClientSilenced();
        }
        public void stop() { mic.stop(); }
        public void release() { mic.release(); }
    }
}
