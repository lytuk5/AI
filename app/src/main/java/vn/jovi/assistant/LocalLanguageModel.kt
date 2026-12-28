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

/** Serialize JNI calls across activity recreation, cancellation and memory release. */
internal object LocalLanguageModel {
    private val gate = Mutex()
    private var model: Model? = null
    private val files = mapOf(
        "model.onnx" to "35fe34321ea9b1eaa43dfa648dd199903d01d93f97dc2b24fe1d16079ebea957",
        "tokenizer.json" to "979d160e081df25a1bf7f4e2e8f4c441b5dfdc9a8e84aec9f32e80445e1b59b8",
        "config.json" to "", "tokenizer_config.json" to "", "genai_config.json" to ""
    )
    // Native loader needs file paths. Copy only on first use, publish files atomically.
    private suspend fun prepare(context: Context): File {
        val dir = File(context.noBackupFilesDir, "qwen3-79346d37")
        check(dir.isDirectory || dir.mkdirs())
        val buffer = ByteArray(256*1024)
        for ((name,sha) in files) {
            val target = File(dir,name)
            val expected = when(name) {
                "model.onnx" -> 524589133L
                "tokenizer.json" -> 11422648L
                else -> 0L
            }
            if (expected > 0 && target.length() == expected) continue
            val tmp = File(dir,"$name.part")
            if (tmp.exists()) check(tmp.delete())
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
                if (sha.isNotEmpty()) check(hash.digest().joinToString("") { "%02x".format(it) } == sha)
                check(tmp.renameTo(target))
            } finally { if (tmp.exists()) tmp.delete() }
        }
        return dir
    }

    suspend fun release() = gate.withLock {
        model?.close()
        model = null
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
                        var repeat = false
                        while (!generator.isDone && count < AiPrompt.MAX_OUTPUT) {
                            coroutineContext.ensureActive()
                            generator.generateNextToken()
                            val token = generator.getLastTokenInSequence(0L)
                            if (token==151645 || token==151643) break
                            count++
                            text.append(stream.decode(token))
                            if (AiPrompt.repeated(text.toString())) { repeat=true; break }
                            if (text.isNotBlank() && (count <= 3 || count % 3 == 0))
                                update(text.toString().trimStart())
                        }
                        coroutineContext.ensureActive()
                        check(text.isNotBlank())
                        AiExchange(question,text.toString().trim(),repeat || count==AiPrompt.MAX_OUTPUT)
                    }
                }
            }
        }
    }
}
