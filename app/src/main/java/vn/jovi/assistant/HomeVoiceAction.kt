package vn.jovi.assistant

/** A stale stop tap must never start a new recording after the UI has changed. */
internal enum class HomeVoiceAction {
    IGNORE, START, INTERRUPT, STOP;

    companion object {
        @JvmStatic
        fun resolve(displayed: String, page: Int, current: String, currentPage: Int): HomeVoiceAction {
            if (page != currentPage || displayed != current || (page != 0 && page != 1 && page != 6)) return IGNORE
            return when (current) {
                "idle" -> START
                "speaking" -> INTERRUPT
                "preparing", "listening", "recognizing", "thinking" -> STOP
                else -> IGNORE
            }
        }
    }
}
