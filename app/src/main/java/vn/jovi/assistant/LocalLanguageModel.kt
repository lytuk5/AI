package vn.jovi.assistant

import ai.onnxruntime.genai.Generator
import ai.onnxruntime.genai.GeneratorParams
import ai.onnxruntime.genai.Model
import ai.onnxruntime.genai.Tokenizer
import android.app.ActivityManager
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
        put(profile.weights, profile.sha256)
        if (profile == QwenProfile.LARGE) put(ModelPack.NAME, QwenProfile.GRAPH_SHA256)
        putAll(mapOf(
        "tokenizer.json" to "979d160e081df25a1bf7f4e2e8f4c441b5dfdc9a8e84aec9f32e80445e1b59b8",
        "config.json" to "", "tokenizer_config.json" to "", "genai_config.json" to ""
        ))
    }
    // Native loader needs file paths. Copy only on first use, publish files atomically.
    private suspend fun prepare(context: Context, profile: QwenProfile, checkResources: () -> Unit): File {
        val checks = DecoderMemoryCheck(SystemClock.elapsedRealtime())
        val job = coroutineContext
        fun checkActive() {
            job.ensureActive()
            if (checks.due(SystemClock.elapsedRealtime())) checkResources()
        }
        val dir = directory(context, profile)
        check(dir.isDirectory || dir.mkdirs())
        val buffer = ByteArray(256*1024)
        for ((name,sha) in files(profile)) {
            val target = File(dir,name)
            val expected = when(name) {
                profile.weights -> profile.bytes
                ModelPack.NAME -> QwenProfile.GRAPH_BYTES
                "tokenizer.json" -> 11422648L
                else -> 0L
            }
            coroutineContext.ensureActive()
            val tmp = File(dir,"$name.part")
            if (tmp.exists()) check(tmp.delete())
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
                coroutineContext.ensureActive()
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
        if (owner !== session || loadedProfile != profile) closeModel()
        owner = session
        idle?.cancel()
        idle = null
        try {
            val manager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo()
            val power = context.getSystemService(PowerManager::class.java)
            val lowRam = manager?.isLowRamDevice == true
            fun thermal() = power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            fun resources(cold: Boolean): AiBudget {
                manager?.getMemoryInfo(memory)
                if (!AiRuntimePolicy.canRun(memory.lowMemory, memory.availMem, memory.threshold, cold, profile))
                    throw MemoryLimit()
                return AiRuntimePolicy.budget(lowRam, power?.isPowerSaveMode == true, thermal(),
                    memory.availMem, memory.threshold)
            }
            if (model == null && !profile.bundled(BuildConfig.LITE) && !hasPack(context, profile)) throw MissingModel()
            val engine = model ?: run {
                resources(cold = true)
                val directory = prepare(context, profile) { resources(cold = true) }
                coroutineContext.ensureActive()
                resources(cold = true)
                Model(directory.absolutePath).also { model = it; loadedProfile = profile }
            }
            coroutineContext.ensureActive()
            val budget = resources(cold = false)
            val codec = tokenizer ?: Tokenizer(engine).also { tokenizer = it }
            val useContext = remember && AiPrompt.contextAllowed(question)
            val reply = generate(engine, codec, if (useContext) history else emptyList(), question, vi,
                budget, { resources(cold = false) }, update)
            coroutineContext.ensureActive()
            manager?.getMemoryInfo(memory)
            scheduleRelease(AiRuntimePolicy.idleMillis(memory.lowMemory, lowRam,
                memory.availMem, memory.threshold, powerSave = power?.isPowerSaveMode == true,
                cacheAllowed = !session.retired && useContext && AiPrompt.contextAllowed(reply.answer) &&
                    (profile == QwenProfile.SMALL || memory.availMem - memory.threshold > profile.coldBytes / 2),
                thermalStatus = thermal()))
            reply
        } catch (failure: Throwable) {
            // This also drops native allocations on cancellation, timeout and OOM.
            closeModel()
            throw failure
        }
    }

    private suspend fun generate(engine: Model, tokenizer: Tokenizer, history: List<AiExchange>,
            question: String, vi: Boolean, initialBudget: AiBudget, resources: () -> AiBudget,
            update: (String) -> Unit): AiExchange {
        val current = coroutineContext
        val checks = DecoderMemoryCheck(SystemClock.elapsedRealtime())
        var budget = initialBudget
        val input = AiPrompt.tokens(history, question, vi, budget.contextTokens) { prompt ->
            current.ensureActive()
            tokenizer.encode(prompt).use { it.getSequence(0L) }
        }
        return try {
            current.ensureActive()
            GeneratorParams(engine).use { options ->
                if (checks.due(SystemClock.elapsedRealtime())) budget = budget.restrictTo(resources())
                options.setSearchOption("max_length", (input.size + budget.outputTokens).toDouble())
                options.setSearchOption("do_sample",false)
                Generator(engine,options).use { generator ->
                    coroutineContext.ensureActive()
                    generator.appendTokens(input)
                    current.ensureActive()
                    tokenizer.createStream().use { stream ->
                        val text = StringBuilder()
                        val preview = AiReplyPreview(budget != AiBudget.NORMAL)
                        var count = 0
                        var shortened = false
                        while (!generator.isDone && count < budget.outputTokens) {
                            coroutineContext.ensureActive()
                            if (checks.due(SystemClock.elapsedRealtime())) {
                                budget = budget.restrictTo(resources())
                                if (budget != AiBudget.NORMAL) preview.conserve()
                                if (count >= budget.outputTokens) break
                            }
                            generator.generateNextToken()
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
