package vn.jovi.assistant

import ai.onnxruntime.genai.Generator
import ai.onnxruntime.genai.GeneratorParams
import ai.onnxruntime.genai.Model
import ai.onnxruntime.genai.Tokenizer
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.StatFs
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

internal class StorageLimit : Exception()
internal class CpuLimit : Exception()
internal class MemoryLimit : Exception()
internal class EmptyReply : Exception()

/** Serialize JNI calls across activity recreation, cancellation and memory release. */
internal object LocalLanguageModel {
    private val gate = Mutex()
    // Native cleanup must outlive the screen that requested it, including onCleared().
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idle: Job? = null
    private var owner: AiModelSession? = null
    private var model: Model? = null
    private var tokenizer: Tokenizer? = null
    private var loadedProfile: QwenProfile? = null
    private fun files(profile: QwenProfile) = buildMap {
        // Check the small files first. Missing setup space should fail before a
        // full SHA-256 pass over up to 2.9 GB of otherwise valid private weights.
        if (profile == QwenProfile.LARGE) put(ModelPack.NAME, QwenProfile.GRAPH_SHA256)
        putAll(mapOf(
        "tokenizer.json" to "979d160e081df25a1bf7f4e2e8f4c441b5dfdc9a8e84aec9f32e80445e1b59b8",
        "config.json" to "", "tokenizer_config.json" to "", "genai_config.json" to ""
        ))
        put(profile.weights, profile.sha256)
    }
    // Native loader needs file paths. Copy only on first use, publish files atomically.
    private suspend fun prepare(context: Context, profile: QwenProfile, session: AiModelSession,
                                checkResources: () -> Unit): File {
        val checks = DecoderMemoryCheck(SystemClock.elapsedRealtime())
        val job = coroutineContext
        fun checkActive() {
            job.ensureActive()
            session.ensureAvailable()
            if (checks.due(SystemClock.elapsedRealtime())) checkResources()
        }
        checkActive()
        val dir = directory(context, profile)
        check(dir.isDirectory || dir.mkdirs())
        val required = files(profile)
        // A killed copy can leave a multi-gigabyte partial. Reclaim it before
        // checking room for even the smallest configuration file.
        for (name in required.keys) {
            val partial = File(dir, "$name.part")
            if (partial.exists()) check(partial.delete())
        }
        val buffer = ByteArray(256*1024)
        for ((name,sha) in required) {
            val target = File(dir,name)
            val expected = when(name) {
                profile.weights -> profile.bytes
                ModelPack.NAME -> QwenProfile.GRAPH_BYTES
                "tokenizer.json" -> 11422648L
                else -> 0L
            }
            checkActive()
            val tmp = File(dir,"$name.part")
            if (expected > 0 && target.isFile) {
                if (ModelIntegrity.matches(target, expected, sha, buffer, ::checkActive)) continue
                if (name == profile.weights && !profile.bundled(BuildConfig.LITE)) throw MissingModel()
                // A damaged cached file is replaceable from the packaged asset. Avoid
                // requiring a second model's worth of free space while repairing it.
                check(target.delete())
            }
            if (name == profile.weights && !profile.bundled(BuildConfig.LITE)) throw MissingModel()
            // Config files can change across APK updates. Skip identical private copies
            // so a previously prepared model still works with little free disk space.
            if (expected == 0L && target.isFile && target.length() <= 64 * 1024L &&
                context.assets.open(profile.assetPath(name)).use { it.readBytes().contentEquals(target.readBytes()) }) continue
            if (freeBytes(dir) < expected + 16777216L) throw StorageLimit()
            val hash = MessageDigest.getInstance("SHA-256")
            try {
                context.assets.open(profile.assetPath(name)).use { input ->
                    tmp.outputStream().use { output ->
                        while (true) {
                            checkActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            hash.update(buffer,0,read)
                            output.write(buffer,0,read)
                        }
                    }
                }
                checkActive()
                if (sha.isNotEmpty()) check(tmp.length() == expected && ModelIntegrity.hashMatches(hash, sha))
                check(tmp.renameTo(target))
            } finally { if (tmp.exists()) tmp.delete() }
        }
        return dir
    }

