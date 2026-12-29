package vn.jovi.assistant

import kotlin.math.max
import kotlin.math.sqrt

/** UI breakpoints use the current window, including split-screen and user text scaling. */
internal data class HomeNavigation(val rail: Boolean, val labels: Boolean) {
    companion object {
        fun forWindow(widthDp: Float, heightDp: Float, fontScale: Float): HomeNavigation {
            val textScale = max(1f, fontScale)
            val rail = widthDp >= 680f && widthDp >= 480f * textScale && heightDp >= 264f
            val labels = if (rail) heightDp >= 408f && textScale <= 1.15f
                else widthDp >= 320f * textScale
            return HomeNavigation(rail, labels)
        }
    }
}

/**
 * Short-lived visual history of normalized levels only. No audio or speech text.
 * The audio thread only writes a peak. The UI samples at most 20 times a second.
 */
internal class MicEnvelope {
    companion object {
        const val BIN_MS = 50L
        const val COUNT = 24
    }

    private val times = LongArray(COUNT) { -1L }
    private val peaks = FloatArray(COUNT)
    private var latest = -1L

    @Synchronized
    fun offer(level: Float, now: Long) {
        if (!level.isFinite() || now < 0) return
        val bin = now / BIN_MS
        if (bin < latest) return
        latest = bin
        val index = (bin % COUNT).toInt()
        val peak = level.coerceIn(0f, 1f)
        peaks[index] = if (times[index] == bin) max(peak, peaks[index]) else peak
        times[index] = bin
    }

    /** Newest first. A missing sample is silence, including when callbacks stall. */
    @Synchronized
    fun read(now: Long, out: FloatArray) {
        val bin = max(now.coerceAtLeast(0L) / BIN_MS, latest)
        for (i in out.indices) {
            val at = bin - i
            val index = if (at >= 0L) (at % COUNT).toInt() else -1
            out[i] = if (index >= 0 && times[index] == at) sqrt(peaks[index]) else 0f
        }
    }
}
