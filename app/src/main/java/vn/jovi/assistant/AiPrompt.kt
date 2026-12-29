package vn.jovi.assistant

internal data class AiExchange(
    val question: String, val answer: String, val capped: Boolean = false,
    val useAsContext: Boolean = true
) {
    override fun toString() = "AiExchange[redacted]"
}
internal class PromptLimit : Exception()

internal object AiPrompt {
    const val MAX_CHARS = 800
    const val MAX_PAIRS = 4
    const val MAX_INPUT = 768
    const val MAX_OUTPUT = 256
    private const val NEXT = "<|im_start|>assistant\n<think>\n\n</think>\n\n"
    private val tags = Regex("</?think>|</?tool_call>|</?tool_response>", RegexOption.IGNORE_CASE)
    private val controls = Regex("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f\\u202a-\\u202e\\u2066-\\u2069]")
    private fun clean(text: String) = text.replace(controls, " ")
        .replace("<|", "＜|").replace("|>", "|＞").replace(tags, " ").trim()

    // Match the pinned Qwen3 tokenizer. Never expose a generated role, tool call,
    // reasoning delimiter, or an out-of-vocabulary padding ID to the decoder.
    fun isControlToken(token: Int): Boolean = token !in 0 until 151643
    fun isEndToken(token: Int): Boolean = token == 151645 || token == 151643

    fun visible(text: String) = text.replace(controls, "").trimStart()
    // Drop a duplicated final period in plain prose. Keep ellipses and code intact.
    fun complete(text: String): String {
        val reply = visible(text).trimEnd()
        return if (reply.length >= 3 && reply.endsWith("..") && reply[reply.length - 3].isLetter()
            && '\n' !in reply && '`' !in reply) reply.dropLast(1) else reply
    }
    private val visibleInput = Regex("""[^\p{C}\p{Z}\p{M}]""")
    fun hasQuestion(text: String) = text.length <= MAX_CHARS && visibleInput.containsMatchIn(clean(text))

    fun capabilityReply(question: String, vi: Boolean, assistant: String = "Jovi"): String? =
        OfflineReplies.reply(clean(question), vi, assistant = assistant)

    // Keep displayed turns available for editing, but never restore them to a prompt
    // after the user has switched context off, even if no standalone question was sent.
    fun forgetContext(history: List<AiExchange>) = history.map {
        if (it.useAsContext) it.copy(useAsContext = false) else it
    }

    fun contextAllowed(text: String) = !SensitiveData.protectedContent(text) &&
        !SensitiveData.privateAnswer(text)

    // TTS removes formatting. Check both forms before exposing text to an installed engine.
    fun speechText(turn: AiExchange): String? {
        if (!contextAllowed(turn.question) || !contextAllowed(turn.answer)) return null
        return turn.answer.replace("**", "").takeIf { it.isNotBlank() && contextAllowed(it) }
    }

    fun record(history: List<AiExchange>, reply: AiExchange, remember: Boolean): List<AiExchange> {
        val keep = remember && reply.useAsContext &&
            contextAllowed(reply.question) && contextAllowed(reply.answer)
        return history.takeLast(19) + reply.copy(useAsContext = keep)
    }

    fun tokens(
        history: List<AiExchange>, question: String, vi: Boolean,
        contextBudget: Int = MAX_INPUT, encode: (String) -> IntArray
    ): IntArray {
        require(contextBudget in 1..MAX_INPUT)
        if (!hasQuestion(question)) throw PromptLimit()
        val instruction = if (vi)
            "Bạn là trợ lý AI ngoại tuyến. Trả lời ngắn gọn bằng tiếng Việt, trừ khi người dùng yêu cầu ngôn ngữ khác. Dựa vào hội thoại đã cho, hỏi lại nếu thiếu ngữ cảnh. Bạn chỉ tạo văn bản. Đừng nói đã thao tác trên điện thoại, tra mạng hay đọc dữ liệu trực tiếp. Nếu không biết, hãy nói rõ."
        else "You are an offline AI. Answer briefly in English unless asked for another language. Use the supplied conversation. Ask for missing context. You only generate text. Never claim to operate the phone, browse the web or know live data. Say when unsure."
        fun message(role: String, text: String) = "<|im_start|>$role\n" + clean(text) + "<|im_end|>\n"
        val prefix = message("system", instruction)
        val last = message("user",question) + NEXT
        // A standalone turn is a boundary even after context is enabled again.
        val pairs = history.takeLast(MAX_PAIRS).takeLastWhile { it.useAsContext }
            .map { message("user", it.question) + message("assistant", it.answer) }
        for (i in 0..pairs.size) {
            val ids = encode(prefix + pairs.drop(i).joinToString("") + last)
            val limit = if (i == pairs.size) MAX_INPUT else contextBudget
            if (ids.size in 1..limit) return ids
            // These discarded attempts can contain more context than the
            // final prompt. Wipe them as well as the accepted decoder input.
            ids.fill(0)
        }
        throw PromptLimit()
    }

    fun repeated(text: String): Boolean = repeatedSuffix(text) > 0

    fun repeatedSuffix(text: CharSequence): Int {
        if (text.length < 60) return 0
        for (length in 8..minOf(140,text.length/3)) {
            val offset = text.length-length
            if (text.regionMatches(offset,text,offset-length,length) &&
                text.regionMatches(offset,text,offset-length*2,length)) return length
        }
        return 0
    }
}
