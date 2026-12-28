package vn.jovi.assistant

internal data class AiExchange(val question: String, val answer: String, val capped: Boolean = false)
internal class PromptLimit : Exception()

internal object AiPrompt {
    const val MAX_CHARS = 800
    const val MAX_PAIRS = 4
    const val MAX_INPUT = 768
    const val MAX_OUTPUT = 256
    private const val NEXT = "<|im_start|>assistant\n<think>\n\n</think>\n\n"
    private val tags = Regex("</?think>|</?tool_call>|</?tool_response>", RegexOption.IGNORE_CASE)
    private fun clean(text: String) = text.trim().replace("\u0000", " ")
        .replace("<|", "＜|").replace("|>", "|＞").replace(tags, " ")

    fun tokens(
        history: List<AiExchange>, question: String, vi: Boolean, encode: (String) -> IntArray
    ): IntArray {
        if (question.isBlank() || question.length > MAX_CHARS) throw PromptLimit()
        val instruction = if (vi)
            "Bạn là Jovi, trợ lý AI ngoại tuyến. Luôn trả lời bằng tiếng Việt, ngắn gọn và rõ ràng. Bạn chỉ trò chuyện, không thể thao tác trên điện thoại hoặc truy cập Internet. Nếu không biết, hãy nói rõ."
        else "You are Jovi, a helpful assistant. Answer briefly in English."
        fun message(role: String, text: String) = "<|im_start|>$role\n" + clean(text) + "<|im_end|>\n"
        val prefix = message("system", instruction)
        val last = message("user",question) + NEXT
        val pairs = history.takeLast(MAX_PAIRS).map { message("user", it.question) + message("assistant",it.answer) }
        for (i in 0..pairs.size) {
            val ids = encode(prefix + pairs.drop(i).joinToString("") + last)
            if (ids.size in 1..MAX_INPUT) return ids
        }
        throw PromptLimit()
    }

    fun repeated(text: String): Boolean {
        if (text.length < 60) return false
        for (length in 8..minOf(140,text.length/3)) {
            val offset = text.length-length
            if (text.regionMatches(offset,text,offset-length,length) &&
                text.regionMatches(offset,text,offset-length*2,length)) return true
        }
        return false
    }
}
