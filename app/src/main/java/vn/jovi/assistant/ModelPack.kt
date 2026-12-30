package vn.jovi.assistant

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal class WrongModel : Exception()
internal class MissingModel : Exception()

/** The Android file picker supplies bytes only. Never use a provider's name or path. */
internal object ModelPack {
    const val DIRECTORY = "qwen3-79346d37"
    const val NAME = "model.onnx"
    const val BYTES = 524589133L
    const val SHA256 = "35fe34321ea9b1eaa43dfa648dd199903d01d93f97dc2b24fe1d16079ebea957"

    fun install(
        directory: File, input: InputStream,
        expected: Long = BYTES, sha256: String = SHA256,
        active: () -> Unit, progress: (Int) -> Unit,
        freeBytes: (File) -> Long = { Files.getFileStore(it.toPath()).usableSpace },
        destination: String = NAME
    ) {
        require(expected > 0 && (destination == NAME || destination == "model.onnx.data"))
        active()
        check(directory.isDirectory || directory.mkdirs())
        val target = File(directory, destination)
        val tmp = File(directory, "$destination.part")
        if (tmp.exists()) check(tmp.delete())
        // Keep an existing copy intact, including on cancellation, failed reads and wrong files.
        if (freeBytes(directory) - expected < 32L * 1024 * 1024) throw StorageLimit()
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var copied = 0L
        var previous = -1
        try {
            tmp.outputStream().use { dest ->
                while (copied < expected) {
                    active()
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), expected - copied).toInt())
                    if (count <= 0) throw WrongModel()
                    dest.write(buffer, 0, count)
                    hash.update(buffer, 0, count)
                    copied += count
                    val percent = (copied * 99 / expected).toInt()
                    if (previous != percent) {
                        previous = percent
                        progress(percent)
                    }
                }
                active()
                if (input.read() != -1 || !ModelIntegrity.hashMatches(hash, sha256)) throw WrongModel()
                dest.fd.sync()
            }
            active()
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            progress(100)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
