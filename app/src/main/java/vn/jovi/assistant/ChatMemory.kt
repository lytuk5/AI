package vn.jovi.assistant

import java.text.Normalizer

/** Only items entered in the dedicated editor are eligible. Never derive a memory from chat. */
internal enum class MemoryKind(val limit: Int) { NAME(32), PREFERENCE(120), FACT(120), HABIT(120) }

internal data class MemoryItem(val kind: MemoryKind, val text: String) {
    override fun toString() = "MemoryItem[redacted]"
}

internal data class ChatMemory(
    val enabled: Boolean = false,
    val items: List<MemoryItem> = emptyList(),
    // Authenticated records excluded by a newer privacy policy. Do not rewrite them silently.
    val hidden: Int = 0
) {
    init {
        require(hidden in 0..LIMIT && items.size <= LIMIT - hidden)
        require(enabled || (items.isEmpty() && hidden == 0))
        require(items.count { it.kind == MemoryKind.NAME } <= 1)
        require(items.all { clean(it.kind, it.text) == it.text })
        require(items.distinctBy { it.kind to it.text.lowercase() }.size == items.size)
    }

    override fun toString() = "ChatMemory[redacted]"
    val total get() = items.size + hidden
    val name get() = items.firstOrNull { it.kind == MemoryKind.NAME }?.text

    fun save(index: Int?, kind: MemoryKind, input: String): ChatMemory? {
        if (!enabled || (index != null && index !in items.indices)) return null
        if (index == null && total >= LIMIT) return null
        val value = clean(kind, input) ?: return null
        if (items.withIndex().any { (i, item) ->
                i != index && item.kind == kind && (kind == MemoryKind.NAME || item.text.equals(value, true))
            }) return null
        val edit = MemoryItem(kind, value)
        return copy(items = items.toMutableList().apply {
            if (index == null) add(edit) else set(index, edit)
        })
    }

    fun delete(index: Int): ChatMemory? =
        if (enabled && index in items.indices) copy(items = items.toMutableList().apply { removeAt(index) })
        else null

    companion object {
        const val LIMIT = 12
        private val unsafe = Regex(
            """\b(?:pin|token|secret|password|passport|address|medical|diagnosis|account|""" +
                """ngay sinh|benh an|dia chi|so the|ho chieu|tai khoan|bi mat|ma pin|ma so|ma otp|""" +
                """ma xac nhan|ngan hang|ma sinh vien|so dien thoai|suc khoe|vi tri|cccd|cmnd)\b"""
        )
        private val allowed = Regex("""[\p{L}\p{M}\p{Nd} ,.'’!?()+\-]+""")
        private val number = Regex("""(?:\p{Nd}[^\p{Nd}\p{L}]*){4}""")

        fun clean(kind: MemoryKind, raw: String): String? {
            if (raw.length > kind.limit) return null
            val text = Normalizer.normalize(raw, Normalizer.Form.NFKC).trim().replace(Regex(" +"), " ")
            if (text.length !in 1..kind.limit || !allowed.matches(text) || !text.any(Char::isLetter)) return null
            if (SensitiveData.privateQuery(text) || number.containsMatchIn(text) ||
                unsafe.containsMatchIn(CommandParser.foldAccents(text.lowercase()))) return null
            if (kind == MemoryKind.NAME &&
                (text.any(Char::isDigit) || AssistantProfile.clean(text) != text)) return null
            return text
        }
    }
}
