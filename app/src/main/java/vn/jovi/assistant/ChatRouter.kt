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
    private fun isRevision(key: String) = QuickAnswer.needsBase(key) || QuantityConversion.needsSource(key)

    private fun revise(question: String, original: String) = QuickAnswer.replaceRate(question, original)
        ?: QuantityConversion.followUp(question, original)

    // Recover only an eligible question, never text supplied by the generator.
    // A revision changes a single parameter of the original calculation.
    private fun lastCalculation(recent: List<AiExchange>, vi: Boolean, crossingTopics: Boolean): String? {
        var revision: String? = null
        for (item in recent.asReversed()) {
            if (!item.skipForContext) {
                if (vi && OfflineKnowledge.isGrounded(item.answer) && QuantityConversion.solve(item.question) != null)
                    return if (revision == null) item.question else revise(revision, item.question)
                if (!crossingTopics || revision != null) return null
                continue
            }
            val key = CommandParser.foldAccents(CommandParser.command(item.question))
            if (steps.matches(key) || shortSteps.matches(key)) continue
            if (vi && isRevision(key)) {
                if (revision == null) revision = item.question
                continue
            }
            return if (revision == null) item.question else revise(revision, item.question)
        }
        return null
    }

    fun route(question: String, vi: Boolean, assistant: String, history: List<AiExchange>, remember: Boolean): Decision {
        QuickAnswer.resolve(question, vi)?.let { return Decision(Origin.CALCULATION, it) }
        OfflineKnowledge.answer(question, vi)?.let { return Decision(Origin.KNOWLEDGE, it) }
        if (vi) QuantityConversion.solve(question)?.let { return Decision(Origin.CALCULATION, it) }
        val recent = if (remember && history.isNotEmpty() && AiPrompt.contextAllowed(question))
            AiPrompt.recent(history) else emptyList()
        val key = CommandParser.foldAccents(CommandParser.command(question))
        if (vi && isRevision(key)) {
            val prior = lastCalculation(recent, true, crossingTopics = false)
            val changed = prior?.let { revise(question, it) }
            if (changed != null) (QuickAnswer.resolve(changed, true) ?: QuantityConversion.solve(changed))?.let {
                return Decision(Origin.CALCULATION, it)
            }
            return Decision(Origin.LIMIT, "Bạn gửi lại số ban đầu và phép tính hoặc đơn vị muốn đổi nhé.")
        }
        val explicit = steps.matches(key)
        if (explicit || (recent.lastOrNull()?.skipForContext == true && shortSteps.matches(key))) {
            val expression = lastCalculation(recent, vi, crossingTopics = true)
            if (expression != null) (QuickAnswer.explain(expression, vi)
                ?: if (vi) QuantityConversion.solve(expression, steps = true) else null)?.let {
                return Decision(Origin.CALCULATION, it)
            }
            if (explicit) return Decision(Origin.LIMIT, if (vi)
                "Mình chưa có phép tính để giải thích. Bạn gửi lại đề bài nhé."
                else "Please send the calculation you want me to explain.")
        }
        val previous = recent.lastOrNull { it.useAsContext }?.let { it.reference ?: it.answer }
        if (previous != null) OfflineKnowledge.followUp(question, previous, vi)?.let {
            return Decision(Origin.KNOWLEDGE, it)
        }
        OfflineKnowledge.insufficient(question, vi, previous)?.let { return Decision(Origin.LIMIT, it) }
        AiPrompt.capabilityReply(question, vi, assistant)?.let { return Decision(Origin.LIMIT, it) }
        return Decision(Origin.MODEL)
    }
}
