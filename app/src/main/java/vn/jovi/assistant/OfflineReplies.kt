package vn.jovi.assistant

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text-only answers for requests Qwen cannot fulfil. Never dispatch a command or a lookup. */
internal object OfflineReplies {
    private const val ME = "(?:minh|toi|tui|to|em|anh|chi)"
    private const val HELP = "(?:cho|giup|gium|dum|ho) $ME"
    private val lead = Regex(
        """^(?:(?:hey jovi|jovi(?: oi)?|oi|ban oi|hay|vui long|lam on|giup $ME|(?:ban |cau )?co the|please|(?:can|could|would) you)[, !:]+){1,5}"""
    )
    private val tail = Regex("""(?:,? (?:$HELP|nhe|nha|voi|di|duoc khong|for me|please)){1,3}$""")
    private val discussion = Regex(
        """^(?:dich|viet|soan|dat cau|lam tho|ke|ta|mo ta|giai thich|huong dan|cach|lam sao|lam the nao|tai sao|vi sao|phan tich|so sanh|neu|translate|write|draft|tell me a|explain|how (?:to|does|do|can i|would i)|why|describe|compare|if)\b"""
        + """|\b(?:la gi|nghia la|co nghia|dich sang|tieng anh|tieng viet|bang cach nao|lam sao|mat phi|ton pin|co nen|nen khong|vi du|means?|meaning|in english|in vietnamese|tutorial|example|api|sdk|code|kotlin|java|python|javascript|flutter)\b"""
    )
    private val aboutAction = Regex("""\b(?:nhu the nao|the nao|co sao khong|de lam gi|la sao|co an toan|khi nao|dung khong|co can)\b""")
    private val launch = Regex("""(?:mo|vao|bat|open|launch|start) (?:$HELP )?(?:the )?(.+)""")
    private val otherApps = setOf("maps", "google map", "camera", "may anh", "cai dat", "settings",
        "gmail", "chrome", "google chrome", "tin nhan", "messages", "danh ba", "contacts")
    private val action = Regex(
        """^(?:goi (?:dien|cho|video)|nhan (?:tin|cho)|gui (?:sms|tin nhan|email)|doc (?:tin nhan|thong bao)"""
        + """|dat (?:bao thuc|hen gio|loi nhac|lich nhac)|hen (?:gio|bao thuc)|tao (?:loi nhac|lich nhac)"""
        + """|(?:bat|tat) (?:wi[ ‑-]?fi|den pin|bluetooth|du lieu di dong)|(?:chi|dan|tim) duong (?:di |den |toi )"""
        + """|send (?:an? )?(?:text|sms|email|message)|read (?:my )?(?:messages|notifications)"""
        + """|(?:set|start) (?:an? )?(?:alarm|timer|reminder)|remind me (?:to|at|in|tomorrow)"""
        + """|navigate to|turn (?:off|on) (?:the )?(?:wi[ ‑-]?fi|flashlight|bluetooth))\b"""
    )
    // Keep accents for homophones such as "nhạc tôi yêu", "gợi ý", and "gói hàng".
    private val remind = Regex("""^(?:nhắc|nhac) (?:tôi|mình|tớ|toi|minh|to|em) (?!cách |cach |công thức |cong thuc |định nghĩa |dinh nghia )""")
    private val dial = Regex("""(?:gọi|goi|call|dial) (?:\+?[\d ()-]+|[\p{L}'’-]+(?: [\p{L}'’-]+){0,3})""")
    private val notContact = Regex(
        """^(?:goi (?:ten|ham|bien|thu tuc|von|toi la|minh la|y|la|mon)|call (?:a|an|the|by|me|it|this|of|stack|function|method|center|back|to action))\b"""
    )

