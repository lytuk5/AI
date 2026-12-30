package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class QwenProfileTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun modelChoiceUsesIndependentStorageAndACommonTokenizer() {
        assertEquals(3, QwenProfile.entries.map { it.directory }.distinct().size)
        assertEquals(1, QwenProfile.entries.map { it.assetPath("tokenizer.json") }.distinct().size)
        assertEquals(3, QwenProfile.entries.map { it.assetPath("config.json") }.distinct().size)
        for (model in QwenProfile.entries) {
            assertSame(model, QwenProfile.parse(model.label))
            assertTrue(model.sha256.matches(Regex("[a-f0-9]{64}")))
            assertEquals(model == QwenProfile.SMALL, model.bundled(false))
            assertFalse(model.bundled(true))
            assertTrue(model.setupMb * 1_000_000L > model.bytes + 32L * 1024 * 1024)
            assertFalse(AiRuntimePolicy.canRun(false, model.coldBytes+99, 100, true, model))
            assertTrue(AiRuntimePolicy.canRun(false, model.coldBytes+100, 100, true, model))
            assertFalse(AiRuntimePolicy.canRun(true, model.coldBytes*2, 100, false, model))
        }
        assertSame(QwenProfile.SMALL, QwenProfile.parse("unknown"))
        assertEquals("Jovi-Qwen3-4B.onnx.data", QwenProfile.LARGE.fileName)
        assertFalse(AiRuntimePolicy.canRun(false,0,0,true,QwenProfile.MEDIUM))
    }

    @Test fun externalTensorImportIsAtomicAndKeepsTheGraph() {
        val root = temp.root
        val name = QwenProfile.LARGE.weights
        val graph = File(root, ModelPack.NAME).apply { writeText("graph") }
        val installed = File(root, name).apply { writeText("old") }
        val bytes = ByteArray(1024001) { it.toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        fun install(digest: String, active: () -> Unit) = ModelPack.install(root, bytes.inputStream(),
            bytes.size.toLong(), digest, active, {}, destination=name)
        assertThrows(WrongModel::class.java) { install("0".repeat(64)) {} }
        var checks = 0
        assertThrows(CancellationException::class.java) { install(hash) {
            if (++checks == 3) throw CancellationException()
        } }
        assertEquals("old",installed.readText())
        assertFalse(File(root,"$name.part").exists())
        install(hash) {}
        assertArrayEquals(bytes,installed.readBytes())
        assertEquals("graph",graph.readText())
    }
}
