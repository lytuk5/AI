package vn.jovi.assistant

internal data class AiExchange(
    val question: String, val answer: String, val capped: Boolean = false,
    val useAsContext: Boolean = true
)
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
    fun hasQuestion(text: String) = text.length <= MAX_CHARS && clean(text).isNotBlank()

    // Small language models often promise an action or invent current weather.
    // Match direct requests only. A question about how to perform a task remains open.
    private val operation = Regex(
        """^(?:(?:jovi|please|hey jovi|hãy|giúp tôi|làm ơn|can you|could you)[,\s]+)*(?:gọi (?:điện|cho)|nhắn (?:tin|cho)|gửi (?:sms|tin nhắn|email)|đặt (?:báo thức|hẹn giờ)|bật (?:wifi|đèn pin)|tắt (?:wifi|đèn pin)|mở (?:ứng dụng|youtube|facebook|zalo)|call|dial|send (?:a )?(?:text|sms|email|message)|set (?:an? )?(?:alarm|timer)|open (?:youtube|facebook|zalo)|turn (?:off|on) (?:wifi|the flashlight))(?:\s|[.!?]|$)"""
    )
    private val current = Regex("""\b(?:hôm nay|hiện tại|lúc này|ngày mai|bây giờ|today|right now|current|tomorrow)\b""")
    private val weather = Regex("""\b(?:thời tiết|có mưa|nhiệt độ|weather|temperature|raining|rain)\b""")

    fun capabilityReply(question: String, vi: Boolean): String? {
        val q = clean(question).lowercase(java.util.Locale.ROOT)
        if (operation.containsMatchIn(q)) return if (vi)
            "Chat AI chỉ trả lời bằng văn bản. Jovi chưa thực hiện thao tác nào. Hãy quay về Trang chủ để ra lệnh."
        else "AI chat only replies with text. No action was taken. Go back to Home to give a command."
        if (q.length <= 100 && current.containsMatchIn(q) && weather.containsMatchIn(q)
            && !q.startsWith("dịch ") && !q.startsWith("translate ")) return if (vi)
            "Chat AI ngoại tuyến không có dự báo mới. Bạn có thể hỏi thời tiết trên Trang chủ khi đã bật tra cứu mạng."
        else "Offline chat has no live forecast. You can ask about the weather on Home with online search enabled."
        return null
    }

    fun tokens(
        history: List<AiExchange>, question: String, vi: Boolean, encode: (String) -> IntArray
    ): IntArray {
        if (!hasQuestion(question)) throw PromptLimit()
        val instruction = if (vi)
            "Bạn là Jovi, trợ lý AI ngoại tuyến. Luôn trả lời bằng tiếng Việt, ngắn gọn và rõ ràng. Bạn chỉ trò chuyện, không thể thao tác trên điện thoại hoặc truy cập Internet. Nếu không biết, hãy nói rõ."
        else "You are Jovi, an offline AI. Answer briefly in English. You cannot operate the phone or browse the internet. Say when you do not know."
        fun message(role: String, text: String) = "<|im_start|>$role\n" + clean(text) + "<|im_end|>\n"
        val prefix = message("system", instruction)
        val last = message("user",question) + NEXT
        // A standalone turn is a boundary even after context is enabled again.
        val pairs = history.takeLast(MAX_PAIRS).takeLastWhile { it.useAsContext }
            .map { message("user", it.question) + message("assistant", it.answer) }
        for (i in 0..pairs.size) {
            val ids = encode(prefix + pairs.drop(i).joinToString("") + last)
            if (ids.size in 1..MAX_INPUT) return ids
        }
        throw PromptLimit()
    }

    fun repeated(text: String): Boolean = repeatedSuffix(text) > 0

    fun repeatedSuffix(text: String): Int {
        if (text.length < 60) return 0
        for (length in 8..minOf(140,text.length/3)) {
            val offset = text.length-length
            if (text.regionMatches(offset,text,offset-length,length) &&
                text.regionMatches(offset,text,offset-length*2,length)) return length
        }
        return 0
    }
}