    private fun operation(raw: String, request: String): Boolean {
        if (aboutAction.containsMatchIn(request)) return false
        val app = launch.matchEntire(request)?.groupValues?.get(1)
        if (app != null && (app in otherApps || app.startsWith("ung dung ") ||
                app.startsWith("app ") || app.startsWith("application ") || AppNames.alias(app).isNotEmpty())) return true
        // Reuse Home's whole-phrase grammar without ever calling the dispatcher.
        when (DeviceInput.parse(raw)?.kind()) {
            null, DeviceInput.Kind.VOLUME_READ, DeviceInput.Kind.BATTERY,
            DeviceInput.Kind.INVALID_DESTINATION, DeviceInput.Kind.INVALID_BRIGHTNESS,
            DeviceInput.Kind.INVALID_VOLUME -> Unit
            else -> return true
        }
        if (Regex("""^(?:(?:toi|minh|tui|to|em) (?:muon|can) )?(?:(?:van|chinh) (?:nho|lon|to|be)(?: lai)? (?:am luong|loa)|(?:giam|tang|tat|bat|chinh|ha) (?:am luong|tieng|che do (?:im lang|rung|khong lam phien)|bluetooth|den pin|wi[ -]?fi)|(?:turn|switch) (?:the )?(?:volume|sound) (?:up|down|off|on))\b""").containsMatchIn(request)) return true
        if (action.containsMatchIn(request) || remind.containsMatchIn(raw)) return true
        return dial.matches(raw) && !notContact.containsMatchIn(request)
    }

    private val recent = Regex(
        """\b(?:hom nay|hien tai|hien nay|duong nhiem|luc nay|ngay mai|ngay kia|ngay mot|mai|bay gio|(?:sang|trua|chieu|toi|dem) nay|tuan nay|tuan sau|thang nay|nam nay|moi nhat|today|tonight|now|current(?:ly)?|tomorrow|this week|this year|latest|live)\b"""
    )
    // Reuse Home's bilingual weather parser, narrowing it to forecast questions in chat.
    private val forecast = Regex(
        """^(?:du bao mua|(?:du bao )?thoi tiet|weather|forecast (?:in|for)|nhiet do (?:o|tai)|temperature in)\b"""
        + """|\b(?:troi (?:co )?mua|co mua (?:o|tai|khong)|may do|bao nhieu do|will it rain|is it raining"""
        + """|the weather|the temperature in|weather forecast|chance of rain|how (?:hot|cold) is it)\b"""
    )
    private val aboutWeather = Regex(
        """\b(?:anh huong|khac|hoat dong|trong van hoc|trung binh|affects?|measured|average|balloons?|idiom)\b"""
    )
    private val liveTopic = Regex(
        """\b(?:gia vang|t[yi] gia|t[yi] so tran|ket qua tran|doi nao (?:se |da )?thang|(?:ai|doi nao) (?:vo dich|ghi ban)|who (?:won|wins)|live score|match score|gia (?:usd|bitcoin|xang|dau|co phieu)|tin tuc|tin moi|ket qua xo so|news|exchange rates?|(?:gold|bitcoin|stock|oil) prices?|price of (?:gold|bitcoin|oil)""" +
            """|tong thong|thu tuong|chu tich nuoc|prime minister|president|lai suat|interest rates?|bang xep hang|lich thi dau|lich bay|gia ve|gia dien|chi so aqi|air quality)\b"""
    )
    private val quote = Regex(
        """(?:gia (?:vang|bitcoin|xang|dau|co phieu|usd)|t[yi] gia)(?: [a-z0-9]+){0,6} (?:bao nhieu|may)(?: [a-z0-9]+){0,4}""" +
            """|(?:doi )?(?:\d+(?:[.,]\d+)? )?(?:usd|eur|vnd|yen|do la|bitcoin|btc) (?:bang |sang |ra )?(?:bao nhieu )?(?:vnd|usd|eur|tien viet|dong|do la|yen)""" +
            """|(?:how much is |convert )?\d+(?:\.\d+)? (?:usd|eur|vnd|btc) (?:in|to) (?:usd|eur|vnd|btc)"""
    )

