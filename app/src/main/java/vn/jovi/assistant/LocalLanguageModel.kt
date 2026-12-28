package vn.jovi.assistant

import ai.onnxruntime.genai.Generator
import ai.onnxruntime.genai.GeneratorParams
import ai.onnxruntime.genai.Model
import ai.onnxruntime.genai.Tokenizer
import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

internal class StorageLimit : Exception()
internal class CpuLimit : Exception()
internal class EmptyReply : Exception()

/** Serialize JNI calls across activity recreation, cancellation and memory release. */
internal object LocalLanguageModel {
    private val gate = Mutex()
    private var model: Model? = null
    private val files = mapOf(
        ModelPack.NAME to ModelPack.SHA256,
        "tokenizer.json" to "979d160e081df25a1bf7f4e2e8f4c441b5dfdc9a8e84aec9f32e80445e1b59b8",
        "config.json" to "", "tokenizer_config.json" to "", "genai_config.json" to ""
    )
    // Native loader needs file paths. Copy only on first use, publish files atomically.
    private suspend fun prepare(context: Context): File {
        val dir = directory(context)
        check(dir.isDirectory || dir.mkdirs())
        val buffer = ByteArray(256*1024)
        for ((name,sha) in files) {
            val target = File(dir,name)
            val expected = when(name) {
                ModelPack.NAME -> ModelPack.BYTES
                "tokenizer.json" -> 11422648L
                else -> 0L
            }
            coroutineContext.ensureActive()
            val tmp = File(dir,"$name.part")
            if (tmp.exists()) check(tmp.delete())
            if (expected > 0 && target.isFile) {
                val job = coroutineContext
                if (ModelIntegrity.matches(target, expected, sha, buffer) { job.ensureActive() }) continue
                if (name == ModelPack.NAME && BuildConfig.LITE) throw MissingModel()
                // A damaged cached file is replaceable from the packaged asset. Avoid
                // requiring a second model's worth of free space while repairing it.
                check(target.delete())
            }
            if (name == ModelPack.NAME && BuildConfig.LITE) throw MissingModel()
            if (dir.usableSpace < expected + 16777216L) throw StorageLimit()
            val hash = MessageDigest.getInstance("SHA-256")
            try {
                context.assets.open("qwen3/$name").use { input ->
                    tmp.outputStream().use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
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

    private fun directory(context: Context) = File(context.noBackupFilesDir, ModelPack.DIRECTORY)

    fun hasPack(context: Context): Boolean {
        val file = File(directory(context), ModelPack.NAME)
        // This is just a hint for the UI. prepare() verifies the digest on every cold load.
        return file.isFile && file.length() == ModelPack.BYTES
    }

    suspend fun importPack(context: Context, uri: android.net.Uri, progress: (Int) -> Unit) = gate.withLock {
        require(BuildConfig.LITE && uri.scheme == "content")
        val job = coroutineContext
        context.contentResolver.openInputStream(uri)?.use {
            ModelPack.install(directory(context), it, active = { job.ensureActive() }, progress = progress)
        } ?: throw WrongModel()
    }

    suspend fun removePack(context: Context) = gate.withLock {
        closeModel()
        val dir = directory(context)
        for (name in files.keys) {
            for (file in listOf(File(dir, name), File(dir, "$name.part"))) {
                if (file.exists()) check(file.delete())
            }
        }
    }

    suspend fun release() = gate.withLock { closeModel() }

    private fun closeModel() {
        val active = model
        model = null
        active?.close()
    }

    suspend fun answer(
        context: Context, history: List<AiExchange>, question: String, vi: Boolean,
        update: suspend (String) -> Unit
    ): AiExchange = gate.withLock {
        if (!android.os.Process.is64Bit() || Build.SUPPORTED_64_BIT_ABIS.none { it=="arm64-v8a" || it=="x86_64" }) throw CpuLimit()
        coroutineContext.ensureActive()
        val engine = model ?: Model(prepare(context).absolutePath).also { model = it }
        coroutineContext.ensureActive()
        Tokenizer(engine).use { tokenizer ->
            val input = AiPrompt.tokens(history,question,vi) { prompt ->
                tokenizer.encode(prompt).use { it.getSequence(0L) }
            }
            GeneratorParams(engine).use { options ->
                options.setSearchOption("max_length", (input.size + AiPrompt.MAX_OUTPUT).toDouble())
                options.setSearchOption("do_sample",false)
                Generator(engine,options).use { generator ->
                    coroutineContext.ensureActive()
                    generator.appendTokens(input)
                    tokenizer.createStream().use { stream ->
                        val text = StringBuilder()
                        var count = 0
                        var shortened = false
                        while (!generator.isDone && count < AiPrompt.MAX_OUTPUT) {
                            coroutineContext.ensureActive()
                            generator.generateNextToken()
                            val token = generator.getLastTokenInSequence(0L)
                            coroutineContext.ensureActive()
                            if (AiPrompt.isControlToken(token)) {
                                shortened = !AiPrompt.isEndToken(token)
                                break
                            }
                            count++
                            text.append(stream.decode(token))
                            val repeated = AiPrompt.repeatedSuffix(text.toString())
                            if (repeated > 0) {
                                text.setLength(text.length - 2 * repeated)
                                shortened = true
                                break
                            }
                            if (text.isNotBlank() && (count <= 3 || count % 3 == 0))
                                update(AiPrompt.visible(text.toString()))
                        }
                        coroutineContext.ensureActive()
                        val reply = AiPrompt.complete(text.toString())
                        if (reply.isBlank()) throw EmptyReply()
                        AiExchange(question, reply, shortened || count == AiPrompt.MAX_OUTPUT)
                    }
                }
            }
        }
    }
}
