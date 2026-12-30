package vn.jovi.assistant

import android.app.ActivityManager
import android.content.Context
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
    // The main thread only reads hints. Native state is always checked again under the JNI lock.
    @Volatile var warmProfile: QwenProfile? = null
    @Volatile var automatic = false
    @Volatile var failedProfile: QwenProfile? = null

    fun retire() { retired = true }
    fun ensureAvailable() {
        // A low-memory callback can retire a session without cancelling the UI job.
        if (retired) throw MemoryLimit()
    }
}

internal data class ModelChoice(val profile: QwenProfile, val canGenerate: Boolean)

/** One snapshot for a recommendation. Never count the same model's resident weights twice.
 * Manual choices keep the existing hard limits. Automatic cold loads leave extra headroom
 * for the tokenizer, decoder and other apps that can start during model verification. */
internal data class AiResources(
    val available: Long,
    val threshold: Long,
    val lowMemory: Boolean,
    val lowRam: Boolean,
    val powerSave: Boolean,
    val thermal: Int
) {
    fun permits(profile: QwenProfile, cold: Boolean, automatic: Boolean): Boolean {
        if (thermal >= PowerManager.THERMAL_STATUS_SEVERE ||
            !AiRuntimePolicy.canRun(lowMemory, available, threshold, cold, profile)) return false
        if (!automatic) return true
        if (lowRam && profile != QwenProfile.SMALL) return false
        if (available == 0L && threshold == 0L) return profile == QwenProfile.SMALL
        if (!cold) return available - threshold >= 64L * MIB
        return available - threshold >= profile.coldBytes + when (profile) {
            QwenProfile.SMALL -> 128L * MIB
            QwenProfile.MEDIUM -> 384L * MIB
            QwenProfile.LARGE -> 640L * MIB
        }
    }

    fun budget(profile: QwenProfile): AiBudget {
        val base = AiRuntimePolicy.budget(lowRam, powerSave, thermal, available, threshold)
        // At the point of tokenization the weights are resident. Limit prefill work
        // for a tight decoder budget without dropping text from the current question.
        return if (available > threshold && available - threshold < profile.coldBytes / 2)
            base.restrictTo(AiBudget.ECONOMY) else base
    }

    fun recommend(candidates: Set<QwenProfile>, warm: QwenProfile? = null,
                  failed: QwenProfile? = null): QwenProfile? {
        val safe = QwenProfile.entries.filter {
            it in candidates && permits(it, cold = it != warm, automatic = true)
        }
        // Do not escalate to a larger model immediately after a resource failure.
        if (failed != null) return safe.firstOrNull { it.bytes <= failed.bytes }
        if (powerSave || thermal >= PowerManager.THERMAL_STATUS_MODERATE) return safe.firstOrNull()
        return warm?.takeIf { it in safe } ?: safe.lastOrNull()
    }

    fun choose(candidates: Set<QwenProfile>, manual: QwenProfile?, warm: QwenProfile? = null,
               failed: QwenProfile? = null): ModelChoice {
        if (manual != null) return ModelChoice(manual, manual in candidates &&
            permits(manual, cold = manual != warm, automatic = false))
        val selected = recommend(candidates, warm, failed)
        // Keep the selected slot visible for recovery when all models are unavailable.
        return ModelChoice(selected ?: candidates.minByOrNull { it.bytes } ?: QwenProfile.SMALL, selected != null)
    }

    companion object {
        private const val MIB = 1024L * 1024L
        fun read(context: Context): AiResources {
            val manager = context.getSystemService(ActivityManager::class.java)
            val info = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(info)
            val power = context.getSystemService(PowerManager::class.java)
            return AiResources(info.availMem, info.threshold, info.lowMemory, manager?.isLowRamDevice == true,
                power?.isPowerSaveMode == true, power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE)
        }
    }
}

/** A reduced budget shrinks prior context and output. The current question is never truncated. */
internal enum class AiBudget(val contextTokens: Int, val outputTokens: Int, val prefillTokens: Int) {
    NORMAL(AiPrompt.MAX_INPUT, AiPrompt.MAX_OUTPUT, 192),
    ECONOMY(512, 192, 96),
    LIMITED(384, 128, 64);

    // ONNX fixes max_length when it creates a generator. Never expand a turn mid-stream.
    fun restrictTo(next: AiBudget): AiBudget = if (next.outputTokens < outputTokens) next else this
}

/** ONNX appendTokens is synchronous. Bound each call and check for cancellation
 * and memory pressure between calls. Keep the same generator and token order. */
internal fun appendPrompt(input: IntArray, check: () -> AiBudget, append: (IntArray) -> Unit) {
    var offset = 0
    while (offset < input.size) {
        val end = minOf(input.size, offset + check().prefillTokens)
        if (offset == 0 && end == input.size) {
            append(input) // Borrow the caller's buffer for the common short prompt.
            return
        }
        val part = input.copyOfRange(offset, end)
        try { append(part) } finally { part.fill(0) }
        offset = end
    }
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
                   thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
                   profile: QwenProfile = QwenProfile.SMALL): Long =
        when {
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 0L
            !cacheAllowed || lowMemory || available <= threshold -> 0L
            available - threshold < 64L * 1024 * 1024 -> 0L
            powerSave -> 5_000L
            lowRam || available - threshold < profile.coldBytes -> 10_000L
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
    private var lastVisible: String? = null

    fun next(text: CharSequence, nowMillis: Long): String? {
        if (text.length == lastLength) return null
        val previous = lastTime
        if (previous != null && nowMillis - previous < interval) return null
        val visible = AiPrompt.visible(text.toString())
        // Opening Markdown or a control-only token must not delay the first word.
        // The final reply is independent of the preview, including punctuation-only replies.
        if (visible.isBlank() || visible == lastVisible ||
            (previous == null && !readable.containsMatchIn(visible))) return null
        lastTime = nowMillis
        lastLength = text.length
        lastVisible = visible
        return visible
    }

    private companion object {
        val readable = Regex("""[\p{L}\p{N}\p{So}]""")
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