    fun reply(question: String, vi: Boolean, now: LocalDateTime = LocalDateTime.now(),
              assistant: String = "Jovi"): String? {
        val speech = CommandParser.command(question)
        // Require an explicit address so "Mây có màu gì?" stays a question about clouds.
        val name = Regex.escape(CommandParser.foldAccents(assistant.lowercase(Locale.ROOT)))
        val address = Regex("""^(?:hey $name|$name oi|$name(?=[,!:]))[, !:]+""")
        val offset = address.find(CommandParser.foldAccents(speech))?.value?.length ?: 0
        val original = speech.drop(offset)
        val folded = CommandParser.foldAccents(original)
        val start = lead.find(folded)?.value?.length ?: 0
        val request = folded.drop(start).replaceFirst(tail, "")
        if (request.isBlank() || request == "what is time" || request == "what's time") return null
        val local = if (request == "am luong hien tai") "âm lượng hiện tại" else SpokenQuestions.match(request)
        // Answer from the local display name even in Lite. Never put profile fields
        // into the model's instructions or infer the name from previous answers.
        if (local == "bạn là ai" || request in setOf("chao", "xin chao", "hi", "hello") ||
            QuestionRoute.greetsAssistant(original, assistant)) return if (vi)
            "Chào bạn! Mình là $assistant, trợ lý AI trên máy của bạn."
        else "Hi! I’m $assistant, your on-device AI assistant."
        if (local == "trợ giúp") return if (vi)
            "Bạn có thể hỏi giờ, ngày hoặc tính nhanh. Nạp mô hình AI để trò chuyện tự do. Để điều khiển điện thoại, hãy về Trang chủ."
        else "Ask for the time, date or a calculation. General chat requires the AI model. Go to Home to control your phone."
        if (discussion.containsMatchIn(request)) return null
        val raw = original.drop(start).take(request.length)
        if (operation(raw, request)) return if (vi)
            "Chat AI chỉ trả lời bằng văn bản. $assistant chưa thực hiện thao tác nào. Hãy quay về Trang chủ để ra lệnh."
        else "AI chat only replies with text. No action was taken. Go back to Home to give a command."

        if (request.length > 160) return null
        when (local) {
            "mấy giờ rồi" -> {
                val time = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
                return if (vi) "Theo đồng hồ trên máy, bây giờ là $time." else "Your device clock shows $time."
            }
            "hôm nay là thứ mấy" -> {
                val format = if (vi) DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.forLanguageTag("vi"))
                    else DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
                val date = now.format(format)
                return if (vi) "Theo lịch trên máy, hôm nay là $date." else "Your device shows $date."
            }
            "pin còn bao nhiêu", "âm lượng hiện tại" -> return if (vi)
                "Chat AI không đọc được trạng thái điện thoại. Bạn có thể hỏi lại ở Trang chủ."
            else "AI chat cannot read your phone's status. Ask on Home."
        }
        val current = recent.containsMatchIn(request)
        if ((current && liveTopic.containsMatchIn(request)) || quote.matches(request)) return if (vi)
            "Chat AI ngoại tuyến không có dữ liệu mới nhất. Hãy kiểm tra nguồn có ghi thời điểm cập nhật."
        else "Offline chat has no live updates. Check a source that shows when it was updated."
        if ((current || forecast.containsMatchIn(request)) && !aboutWeather.containsMatchIn(request)
                && !Regex("""\b(?:dong bang|nong chay|do soi|nuoc soi|hoa hoi|do c cua nuoc|soi o|ap suat khi quyen)\b""").containsMatchIn(request)
                && (WebSummary.weather(raw) || request.startsWith("du bao mua "))) return if (vi)
            "Chat AI ngoại tuyến không có dự báo mới. Bạn có thể hỏi thời tiết trên Trang chủ khi đã bật tra cứu mạng."
        else "Offline chat has no live forecast. You can ask about the weather on Home with online search enabled."
        return null
    }
}
