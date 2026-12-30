package vn.jovi.assistant

/** Only the external weights are user-supplied. The graph for the split 4B
 * distribution, all configs and the matching tokenizer ship in the APK. */
internal enum class QwenProfile(
    val label: String, val directory: String, val weights: String, val bytes: Long,
    val sha256: String, val reserveMb: Int, val setupMb: Int
) {
    SMALL("0.6B", ModelPack.DIRECTORY, ModelPack.NAME, ModelPack.BYTES, ModelPack.SHA256, 0, 560),
    MEDIUM("1.7B", "qwen3-3231b522", ModelPack.NAME, 1_408_943_689L,
        "9fddc5a0a7f9c51132c376db8fe44774b17a8e42d721c4d289ade16af87da0bd", 384, 1460),
    LARGE("4B", "qwen3-ca652ef6", "model.onnx.data", 2_885_434_880L,
        "d6003acd70841b99a44ce4c21d13dc42244e3ec3b7c12d70919f9b55440bbc45", 640, 2940);

    val coldBytes get() = bytes + reserveMb * 1024L * 1024L
    val fileName get() = "Jovi-Qwen3-$label." + weights.substringAfter('.')
    fun bundled(lite: Boolean) = this == SMALL && !lite
    fun assetPath(name: String): String {
        val shared = name == "tokenizer.json" || name == "tokenizer_config.json"
        return if (this == SMALL || shared) "qwen3/$name" else "qwen3/$label/$name"
    }

    companion object {
        const val GRAPH_BYTES = 519_634L
        const val GRAPH_SHA256 = "b4547cf9327bd532cb81703cf013f958117ba5a3e5a81c7c79a33aba534ff337"
        fun parse(value: String?) = entries.firstOrNull { it.label == value } ?: SMALL
    }
}
