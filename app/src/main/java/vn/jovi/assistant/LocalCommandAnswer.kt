package vn.jovi.assistant

/**
 * Read-only answers for the command bar. Retain only one matched public fact or
 * short arithmetic expression, never an arbitrary message, transcript or model reply.
 */
internal class LocalCommandAnswer {
    private var previous: AiExchange? = null
    private var since = 0L
    private var language = false

    fun clear() {
        previous = null
        since = 0
    }

    fun resolve(input: String, vi: Boolean, now: Long): String? {
        val prior = previous?.takeIf { vi == language && now >= since && now - since < 45_000L }
        val start = since
        clear()
        if (input.length !in 1..220 || SensitiveData.privateQuery(input)) return null
        val text = input.trim()
        val q = CommandParser.command(text)
        if (q.isBlank() || CommandParser.isCancel(q) || CommandSession.negated(q)) return null
        // Accent folding makes “bây giờ” (now) look like “bảy giờ” (seven hours).
        // Leave clock questions to the device clock, even after a calculation.
        if (vi && QuestionRoute.classify(text) == QuestionRoute.TIME) return null
        val calculation = QuickAnswer.resolve(text, vi) ?: if (vi) QuantityConversion.solve(text) else null
        if (calculation != null) {
            previous = AiExchange(text, calculation, useAsContext = false, skipForContext = true)
            language = vi
            since = now
            return calculation
        }
        val fact = OfflineKnowledge.answer(text, vi)
        if (fact != null) {
            previous = AiExchange(text, fact)
            language = vi
            since = now
            return fact
        }
        if (prior == null) return null
        val decision = ChatRouter.route(text, vi, "Jovi", listOf(prior), true)
        val result = decision.text ?: return null
        if (decision.origin == ChatRouter.Origin.KNOWLEDGE && OfflineKnowledge.isGrounded(result)) {
            previous = AiExchange("", result)
        } else if (decision.origin == ChatRouter.Origin.CALCULATION) {
            val revised = if (vi) QuickAnswer.replaceRate(text, prior.question)
                ?: QuantityConversion.followUp(text, prior.question) else null
            previous = if (revised == null) prior else AiExchange(revised, result, useAsContext = false, skipForContext = true)
        } else return null
        language = vi
        since = start
        return result
    }
}
