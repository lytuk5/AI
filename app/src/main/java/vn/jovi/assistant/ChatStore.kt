package vn.jovi.assistant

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
    // Check the commit result so the UI can report a failed deletion.
    fun clear() {
        if (prefs.contains("archive")) check(prefs.edit().remove("archive").commit())
    }

    fun update(transform: (List<Turn>) -> List<Turn>): List<Turn> {
        val next = recent(transform(read(prune = false)))
        write(next)
        return next
    }

    companion object {
        // The display name only belongs to the live chat. It is absent after decryption.
        fun without(rows: List<Turn>, target: Turn) = rows.filterNot {
            it.time == target.time && it.question == target.question && it.answer == target.answer
        }

        fun recent(rows: List<Turn>, now: Long = System.currentTimeMillis()): List<Turn> =
            rows.filter { it.time in (now - 7L * 24 * 3600000)..now }.takeLast(30)
    }

    fun read(prune: Boolean = true):List<Turn> {
        val raw = prefs.getString("archive",null) ?: return emptyList()
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        val rows = JSONArray(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))

        return recent(List(rows.length()) {
            val row = rows.getJSONArray(it)
            Turn(row.getString(0),row.getString(1),row.getLong(2))
        }).also {
            if(prune && it.size != rows.length()) write(it)
        }
    }
    private fun write(entries:List<Turn>) {
        if(entries.isEmpty()) return clear()
        val data = JSONArray()
        entries.takeLast(30).forEach { data.put(JSONArray().put(it.question).put(it.answer).put(it.time)) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        check(cipher.iv.size == 12)
        val bytes = cipher.iv + cipher.doFinal(data.toString().toByteArray())
        // Keep the Boolean result of commit() to report failed writes.
        check(prefs.edit().putString("archive",Base64.encodeToString(bytes, Base64.NO_WRAP)).commit())
    }
}
