package vn.jovi.assistant

internal data class AiExchange(
    val question: String, val answer: String, val capped: Boolean = false,
    val useAsContext: Boolean = true,
    val skipForContext: Boolean = false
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
        if (it.useAsContext || it.skipForContext)
            it.copy(useAsContext = false, skipForContext = false) else it
    }

    fun contextAllowed(text: String) = !SensitiveData.protectedContent(text) &&
        !SensitiveData.privateAnswer(text)

    // TTS removes formatting. Check both forms before exposing text to an installed engine.
    fun speechText(turn: AiExchange): String? {
        if (!contextAllowed(turn.question) || !contextAllowed(turn.answer)) return null
        return turn.answer.replace("**", "").takeIf { it.isNotBlank() && contextAllowed(it) }
    }

    fun recordCalculation(history: List<AiExchange>, reply: AiExchange, remember: Boolean): List<AiExchange> {
        // A local calculation is displayed but never forwarded. Only a safe calculation
        // with memory enabled can bridge two chat turns.
        val skip = remember && reply.useAsContext && contextAllowed(reply.question) && contextAllowed(reply.answer)
        return history.takeLast(19) + reply.copy(useAsContext = false, skipForContext = skip)
    }

    fun record(history: List<AiExchange>, reply: AiExchange, remember: Boolean): List<AiExchange> {
        val keep = remember && reply.useAsContext &&
            contextAllowed(reply.question) && contextAllowed(reply.answer)
        return history.takeLast(19) + reply.copy(useAsContext = keep, skipForContext = false)
    }

    // An unaccented imperative can be mistaken for the country name "Việt".
    // Limit substitutions to a recognized writing instruction, before any free text.
    private val writingRequest = Regex(
        """^(?:(?:hãy|hay) )?(?:viet|viết) (?:(?:mot|một|1) )?""" +
            """(cau chuc|loi chuc|câu chúc|lời chúc|bai tho|bài thơ|doan van|đoạn văn|buc thu|bức thư|email|truyen ngan|truyện ngắn)""" +
            """(?=[\s.,!?:]|$)""", RegexOption.IGNORE_CASE
    )
    private val occasion = Regex("""^ (?:mung )?(sinh nhat|nam moi|giang sinh|tot nghiep)(?=[\s.,!?:]|$)""", RegexOption.IGNORE_CASE)
    private val writingForms = mapOf(
        "cau chuc" to "câu chúc", "loi chuc" to "lời chúc", "bai tho" to "bài thơ",
        "doan van" to "đoạn văn", "buc thu" to "bức thư", "truyen ngan" to "truyện ngắn",
        "sinh nhat" to "sinh nhật", "nam moi" to "năm mới", "giang sinh" to "Giáng sinh",
        "tot nghiep" to "tốt nghiệp"
    )

    internal fun writingPrompt(question: String): String? {
        val match = writingRequest.find(question) ?: return null
        val type = match.groupValues[1].lowercase()
        val form = writingForms[type] ?: type
        val rest = question.substring(match.value.length)
        val date = if (form.endsWith("chúc")) occasion.find(rest) else null
        val tail = if (date == null) rest else " mừng " +
            writingForms.getValue(date.groupValues[1].lowercase()) + rest.substring(date.value.length)
        return "Viết một $form$tail"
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
        // Only fixed topic labels survive outside the most recent four turns.
        // Never promote the user's prose or generated text to the system role.
        val writing = if (vi) writingPrompt(question) else null
        // Keep prior turns when an instruction refers to an earlier recipient or topic.
        val standalone = writing != null && Regex(
            """Viết một (?:câu|lời) chúc mừng (?:sinh nhật|năm mới|Giáng sinh|tốt nghiệp)[.!]?"""
        ).matches(writing)
        val usable = if (standalone) emptyList() else history.takeLastWhile { it.useAsContext || it.skipForContext }.filter { it.useAsContext }
        val digest = if (contextAllowed(question)) TopicSummary.of(usable.dropLast(MAX_PAIRS.coerceAtMost(usable.size)), vi) else ""
        val evidence = OfflineReference.retrieve(question, usable.lastOrNull()?.answer, vi)
        val reference = if (evidence == null) "" else if (vi)
            "\nChỉ diễn giải dữ kiện sau. Nếu thiếu căn cứ, nói rõ. Không tự thêm số liệu hoặc nguồn.\n$evidence"
        else "\nExplain only the following reference. Say when unsupported. Do not add figures or sources.\n$evidence"
        val prefix = message("system", instruction + reference)
        val last = message("user", writing ?: question) + NEXT
        val pairs = usable.takeLast(MAX_PAIRS)
            .map { message("user", it.question) + message("assistant", it.answer) }
        for (i in 0..pairs.size) {
            val tail = pairs.drop(i).joinToString("") + last
            // Drop the topic hint before dropping any recent messages.
            if (i == 0 && digest.isNotEmpty() && evidence == null) {
                val enriched = encode(message("system", instruction + digest) + tail)
                if (enriched.size in 1..contextBudget) return enriched
                enriched.fill(0)
            }
            val ids = encode(prefix + tail)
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
