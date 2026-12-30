package vn.jovi.assistant

/** Kept outside AiExchange, read-aloud and the chat archive. The cursor only lives in the visible reply. */
internal class MemoryReply private constructor(
    val question: String,
    val answer: String,
    private val query: MemoryQuery,
    private val index: Int
) {
    companion object {
        private val more = Regex("""(?:goi y khac|them mot goi y|another idea|another suggestion|one more idea)""")

        fun respond(question: String, memory: ChatMemory?, vi: Boolean, previous: MemoryReply?): MemoryReply? {
            val query = if (previous != null && previous.query.suggestion && question.length <= 64 &&
                more.matches(MemoryQuery.key(question))) previous.query else MemoryQuery.parse(question) ?: return null
            val index = if (query.suggestion && previous?.query == query) previous.index + 1 else 0
            val answer = query.reply(memory, vi, index) ?: return null
            // A save/delete instruction can contain sensitive text. Do not echo or retain it.
            return MemoryReply(if (query == MemoryQuery.EDIT) "" else question, answer, query, index)
        }
    }
}

internal enum class MemoryQuery(val suggestion: Boolean = false) {
    NAME, PREFERENCES, FACTS, HABITS, MORNING, NOON, AFTERNOON, EVENING, ALL, GREETING,
    IDEAS(true), HABIT_IDEAS(true), PLAN(true), EDIT;

