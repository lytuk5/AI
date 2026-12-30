package vn.jovi.assistant

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A file is present only while opted in. Authenticate its entire contents before parsing. */
internal object ChatMemoryCodec {
    private const val IV = 12
    private const val TAG = 128
    const val MAX_BYTES = 8192
    private const val TRANSFORM = "AES/GCM/NoPadding"

    fun seal(value: ChatMemory, key: SecretKey): ByteArray {
        require(value.enabled && value.hidden == 0)
        return encode(value.items, key)
    }

    /** Merge without exposing previously hidden records to the foreground, even when editing. */
    fun update(input: ByteArray, key: SecretKey, expected: ChatMemory, next: ChatMemory): ByteArray {
        val hidden = ArrayList<MemoryItem>(expected.hidden)
        check(decode(input, key, hidden) == expected)
        require(next.enabled)
        if (next.hidden != expected.hidden) {
            // Only the separate, confirmed cleanup action can remove hidden records.
            require(next == expected.copy(hidden = 0))
            return seal(next, key)
        }
        return encode(next.items + hidden, key)
    }

    private fun encode(items: List<MemoryItem>, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
        check(cipher.iv.size == IV)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeByte(items.size)
            for (item in items) {
                data.writeUTF(item.kind.name)
                data.writeUTF(item.text)
            }
        }
        val plain = output.toByteArray()
        return try {
            (cipher.iv + cipher.doFinal(plain)).also { check(it.size <= MAX_BYTES) }
        } finally {
            plain.fill(0)
        }
    }

    fun open(input: ByteArray, key: SecretKey): ChatMemory = decode(input, key, null)

    private fun decode(input: ByteArray, key: SecretKey, hidden: MutableList<MemoryItem>?): ChatMemory {
        require(input.size in (IV + TAG / 8 + 1)..MAX_BYTES)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG, input, 0, IV))
        val plain = cipher.doFinal(input, IV, input.size - IV)
        return try {
            DataInputStream(ByteArrayInputStream(plain)).use { data ->
                val count = data.readUnsignedByte()
                require(count <= ChatMemory.LIMIT)
                // The 4.1.1 archive already uses stable names. Keep that format and the same key.
                // Validate every authenticated entry before exposing it to the UI or local replies.
                val items = ArrayList<MemoryItem>(count)
                repeat(count) {
                    val kind = MemoryKind.valueOf(data.readUTF())
                    val text = data.readUTF()
                    if (ChatMemory.clean(kind, text) == text) items.add(MemoryItem(kind, text))
                    else hidden?.add(MemoryItem(kind, text))
                }
                require(data.read() == -1)
                ChatMemory(true, items, hidden = count - items.size)
            }
        } finally {
            plain.fill(0)
        }
    }
}