    // Count bytes actually free. Importing an optional model should not evict other apps' caches.
    private fun freeBytes(dir: File) = StatFs(dir.absolutePath).availableBytes

    private fun directory(context: Context, profile: QwenProfile) = File(context.noBackupFilesDir, profile.directory)

    fun deviceSupported() = android.os.Process.is64Bit() &&
        Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    fun hasPack(context: Context, profile: QwenProfile): Boolean {
        val file = File(directory(context, profile), profile.weights)
        // This is just a hint for the UI. prepare() verifies the digest on every cold load.
        return file.isFile && file.length() == profile.bytes
    }

    suspend fun importPack(context: Context, uri: android.net.Uri, profile: QwenProfile,
                           progress: (Int) -> Unit) = gate.withLock {
        require(!profile.bundled(BuildConfig.LITE) && uri.scheme == "content")
        if (!deviceSupported()) throw CpuLimit()
        closeModel()
        val job = coroutineContext
        // A cancelled provider may be blocked in open() or read(). Signal cancellation
        // from a separate dispatcher and close the descriptor outside the UI thread.
        val signal = android.os.CancellationSignal()
        val stream = java.util.concurrent.atomic.AtomicReference<java.io.InputStream?>()
        val watcher = CoroutineScope(job).launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally {
                if (!job.isActive) {
                    try { signal.cancel() } catch (_: RuntimeException) { }
                    try { stream.getAndSet(null)?.close() } catch (_: java.io.IOException) { }
                }
            }
        }
        try {
            val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r", signal) ?: throw WrongModel()
            descriptor.use { asset ->
                val length = asset.length
                if (length >= 0 && length != profile.bytes) throw WrongModel()
                asset.createInputStream().use { input ->
                    stream.set(input)
                    job.ensureActive()
                    ModelPack.install(directory(context, profile), input, profile.bytes, profile.sha256,
                        active = { job.ensureActive() }, progress = progress, freeBytes = ::freeBytes,
                        destination = profile.weights)
                }
            }
        } finally {
            stream.set(null)
            watcher.cancel()
        }
    }

    suspend fun removePack(context: Context, profile: QwenProfile) = gate.withLock {
        closeModel()
        val dir = directory(context, profile)
        for (name in files(profile).keys) {
            for (file in listOf(File(dir, name), File(dir, "$name.part"))) {
                if (file.exists()) check(file.delete())
            }
        }
    }

    fun release(session: AiModelSession) {
        session.retire()
        cleanup.launch {
            // A delayed stop from the last activity must not unload a new chat.
            gate.withLock { if (owner === session) closeModel() }
        }
    }

    private fun scheduleRelease(millis: Long) {
        if (millis == 0L) return closeModel()
        idle = cleanup.launch {
            delay(millis)
            gate.withLock {
                ensureActive()
                closeModel()
            }
        }
    }

    private fun closeModel() {
        idle?.cancel()
        idle = null
        owner?.warmProfile = null
        owner = null
        loadedProfile = null
        val activeTokenizer = tokenizer
        tokenizer = null
        val active = model
        model = null
        try { activeTokenizer?.close() } finally { active?.close() }
    }

    suspend fun answer(
        context: Context, session: AiModelSession, history: List<AiExchange>, question: String, vi: Boolean,
        remember: Boolean, profile: QwenProfile, update: (String) -> Unit
    ): AiExchange = gate.withLock {
        if (!deviceSupported()) throw CpuLimit()
        coroutineContext.ensureActive()
        // A late turn must not evict another screen's warm model after a trim.
        session.ensureAvailable()
        if (owner !== session || loadedProfile != profile) closeModel()
        owner = session
        session.failedProfile = null
        idle?.cancel()
        idle = null
        try {
            fun resources(cold: Boolean): AiBudget {
                session.ensureAvailable()
                val status = AiResources.read(context)
                if (status.thermal >= PowerManager.THERMAL_STATUS_SEVERE) throw ThermalLimit()
                if (!status.permits(profile, cold, session.automatic)) throw MemoryLimit()
                return status.budget(profile)
            }
            if (model == null && !profile.bundled(BuildConfig.LITE) && !hasPack(context, profile)) throw MissingModel()
            val engine = model ?: run {
                resources(cold = true)
                val directory = withContext(Dispatchers.IO) {
                    prepare(context, profile, session) { resources(cold = true) }
                }
                coroutineContext.ensureActive()
                resources(cold = true)
                Model(directory.absolutePath).also { model = it; loadedProfile = profile }
            }
            coroutineContext.ensureActive()
            val budget = resources(cold = false)
            val codec = tokenizer ?: Tokenizer(engine).also { tokenizer = it }
            val useContext = remember && AiPrompt.contextAllowed(question)
            val reply = generate(engine, codec, if (useContext) history else emptyList(), question, vi,
                session, budget, { resources(cold = false) }, update)
            coroutineContext.ensureActive()
            val status = AiResources.read(context)
            session.warmProfile = profile
            scheduleRelease(AiRuntimePolicy.idleMillis(status.lowMemory, status.lowRam,
                status.available, status.threshold, powerSave = status.powerSave,
                cacheAllowed = !session.retired && useContext && AiPrompt.contextAllowed(reply.answer) &&
                    (profile == QwenProfile.SMALL || status.available - status.threshold > profile.coldBytes / 2),
                thermalStatus = status.thermal, profile = profile))
            reply
        } catch (failure: Throwable) {
            // This also drops native allocations on cancellation, timeout and OOM.
            if (failure is MemoryLimit || failure is OutOfMemoryError || failure is StorageLimit) {
                session.failedProfile = profile
            }
            closeModel()
            throw failure
        }
    }

    private suspend fun generate(engine: Model, tokenizer: Tokenizer, history: List<AiExchange>,
            question: String, vi: Boolean, session: AiModelSession, initialBudget: AiBudget, resources: () -> AiBudget,
            update: (String) -> Unit): AiExchange {
        val current = coroutineContext
        val checks = DecoderMemoryCheck(SystemClock.elapsedRealtime())
        var budget = initialBudget
        fun checkBudget(): AiBudget {
            current.ensureActive()
            session.ensureAvailable()
            if (checks.due(SystemClock.elapsedRealtime())) budget = budget.restrictTo(resources())
            return budget
        }
        val input = AiPrompt.tokens(history, question, vi, budget.contextTokens) { prompt ->
            checkBudget()
            tokenizer.encode(prompt).use { it.getSequence(0L) }
        }
        return try {
            checkBudget()
            GeneratorParams(engine).use { options ->
                options.setSearchOption("max_length", (input.size + budget.outputTokens).toDouble())
                options.setSearchOption("do_sample",false)
                Generator(engine,options).use { generator ->
                    appendPrompt(input, ::checkBudget, generator::appendTokens)
                    checkBudget()
                    tokenizer.createStream().use { stream ->
                        val text = StringBuilder()
                        val preview = AiReplyPreview(budget != AiBudget.NORMAL)
                        var count = 0
                        var shortened = false
                        while (count < checkBudget().outputTokens && !generator.isDone) {
                            if (budget != AiBudget.NORMAL) preview.conserve()
                            generator.generateNextToken()
                            current.ensureActive()
                            session.ensureAvailable()
                            val token = generator.getLastTokenInSequence(0L)
                            coroutineContext.ensureActive()
                            if (AiPrompt.isControlToken(token)) {
                                shortened = !AiPrompt.isEndToken(token)
                                break
                            }
                            count++
                            text.append(stream.decode(token))
                            val repeated = AiPrompt.repeatedSuffix(text)
                            if (repeated > 0) {
                                text.setLength(text.length - 2 * repeated)
                                shortened = true
                                break
                            }
                            preview.next(text, SystemClock.elapsedRealtime())?.let(update)
                        }
                        coroutineContext.ensureActive()
                        val reply = AiPrompt.complete(text.toString())
                        if (reply.isBlank()) throw EmptyReply()
                        AiExchange(question, reply, shortened || count >= budget.outputTokens)
                    }
                }
            }
        } finally { input.fill(0) }
    }
}
