package vn.jovi.assistant

/** Dimensions of the chat pane after applying the keyboard and system insets. */
internal data class ChatPresentation(
    val compact: Boolean,
    val showHeader: Boolean,
    val pinOptions: Boolean,
    val showDisclaimer: Boolean,
    val draftLines: Int
) {
    companion object {
        fun forPane(widthDp: Float, heightDp: Float, fontScale: Float, typing: Boolean): ChatPresentation {
            val scale = fontScale.coerceAtLeast(1f)
            val height = heightDp / scale
            return ChatPresentation(
                compact = widthDp / scale < 360f || height < 360f,
                showHeader = !typing || height >= 150f,
                pinOptions = height >= 320f && (!typing || height >= 460f),
                showDisclaimer = !typing && height >= 400f,
                draftLines = when {
                    height < 220f -> 1
                    height < 410f -> 2
                    else -> 4
                }
            )
        }
    }
}

/** Monotonic elapsed time, never a prediction of how long generation will take. */
internal fun elapsedLabel(elapsedMillis: Long): String {
    val seconds = elapsedMillis.coerceAtLeast(0L) / 1_000L
    return (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
}
