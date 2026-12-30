package vn.jovi.assistant

import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ThermalLimit : Exception()

/** A trim request can arrive while a turn is still routing, before it acquires the JNI lock.
 * Invalidate the session immediately so that a delayed turn cannot re-arm its warm cache. */
internal class AiModelSession {
    @Volatile var retired = false
        private set

    fun retire() { retired = true }
}

/** A reduced budget shrinks prior context and output. The current question is never truncated. */
internal enum class AiBudget(val contextTokens: Int, val outputTokens: Int) {
    NORMAL(AiPrompt.MAX_INPUT, AiPrompt.MAX_OUTPUT),
    ECONOMY(512, 192),
    LIMITED(384, 128);

    // ONNX fixes max_length when it creates a generator. Never expand a turn mid-stream.
    fun restrictTo(next: AiBudget): AiBudget = if (next.outputTokens < outputTokens) next else this
}

/** Keep just the model and tokenizer warm for a short follow-up on capable devices. */
internal object AiRuntimePolicy {
    // Android may stop dispatching running-low callbacks. Check memory on the
    // decoder thread as tokens arrive, never by waking a timer in the background.
    const val MEMORY_CHECK_MS = 2_000L

    fun budget(lowRam: Boolean, powerSave: Boolean, thermalStatus: Int,
               available: Long = 0, threshold: Long = 0): AiBudget = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> throw ThermalLimit()
        lowRam || thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> AiBudget.LIMITED
        available > threshold && available - threshold < 128L * 1024 * 1024 -> AiBudget.LIMITED
        powerSave -> AiBudget.ECONOMY
        else -> AiBudget.NORMAL
    }

    fun canRun(lowMemory: Boolean, available: Long, threshold: Long, cold: Boolean,
               profile: QwenProfile = QwenProfile.SMALL): Boolean {
        if (lowMemory) return false
        // A missing ActivityManager gives no usable estimate.
        if (available == 0L && threshold == 0L) return profile == QwenProfile.SMALL
        if (available <= threshold) return false
        // Don't start copying/verifying the selected weights when loading them
        // would eat into the system reserve. Warm weights are already resident.
        return !cold || available - threshold >= profile.coldBytes
    }

    fun idleMillis(lowMemory: Boolean, lowRam: Boolean, available: Long, threshold: Long,
                   powerSave: Boolean = false, cacheAllowed: Boolean = true,
                   thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE): Long =
        when {
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 0L
            !cacheAllowed || lowMemory || available <= threshold -> 0L
            available - threshold < 64L * 1024 * 1024 -> 0L
            powerSave -> 5_000L
            lowRam || available - threshold < ModelPack.BYTES -> 10_000L
            else -> 60_000L
        }
}

/** Keeps checks local to one generation. Slow native calls cannot queue up work. */
internal class DecoderMemoryCheck(startMillis: Long) {
    private var lastCheck = startMillis

    fun due(nowMillis: Long): Boolean {
        if (nowMillis - lastCheck < AiRuntimePolicy.MEMORY_CHECK_MS) return false
        lastCheck = nowMillis
        return true
    }
}

/** First readable chunk immediately, then at most ten previews per second.
 * The final answer is always delivered independently of this preview. */
internal class AiReplyPreview(powerSave: Boolean = false) {
    private var interval = if (powerSave) 250L else 100L
    fun conserve() { interval = 250L }
    private var lastTime: Long? = null
    private var lastLength = 0

    fun next(text: CharSequence, nowMillis: Long): String? {
        if (text.length == lastLength) return null
        val previous = lastTime
        if (previous != null && nowMillis - previous < interval) return null
        val visible = AiPrompt.visible(text.toString())
        if (visible.isBlank()) return null
        lastTime = nowMillis
        lastLength = text.length
        return visible
    }
}

/** Never make the decoder wait for UI rendering. Cancellation closes both ends
 * before the caller returns, so an old preview cannot overwrite another turn. */
internal suspend fun streamReply(
    display: (String) -> Unit,
    generate: suspend ((String) -> Unit) -> AiExchange
): AiExchange = coroutineScope {
    val previews = Channel<String>(Channel.CONFLATED)
    val collector = launch { for (text in previews) display(text) }
    try {
        withContext(Dispatchers.Default) {
            generate { previews.trySend(it) }
        }
    } finally {
        previews.cancel()
        collector.cancel()
    }
}
