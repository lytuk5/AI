package vn.jovi.assistant

import java.io.File
import java.security.MessageDigest

/** Verify cached bytes before opening a model in native code, including same-length corruption. */
internal object ModelIntegrity {
    fun matches(file: File, size: Long, sha256: String, buffer: ByteArray, checkActive: () -> Unit): Boolean {
        if (!file.isFile || file.length() != size) return false
        require(buffer.isNotEmpty())
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return hashMatches(digest, sha256)
    }

    fun hashMatches(digest: MessageDigest, sha256: String) =
        digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) } == sha256
}