    companion object {
        private const val ME = "(?:toi|minh|tui)"
        private const val MINE = "(?: (?:cua )?$ME)?"
        private val names = Regex("""(?:(?:ban (?:co )?nho )?(?:$ME ten (?:la )?gi|ten (?:cua )?$ME (?:la )?gi)|what(?: is|'s|’s|s) my name|do you remember my name)""")
        private val preferences = Regex("""(?:$ME (?:hay )?thich (?:gi|lam gi)|so thich (?:cua )?$ME (?:la )?gi|(?:xem|doc) so thich da luu|what do i like(?: to do)?|what are my (?:preferences|interests)|show my (?:saved )?(?:preferences|interests))""")
        private val facts = Regex("""(?:(?:xem|hien) (?:cac )?thong tin da luu|show my (?:saved )?facts)""")
        private val habits = Regex("""(?:$ME co (?:nhung )?thoi quen (?:gi|nao)|thoi quen (?:cua )?$ME (?:la )?gi|(?:xem|hien) (?:cac )?thoi quen (?:da luu|(?:cua )?$ME)|(?:ban )?(?:co |con )?nho thoi quen (?:cua )?$ME khong|what (?:are my (?:habits|routines)|is my (?:daily )?routine)|show my (?:saved )?(?:habits|routines?))""")
        private const val WHEN = "(?:sang|trua|chieu|toi)"
        private val usual = Regex("""(?:$ME (?:thuong|hay) (?:hay )?lam gi(?: (?:vao )?(?:(?:buoi|moi) )?($WHEN))?|(?:buoi |moi )?($WHEN),? $ME (?:thuong|hay) lam gi|thoi quen (?:buoi )?($WHEN) (?:cua )?$ME (?:la )?gi|what do i usually do(?: (?:in the |at )?(morning|noon|afternoon|evening|night))?|(?:show|what is) my (morning|noon|afternoon|evening|night) routine)""")
        private val all = Regex("""(?:(?:(?:ban|jovi) )?(?:co |con |dang )?(?:ghi )?(?:nho|biet|da luu) gi ve $ME|(?:xem|hien) (?:tat ca )?(?:ghi nho|ky uc)|what do you (?:remember|know) about me|show my (?:saved )?memories)""")
        private val greeting = Regex("""(?:(?:xin )?chao|hello|hi|hey)(?: (?:ban|jovi))?""")
        private const val SUGGEST = "(?:goi y (?:hoat dong )?(?:dua )?(?:theo|tren)|len ke hoach (?:dua )?(?:theo|tren))"
        private const val ENGLISH_SUGGEST = "suggest (?:an activity|activities|ideas|a plan) (?:based on|for) my"
        private val ideas = Regex("""(?:$SUGGEST so thich$MINE|$ENGLISH_SUGGEST (?:interests|preferences))""")
        private val habitIdeas = Regex("""(?:(?:$SUGGEST|goi y (?:cach )?duy tri) thoi quen$MINE|$ENGLISH_SUGGEST (?:habits|routine)|how (?:can|do) i keep up my habits)""")
        private val plan = Regex("""(?:$SUGGEST (?:so thich va thoi quen|thoi quen va so thich)$MINE|$ENGLISH_SUGGEST (?:habits and interests|interests and habits))""")
        private val edit = Regex("""^(?:(?:(?:ban|jovi) )?(?:(?:hay |vui long )?(?:ghi nho|nho (?:rang|giup $ME)|luu (?:vao bo nho|(?:giup $ME )?(?:so thich|thoi quen|ghi nho))|(?:xoa|quen) (?:ghi nho|thoi quen|so thich))|hay nho)|(?:please )?(?:remember (?:that|my)|forget my|delete my memories|save my (?:habit|preferences?)))(?:[ ,.:!?]|$)""")
        private val suffix = Regex(""" (?:nhe|nha|please)$""")
        internal fun key(question: String) = CommandParser.foldAccents(CommandParser.command(question))
            .removePrefix("oi, ").removePrefix("oi ").replace(suffix, "")

        fun parse(question: String): MemoryQuery? {
            // Never match a recall by truncating a longer message. Edits are intercepted without echo.
            val key = key(question.take(801))
            if (edit.containsMatchIn(key) && !all.matches(key)) return EDIT
            if (question.length > 800) return null
            return when {
                names.matches(key) -> NAME
                preferences.matches(key) -> PREFERENCES
                facts.matches(key) -> FACTS
                habits.matches(key) -> HABITS
                all.matches(key) -> ALL
                greeting.matches(key) -> GREETING
                ideas.matches(key) -> IDEAS
                habitIdeas.matches(key) -> HABIT_IDEAS
                plan.matches(key) -> PLAN
                else -> {
                    val match = usual.matchEntire(key) ?: return null
                    when (match.groupValues.drop(1).firstOrNull(String::isNotEmpty)) {
                        "sang", "morning" -> MORNING
                        "trua", "noon" -> NOON
                        "chieu", "afternoon" -> AFTERNOON
                        "toi", "evening", "night" -> EVENING
                        else -> HABITS
                    }
                }
            }
        }

        // Keep meaningful tones. Plain "toi" may be a pronoun, and "chiếu" may be a verb.
        private val timeWords = mapOf(
            MORNING to Regex("""\bsáng\b"""), NOON to Regex("""\btrưa\b"""),
            AFTERNOON to Regex("""\bchiều\b"""), EVENING to Regex("""\btối\b""")
        )
        private fun matchesPeriod(period: MemoryQuery, text: String): Boolean {
            val line = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFC)
            if (timeWords.getValue(period).containsMatchIn(line)) return true
            // Only unaccented time words may use the alternate spellings below.
            val plain = line.replace("chiếu", " ").replace("tôi", " ").replace("tới", " ")
            return periods.getValue(period).containsMatchIn(CommandParser.foldAccents(plain))
        }
        private val periods by lazy {
            mapOf(
                MORNING to Regex("""\b(?:(?:buoi|moi|vao|luc) sang|sang som|morning[s]?)\b"""),
                NOON to Regex("""\b(?:trua|noon|lunchtime|midday)\b"""),
                AFTERNOON to Regex("""\b(?:(?:buoi|moi|vao|luc) chieu|afternoons?)\b"""),
                EVENING to Regex("""\b(?:(?:buoi|moi|vao|luc|an) toi|truoc khi ngu|evenings?|nights?|bedtime)\b""")
            )
        }
    }

    fun reply(memory: ChatMemory?, vi: Boolean, index: Int = 0): String? {
        fun l(v: String, e: String) = if (vi) v else e
        if (this == EDIT) return l(
            "Bạn hãy mở Ghi nhớ để tự thêm, sửa hoặc xóa từng mục. Tin nhắn này không thay đổi ghi nhớ.",
            "Open Memory to add, edit or delete an item yourself. This message did not change your memories."
        )
        if (this == GREETING) return memory?.name?.let { l("Chào $it! Hôm nay mình giúp gì cho bạn?", "Hello, $it! How can I help today?") }
        if (memory == null) return l("Mở Ghi nhớ để kiểm tra hoặc mở khóa.", "Open Memory to check or unlock it.")
        if (!memory.enabled) return l("Ghi nhớ đang tắt. Bạn có thể bật trong Ghi nhớ.", "Memory is off. You can enable it in Memory.")
        if (suggestion) return suggest(memory, vi, index)
        val saved = memory.items.filter { item ->
            when (this) {
                NAME -> item.kind == MemoryKind.NAME
                PREFERENCES -> item.kind == MemoryKind.PREFERENCE
                FACTS -> item.kind == MemoryKind.FACT
                HABITS -> item.kind == MemoryKind.HABIT
                MORNING, NOON, AFTERNOON, EVENING -> item.kind == MemoryKind.HABIT &&
                    matchesPeriod(this, item.text)
                ALL -> true
                else -> false
            }
        }
        if (saved.isEmpty()) return when (this) {
            MORNING, NOON, AFTERNOON, EVENING -> l("Chưa có thói quen nào ghi rõ buổi này. Bạn có thể thêm thời điểm trong Ghi nhớ.",
                "No saved habit mentions this time of day. You can add a time of day in Memory.")
            HABITS -> l("Bạn chưa lưu thói quen. Mở Ghi nhớ và chọn Thói quen để thêm.", "Open Memory and select Habit to save your first habit.")
            else -> l("Bạn chưa lưu mục này trong Ghi nhớ.", "You have not saved this in Memory.")
        }
        return saved.joinToString("\n") { item ->
            val label = when (item.kind) {
                MemoryKind.NAME -> l("Tên bạn chọn", "Your chosen name")
                MemoryKind.PREFERENCE -> l("Sở thích", "Interest")
                MemoryKind.FACT -> l("Thông tin", "Fact")
                MemoryKind.HABIT -> l("Thói quen", "Habit")
            }
            "$label · ${item.text}"
        }
    }

    private fun suggest(memory: ChatMemory, vi: Boolean, index: Int): String {
        fun l(v: String, e: String) = if (vi) v else e
        val habits = if (this == IDEAS) emptyList() else memory.items.filter { it.kind == MemoryKind.HABIT }
        val interests = if (this == HABIT_IDEAS) emptyList() else memory.items.filter { it.kind == MemoryKind.PREFERENCE }
        if (this != IDEAS && habits.isEmpty()) return l(
            "Bạn hãy thêm một Thói quen trong Ghi nhớ để mình gợi ý.", "Add a Habit in Memory to get a suggestion.")
        if (this != HABIT_IDEAS && interests.isEmpty()) return l(
            "Bạn hãy thêm một Sở thích trong Ghi nhớ để mình gợi ý.", "Add an Interest in Memory to get a suggestion.")
        val habit = if (habits.isEmpty()) null else habits[(index / interests.size.coerceAtLeast(1)) % habits.size].text
        val interest = if (interests.isEmpty()) null else interests[index % interests.size].text
        val topic = interest ?: requireNotNull(habit)
        val key = CommandParser.foldAccents(topic.lowercase())
        val action = when {
            Regex("""\b(?:ve tranh|ve mau|hoi hoa|painting|drawing|sketching)\b""").containsMatchIn(key) ->
                l("thử vẽ cùng một đồ vật hai lần, lần đầu chỉ dùng nét, lần sau thêm ba màu.",
                    "sketch the same object twice, first in outline and then using three colors.")
            Regex("""\b(?:tieng anh|english)\b""").containsMatchIn(key) ->
                l("chọn ba đồ vật quanh bạn, đặt một câu tiếng Anh với mỗi từ rồi đọc lại không nhìn giấy.",
                    "pick three objects nearby, make one English sentence about each and repeat them from memory.")
            Regex("""\b(?:sach|doc truyen|reading|books)\b""").containsMatchIn(key) ->
                l("đọc năm trang sách rồi kể lại ý chính bằng hai câu cho một người bạn.",
                    "read five pages and tell a friend the main idea in two sentences.")
            Regex("""\b(?:nau an|lam banh|cooking|baking)\b""").containsMatchIn(key) ->
                l("chọn ba nguyên liệu có sẵn và nghĩ ra hai cách kết hợp chúng trong bữa tiếp theo.",
                    "pick three ingredients on hand and plan two ways to combine them in your next meal.")
            Regex("""\b(?:lap trinh|viet code|coding|programming)\b""").containsMatchIn(key) ->
                l("chọn một hàm ngắn rồi viết hai ca kiểm thử, một đầu vào thông thường và một trường hợp biên.",
                    "choose a short function and write two tests, one for a typical input and one for an edge case.")
            Regex("""\b(?:di bo|chay bo|walking|running)\b""").containsMatchIn(key) ->
                l("để giày ở nơi dễ thấy và chọn trước một đoạn đường ngắn cho lần tới.",
                    "leave your shoes in sight and choose a short route for next time.")
            this == HABIT_IDEAS -> l("chọn một mốc cố định trong ngày và đánh dấu mỗi lần bạn thực hiện được.",
                "pick a consistent time of day and mark each day you follow through.")
            else -> l("với sở thích “$topic”, hãy thử một điều mới trong 15 phút và ghi lại một điều muốn khám phá tiếp.",
                "try a new aspect of “$topic” for 15 minutes and write down one thing to explore next.")
        }
        val lead = when (this) {
            HABIT_IDEAS -> l("Để duy trì “$habit”, ", "To keep up “$habit”, ")
            PLAN -> l("Sau khi hoàn thành “$habit”, ", "After “$habit”, ")
            else -> memory.name?.let { "$it, " }.orEmpty()
        }
        val hint = if (habits.size > 1 || interests.size > 1)
            l("\nHỏi “Gợi ý khác” để đổi.", "\nAsk for “Another idea” to switch.") else ""
        return lead + (if (lead.isEmpty()) action.replaceFirstChar(Char::uppercaseChar) else action) + hint
    }
}
