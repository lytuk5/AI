package vn.jovi.assistant

/** Each local route is pure text. No dispatcher, file access or web client. */
internal object ChatRouter {
    enum class Origin { CALCULATION, KNOWLEDGE, LIMIT, MODEL }
    class Decision(val origin: Origin, val text: String? = null) {
        fun record(history: List<AiExchange>, turn: AiExchange, remember: Boolean) = when (origin) {
            Origin.CALCULATION -> AiPrompt.recordCalculation(history, turn, remember)
            Origin.KNOWLEDGE, Origin.MODEL -> AiPrompt.record(history, turn, remember)
            Origin.LIMIT -> AiPrompt.record(history, turn, false)
        }
    }

    private val steps = Regex(
        """(?:(?:vay |the )?(?:tai sao|vi sao|sao) (?:lai )?(?:ra|duoc|co) (?:ket qua (?:nay|do)|so do|nhu vay|nhu the)""" +
        """|(?:hay |ban )?(?:giai thich|chi|cho (?:minh|toi) xem)(?: (?:giup )?(?:minh|toi))? (?:cach (?:tinh|lam|giai)|phep tinh|ket qua|bai toan|tung buoc|cac buoc)(?: (?:nay|do|tren|vua roi))?""" +
        """|(?:tinh|giai) (?:the nao|nhu the nao|kieu gi|tung buoc)|show (?:me )?(?:the )?steps|how did you (?:calculate|get) (?:that|this)|explain (?:the |that )?(?:result|calculation))"""
    )
    private val shortSteps = Regex("""(?:giai thich|giai thich (?:them|di|ky hon)|tai sao|vi sao|explain|why)""")

    fun route(question: String, vi: Boolean, assistant: String, history: List<AiExchange>, remember: Boolean): Decision {
        QuickAnswer.resolve(question, vi)?.let { return Decision(Origin.CALCULATION, it) }
        val safe = remember && history.isNotEmpty() && AiPrompt.contextAllowed(question)
        val recent = if (safe) history.takeLastWhile { it.skipForContext || it.useAsContext } else emptyList()
        val key = CommandParser.foldAccents(CommandParser.command(question))
        val explicit = steps.matches(key)
        if (explicit || (recent.lastOrNull()?.skipForContext == true && shortSteps.matches(key))) {
            val expression = recent.lastOrNull { it.skipForContext && QuickAnswer.resolve(it.question, vi) != null }
            if (expression != null) QuickAnswer.explain(expression.question, vi)?.let {
                return Decision(Origin.CALCULATION, it)
            }
            if (explicit) return Decision(Origin.LIMIT, if (vi)
                "Mình chưa có phép tính để giải thích. Bạn gửi lại đề bài nhé."
                else "Please send the calculation you want me to explain.")
        }
        OfflineKnowledge.answer(question, vi)?.let { return Decision(Origin.KNOWLEDGE, it) }
        val previous = recent.lastOrNull { it.useAsContext }?.answer
        if (previous != null) OfflineKnowledge.followUp(question, previous, vi)?.let {
            return Decision(Origin.KNOWLEDGE, it)
        }
        OfflineKnowledge.insufficient(question, vi)?.let { return Decision(Origin.LIMIT, it) }
        AiPrompt.capabilityReply(question, vi, assistant)?.let { return Decision(Origin.LIMIT, it) }
        return Decision(Origin.MODEL)
    }
}
