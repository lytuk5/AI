package vn.jovi.assistant

import android.content.Context
import androidx.core.content.edit
import java.text.Normalizer

/** Personal names stay local. A display name is never an executable command. */
data class AssistantProfile(
    val assistant:String = "Jovi", val owner:String = "",
    val style:Int = 0, val theme:Int = 0, val accent:Int = 0, val avatar:Int = 0,
    val reduceMotion:Boolean = false, val keepHistory:Boolean = false,
    val ready:Boolean = false
) {
    fun greeting(vi:Boolean):String {
        val who = if (owner.isNotBlank()) ", $owner" else ""
        return if (vi) "Xin chào$who" else "Hello$who"
    }

    fun introduce(vi:Boolean):String {
        if (!vi) return greeting(false) + "! I’m $assistant, your personal assistant."
        val pronoun = listOf("Mình", "Tớ", "Em", "Tôi")[style]
        val other = listOf("bạn", "cậu", "anh chị", "bạn")[style]
        return greeting(true) + "! $pronoun là $assistant, trợ lý của $other."
    }

    fun save(c:Context):AssistantProfile {
        val safe = copy(assistant = clean(assistant).ifBlank { "Jovi" }, owner = clean(owner), ready = true)
        with(safe) {
            c.getSharedPreferences(FILE, 0).edit {
                putString("name",assistant).putString("owner",owner).putInt("style",style)
                .putInt("theme",theme).putInt("accent",accent).putInt("avatar",avatar)
                .putBoolean("motion",reduceMotion).putBoolean("history",keepHistory)
                .putBoolean("ready",true)
            }
        }
        return safe
    }

    companion object {
        private const val FILE = "assistant_profile"
        private val accepted = Regex("""[\p{L}\p{M}\p{Nd} .’'\-]+""")
        @JvmStatic fun clean(text:String):String {
            val value = Normalizer.normalize(text.trim().replace(Regex(" +"), " "), Normalizer.Form.NFC)
            return value.takeIf { it.length in 1..32 && accepted.matches(it) && it.any(Char::isLetter) &&
                !SensitiveData.privateQuery(it) } ?: ""
        }
        @JvmStatic fun read(c:Context):AssistantProfile = with(c.getSharedPreferences(FILE,0)) {
            AssistantProfile(
                getString("name","Jovi") ?: "Jovi", getString("owner","") ?: "",
                getInt("style",0).coerceIn(0,3), getInt("theme",0).coerceIn(0,2),
                getInt("accent",0).coerceIn(0,2), getInt("avatar",0).coerceIn(0,3),
                getBoolean("motion",false), getBoolean("history",false), getBoolean("ready",false)
            )
        }
        @JvmStatic fun name(c:Context):String = c.getSharedPreferences(FILE,0).getString("name","Jovi") ?: "Jovi"
        @JvmStatic fun intro(c:Context):String = read(c).introduce(c.resources.configuration.locales[0].language=="vi")
    }
}
