package vn.jovi.assistant;

/** One owner at a time, for either a live recorder or a completed local question. */
final class MicHandoff {
    private VoiceRecorder recorder;
    private short[] question;
    private boolean taken;
    private final boolean questionOnly;

    MicHandoff(VoiceRecorder recorder) {
        this.recorder = recorder;
        questionOnly = false;
    }

    private MicHandoff(short[] question) {
        this.question = question;
        questionOnly = true;
    }

    static MicHandoff question(short[] pcm) { return new MicHandoff(pcm); }

    boolean isQuestion() { return questionOnly; }
    synchronized boolean hasQuestion() { return question != null; }

    synchronized short[] takeQuestion() {
        short[] result = question;
        question = null;
        notifyAll();
        return result;
    }

    synchronized VoiceRecorder take() {
        VoiceRecorder result = recorder;
        if (result != null) {
            taken = true;
            decline();
        }
        return result;
    }

    synchronized void decline() {
        if (question != null) java.util.Arrays.fill(question, (short) 0);
        question = null;
        recorder = null;
        notifyAll();
    }

    // True only when the listener no longer owns release duty for the recorder.
    synchronized boolean awaitTaken(long millis) {
        long until = System.nanoTime() + millis * 1_000_000L;
        while (recorder != null || question != null) {
            long left = until - System.nanoTime();
            if (left <= 0) break;
            try {
                wait(Math.max(1, left / 1_000_000L));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        decline();
        return taken;
    }
}
