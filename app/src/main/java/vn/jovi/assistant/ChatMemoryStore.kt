package vn.jovi.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Only invoke on an I/O dispatcher. No plaintext fallback on key loss or corrupt storage. */
internal class ChatMemoryStore(private val app: Context) {
    private companion object {
        const val ALIAS = "jovi.chat.memory.v1"
        const val PROVIDER = "AndroidKeyStore"
        val lock = Any()
    }

    private fun file() = AtomicFile(File(app.noBackupFilesDir, ALIAS))
    private fun keys() = KeyStore.getInstance(PROVIDER).apply { load(null) }
    private fun key(create: Boolean): SecretKey {
        (keys().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    private fun readEncrypted(): ByteArray? {
        val archive = file()
        // openRead also restores a backup left by an interrupted AtomicFile write on Android 10.
        val stream = try {
            archive.openRead()
        } catch (missing: FileNotFoundException) {
            if (archive.baseFile.exists() || File(archive.baseFile.path + ".bak").exists()) throw missing
            return null
        }
        return stream.use {
            val size = it.channel.size()
            check(size in 1L..ChatMemoryCodec.MAX_BYTES.toLong())
            ByteArray(size.toInt()).also { bytes -> DataInputStream(it).readFully(bytes) }
        }
    }

    fun read(): ChatMemory = synchronized(lock) {
        check(WakeService.canUseText(app))
        readEncrypted()?.let { ChatMemoryCodec.open(it, key(false)) } ?: ChatMemory()
    }

    fun change(expected: ChatMemory, next: ChatMemory) = synchronized(lock) {
        check(WakeService.canUseText(app))
        val original = readEncrypted()
        val encoded = if (original == null) {
            check(!expected.enabled && next.items.isEmpty())
            ChatMemoryCodec.seal(next, key(true))
        } else {
            ChatMemoryCodec.update(original, key(false), expected, next)
        }
        check(WakeService.canUseText(app))
        val archive = file()
        val stream = archive.startWrite()
        try {
            stream.write(encoded)
            archive.finishWrite(stream)
        } catch (e: Exception) {
            archive.failWrite(stream)
            throw e
        }
        check(read() == next)
    }

    /** Also usable after authentication failure of the stored file, with explicit UI confirmation. */
    fun erase() = synchronized(lock) {
        check(WakeService.canUseText(app))
        val archive = file()
        archive.delete()
        check(!archive.baseFile.exists())
        keys().deleteEntry(ALIAS)
    }
}
