package vn.jovi.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Persist only opted-in public Q&A. Never keep raw command, notification or contact transcripts. */
internal class ChatStore(context: Context) {
    private val prefs = context.getSharedPreferences("local_qa_v1", Context.MODE_PRIVATE)
    private val alias = "jovi.qa.v1"
    private fun key():SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val old = store.getKey(alias,null) as? SecretKey
        return old ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }
    // KTX edit(commit = true) discards commit's result. Surface disk errors to the caller,
    // including a failed request to delete history.
    @SuppressLint("UseKtx")
    private fun persist(encoded: String?) {
        val editor = prefs.edit()
        if (encoded == null) editor.remove("archive") else editor.putString("archive", encoded)
        check(editor.commit())
    }

    fun clear() {
        if (prefs.contains("archive")) persist(null)
    }

    fun update(transform: (List<Turn>) -> List<Turn>): List<Turn> {
        val next = archiveRows(transform(read(prune = false)))
        write(next)
        return next
    }

    companion object {
        // The display name only belongs to the live chat. It is absent after decryption.
        fun without(rows: List<Turn>, target: Turn) = rows.filterNot {
            it.time == target.time && it.question == target.question && it.answer == target.answer
        }

        private const val MAX_ROWS = 30
        // 30 questions and replies, up to 7,000 UTF-16 code units per pair.
        // Allow even six-byte JSON escapes plus Base64 and GCM overhead.
        private const val MAX_ENCODED_CHARS = 2 * 1024 * 1024

        private fun eligible(rows: List<Turn>, now: Long): Sequence<Turn> {
            val window = (now - 7L * 24 * 3600000)..now
            return rows.asReversed().asSequence().filter { it.time in window }
        }

        fun recent(rows: List<Turn>, now: Long = System.currentTimeMillis()): List<Turn> =
            eligible(rows, now).take(MAX_ROWS).toList().asReversed()

        // Filter before the row cap. An ineligible new reply must not evict a public one.
        fun archiveRows(rows: List<Turn>, now: Long = System.currentTimeMillis()): List<Turn> =
            eligible(rows, now).filter { QuestionResult.publicHistory(it.question, it.answer) }
                .take(MAX_ROWS).toList().asReversed()
    }

    fun read(prune: Boolean = true): List<Turn> {
        val raw = prefs.getString("archive",null) ?: return emptyList()
        check(raw.length in 1..MAX_ENCODED_CHARS)
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        check(bytes.size >= 12 + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        val cleartext = cipher.doFinal(bytes, 12, bytes.size - 12)
        val rows = try {
            JSONArray(String(cleartext, Charsets.UTF_8))
        } finally {
            cleartext.fill(0)
        }
        return archiveRows(List(rows.length()) {
            val row = rows.getJSONArray(it)
            Turn(row.getString(0),row.getString(1),row.getLong(2))
        }).also {
            if(prune && it.size != rows.length()) write(it)
        }
    }
    private fun write(entries:List<Turn>) {
        if(entries.isEmpty()) return clear()
        val data = JSONArray()
        entries.takeLast(MAX_ROWS).forEach { data.put(JSONArray().put(it.question).put(it.answer).put(it.time)) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        check(cipher.iv.size == 12)
        val cleartext = data.toString().toByteArray(Charsets.UTF_8)
        val encrypted = try {
            cipher.doFinal(cleartext)
        } finally {
            cleartext.fill(0)
        }
        persist(Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP))
    }
}
