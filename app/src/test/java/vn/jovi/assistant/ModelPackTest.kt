package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class ModelPackTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = ByteArray(524289) { (it % 251).toByte() }
    private val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    private val target get() = File(folder.root, ModelPack.NAME)
    private fun checkIntact() {
        assertEquals("keep", target.readText())
        assertFalse(File(folder.root, "model.onnx.part").exists())
    }

    @Test fun exactSizeDigestAndProgress() {
        val seen = mutableListOf<Int>()
        target.writeText("replace")
        File(folder.root, "model.onnx.part").writeText("stale")
        ModelPack.install(folder.root, bytes.inputStream(), bytes.size.toLong(), digest, {}, { seen.add(it) })
        assertArrayEquals(bytes, target.readBytes())
        assertEquals(100, seen.last())
        assertTrue(seen.zipWithNext().all { (a,b) -> a < b })
    }

    @Test fun wrongLengthAndSameSizeCorruptionCannotReplaceExistingPack() {
        target.writeText("keep")
        for (bad in listOf(bytes.copyOf(bytes.size-1), bytes + 1.toByte(), bytes.reversedArray())) {
            assertThrows(WrongModel::class.java) {
                ModelPack.install(folder.root, bad.inputStream(), bytes.size.toLong(), digest, {}, {})
            }
            checkIntact()
        }
    }

    @Test fun cancellationAndReadErrorsLeaveNoTemporaryFile() {
        target.writeText("keep")
        var checks = 0
        assertThrows(CancellationException::class.java) {
            ModelPack.install(folder.root, bytes.inputStream(), bytes.size.toLong(), digest, {
                if (++checks == 3) throw CancellationException()
            }, {})
        }
        checkIntact()
        val failed = object : ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException()
        }
        assertThrows(IOException::class.java) {
            ModelPack.install(folder.root, failed, bytes.size.toLong(), digest, {}, {})
        }
        checkIntact()
    }
}
