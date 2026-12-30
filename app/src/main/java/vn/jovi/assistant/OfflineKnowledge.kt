package vn.jovi.assistant

/**
 * Closed-world retrieval for offline chat, including Lite. A match needs both a
 * named subject and a supported relation. Unconsumed qualifiers, a second subject,
 * or competing facts disqualify a match. No input is echoed, stored or dispatched.
 */
internal object OfflineKnowledge {
    // A fact's focus is the entity the answer introduces, e.g. author → person.
    private enum class Subject(val names: String, val reference: String = "") {
        VIETNAM("viet nam|vietnam|vn", "nuoc (?:nay|do)|quoc gia (?:nay|do)|that country"),
        HANOI("(?:thanh pho |tp )?ha noi|hanoi", "(?:thanh pho|thu do) (?:nay|do)|no|that city|it"),
        STORY("(?:tac pham |truyen tho )?(?:truyen kieu|doan truong tan thanh)|the tale of kieu",
            "(?:truyen|tac pham|truyen tho) (?:nay|do)|no|the poem"),
        POET("(?:ong |nha tho |dai thi hao |thi hao )?nguyen du(?: tac gia (?:cua )?truyen kieu)?|tac gia (?:cua )?truyen kieu(?= (?:sinh|mat|qua doi|que|chao doi))",
            "ong(?: ay| do)?|nguoi (?:nay|do)|tac gia(?: nay| do)?|nha tho (?:nay|do)|he|the author"),
        NATIONAL_DAY("(?:ngay )?quoc khanh (?:cua )?(?:nuoc )?(?:viet nam|vn)|(?:ngay )?quoc khanh nuoc ta"),
        DIEN_BIEN("(?:chien dich |chien thang |tran )?dien bien phu"),
        THANG_LONG("thang long|dai la"),
        EARTH("trai dat|dia cau|(?:the )?earth", "hanh tinh (?:nay|do)|no|it"),
        SOLAR("he mat troi|thai duong he|(?:the )?solar system", "he (?:nay|do)|it"),
        WATER("nuoc(?: tinh khiet| nguyen chat| cat)?|h2o|(?:pure )?water", "nuoc do|no|it"),
        PI("so pi|hang so pi|pi|π"),
        PYTHAGORAS("dinh ly (?:pi ta go|pitago|pythagor(?:e|as))|pythagorean theorem"),
        TRIANGLE("tam giac"), RECTANGLE("hinh chu nhat"), SQUARE("hinh vuong"), CIRCLE("hinh tron|duong tron"),
        HOUR("(?:mot |1 ?)(?:gio|h)|an hour|one hour"),
        MINUTE("(?:mot |1 ?)(?:phut|min)|a minute|one minute"),
        DAY("(?:mot |1 ?)ngay|a day|one day"),
        KILOMETRE("(?:mot |1 ?)(?:km|kilomet(?:er|re)?|ki lo met|cay so)|one kilomet(?:er|re)"),
        METRE("(?:mot |1 ?)(?:m|met)|one met(?:er|re)"),
        LITRE("(?:mot |1 ?)(?:l|lit)|one lit(?:er|re)"),
        KILOGRAM("(?:mot |1 ?)(?:kg|kilogam|kilogram|ki lo gam|ky)|one kilogram"),
        CPU("cpu"), API("api"), CSS("css"), HTML("html"), HTTP("http"), URL("url");

        val entity = Regex("""\b(?:$names)\b""")
        val pronoun = if (reference.isEmpty()) null else Regex("""\b(?:$reference)\b""")
    }

    private class Fact(
        val subject: Subject, val relation: Regex, val focus: Subject,
        source: String, vietnamese: String, english: String
    ) {
        val vi = "$vietnamese\n\nNguồn: $source"
        val en = "$english\n\nSource: $source"
        fun text(vi: Boolean) = if (vi) this.vi else en
    }

    // '@' stands for exactly one entity. The remaining words must express one
    // supported relation in full, including units and measurement conditions.
    private fun fact(
        subject: Subject, relation: String, source: String, vi: String, en: String,
        focus: Subject = subject
    ) = Fact(subject, Regex(relation), focus, source, vi, en)

    // Sources are bibliographic labels, not URLs that could trigger a web lookup,
    // be read aloud as a long link or block the existing sensitive-data filter.
    // https://vietnam.gov.vn/geography-68963
    // https://vietnam.gov.vn/history-68964
    // https://vietnam.travel/place-to-go/red-river-delta/ha-noi/
    private const val GEOGRAPHY = "vietnam.gov.vn · Geography"
    private const val HISTORY = "vietnam.gov.vn · History"
    private const val DU = "Wikipedia tiếng Việt · Nguyễn Du"
    private const val KIEU = "Wikipedia tiếng Việt · Truyện Kiều"
    private const val WHEN = "(?:ngay nao|ngay may|nam nao|nam bao nhieu|khi nao|bao gio|luc nao)"
    private const val WHAT = "(?:la gi|la cai gi|nghia la gi|co nghia la gi|la nhu the nao)"
    private const val HOW_MANY = "(?:bao nhieu|bao nhieu cai|may|bao nhieu chiec)"
    private val vietnam = listOf(
        fact(Subject.VIETNAM,
            "(?:ten )?thu do (?:cua )?(?:nuoc )?@(?: (?:la |nam o )?(?:thanh pho nao|dau|gi|o dau|noi nao|ten gi))?" +
                "|(?:thanh pho nao|dau|noi nao) la thu do (?:cua )?(?:nuoc )?@|@ co thu do (?:la )?(?:gi|o dau|thanh pho nao)" +
                "|(?:what(?: is|'s) )?(?:the )?capital(?: city)? of @|what(?: is|'s) @'s capital", "Vietnam.travel · Ha Noi",
            "Thủ đô của Việt Nam là Hà Nội.", "The capital of Vietnam is Hanoi.", Subject.HANOI),
        fact(Subject.HANOI, "@ la thu do (?:cua )?(?:nuoc|quoc gia) nao|what country is @ the capital of",
            "Vietnam.travel · Ha Noi", "Hà Nội là thủ đô của Việt Nam.", "Hanoi is the capital of Vietnam.", Subject.VIETNAM),
        fact(Subject.VIETNAM,
            "(?:nuoc )?@ (?:nam |nam trong |nam trong khu vuc )?(?:thuoc |o |tai )?(?:chau(?: luc)? nao|khu vuc nao|dau)" +
                "|where is @(?: located)?|(?:which|what) continent is @ (?:on|in)", "United Nations Statistics Division · M49, South-eastern Asia",
            "Việt Nam thuộc châu Á, nằm ở khu vực Đông Nam Á.", "Vietnam is in Southeast Asia, on the continent of Asia."),
        fact(Subject.VIETNAM, "@ (?:co bien gioi|tiep giap|giap|chung bien gioi)(?: tren dat lien)? (?:voi )?(?:nhung |cac )?(?:nuoc|quoc gia) nao(?: tren dat lien)?",
            GEOGRAPHY, "Việt Nam có biên giới trên đất liền với Trung Quốc, Lào và Campuchia.",
            "Vietnam shares land borders with China, Laos and Cambodia."),
        fact(Subject.HANOI,
            "@ (?:nam )?(?:thuoc |o |tai )?(?:mien nao|vung nao|khu vuc nao|dau)(?: (?:cua |o )?(?:viet nam|vn|nuoc ta))?" +
                "|where is @(?: located)?|which part of vietnam is @ in", "Vietnam.travel · Ha Noi, Red River Delta",
            "Hà Nội thuộc miền Bắc Việt Nam, nằm ở vùng Đồng bằng sông Hồng.",
            "Hanoi is in the Red River Delta in northern Vietnam."),
        fact(Subject.NATIONAL_DAY, "@(?: (?:la |vao |dien ra vao )?(?:ngay nao|ngay may|khi nao|ngay bao nhieu|ngay may thang may))?",
            "$HISTORY · Wikipedia tiếng Việt, Quốc khánh Việt Nam",
            "Quốc khánh Việt Nam là ngày 2 tháng 9, kỷ niệm ngày Chủ tịch Hồ Chí Minh đọc Tuyên ngôn Độc lập năm 1945.",
            "Vietnam celebrates National Day on 2 September, marking Hồ Chí Minh’s reading of the Declaration of Independence in 1945."),
        fact(Subject.VIETNAM, "ai (?:da )?doc (?:ban )?tuyen ngon doc lap (?:cua )?(?:nuoc )?@(?: (?:vao )?nam 1945)?" +
            "|(?:chu tich ho chi minh |bac ho )?doc (?:ban )?tuyen ngon doc lap (?:cua )?@ (?:vao )?$WHEN",
            "$HISTORY · Wikipedia tiếng Việt, Quốc khánh Việt Nam",
            "Ngày 2 tháng 9 năm 1945, Chủ tịch Hồ Chí Minh đọc Tuyên ngôn Độc lập tại Quảng trường Ba Đình, Hà Nội.",
            "On 2 September 1945, Hồ Chí Minh read the Declaration of Independence at Ba Đình Square in Hanoi."),
        fact(Subject.DIEN_BIEN, "@ (?:bat dau |ket thuc |dien ra |toan thang )?(?:vao )?$WHEN|@ keo dai bao lau",
            "Wikipedia tiếng Việt · Chiến dịch Điện Biên Phủ",
            "Chiến dịch Điện Biên Phủ bắt đầu ngày 13 tháng 3 và kết thúc thắng lợi ngày 7 tháng 5 năm 1954, kéo dài 56 ngày đêm.",
            "The Điện Biên Phủ campaign began on 13 March and ended on 7 May 1954, lasting 56 days and nights."),
        fact(Subject.THANG_LONG,
            "(?:ai|vua nao) (?:da )?(?:doi|chuyen) do (?:tu hoa lu )?(?:ve|den|ra) @|(?:vua )?(?:ly thai to|ly cong uan) doi do (?:tu hoa lu )?(?:ve|ra|den) @ (?:vao )?$WHEN",
            HISTORY, "Năm 1010, vua Lý Thái Tổ dời đô từ Hoa Lư về Đại La và đổi tên thành Thăng Long, tức Hà Nội ngày nay.",
            "In 1010, Lý Thái Tổ moved the capital from Hoa Lư to Đại La and renamed it Thăng Long, present-day Hanoi.", Subject.HANOI),
        fact(Subject.STORY,
            "(?:ai|nha tho nao) (?:la )?(?:nguoi )?(?:da )?(?:viet|sang tac|viet nen|la tac gia|tac gia)(?: cua)? @" +
                "|(?:tac gia|nguoi (?:viet|sang tac)) (?:cua )?@(?: (?:la )?ai)?|@ (?:la (?:tac pham|sang tac) )?(?:cua|do) ai(?: viet| sang tac)?" +
                "|who (?:wrote|is the author of) @", KIEU,
            "Nguyễn Du là tác giả Truyện Kiều, còn có tên là Đoạn trường tân thanh.",
            "Nguyễn Du wrote The Tale of Kiều, also known as Đoạn trường tân thanh.", Subject.POET),
        fact(Subject.STORY, "@ (?:co|gom|dai) $HOW_MANY (?:cau(?: tho)?|dong tho)|@ (?:duoc )?(?:viet )?(?:theo |bang |thuoc )?the (?:tho )?(?:gi|nao)|@ $WHAT",
            KIEU, "Truyện Kiều là truyện thơ chữ Nôm gồm 3.254 câu lục bát của Nguyễn Du.",
            "The Tale of Kiều is a narrative poem by Nguyễn Du in chữ Nôm, with 3,254 lines of lục bát verse."),
        fact(Subject.POET, "@ (?:la ai|la tac gia (?:cua )?(?:truyen|tac pham) nao)|who (?:is|was) @",
            KIEU, "Nguyễn Du là nhà thơ Việt Nam, tác giả Truyện Kiều.", "Nguyễn Du was a Vietnamese poet who wrote The Tale of Kiều."),
        // https://nguyendu.vn/?danhmuc=10&dai-thi-hao-nguyen-du.html
        // The lunar year is frequently used in biographies. Keep both calendars.
        fact(Subject.POET, "@ (?:duoc )?(?:sinh|sinh ra|chao doi) (?:vao )?$WHEN|(?:nam|ngay) sinh (?:cua )?@(?: la $WHEN)?|(?:when|what year) was @ born",
            "nguyendu.vn · Đại thi hào Nguyễn Du · $DU",
            "Năm sinh của Nguyễn Du thường được ghi là 1765. Ngày 23 tháng 11 năm Ất Dậu âm lịch tương ứng ngày 3 tháng 1 năm 1766 dương lịch.",
            "Nguyễn Du’s birth year is often given as 1765. His lunar birth date, the 23rd day of the 11th month of Ất Dậu, corresponds to 3 January 1766."),
        fact(Subject.POET, "@ (?:mat|qua doi|tu tran) (?:vao )?$WHEN|(?:nam|ngay) mat (?:cua )?@|when did @ die",
            DU, "Nguyễn Du mất ngày 16 tháng 9 năm 1820 tại Huế.", "Nguyễn Du died on 16 September 1820 in Huế."),
        fact(Subject.POET, "@ (?:co )?que (?:quan |goc )?(?:o |tai )?dau|que (?:quan |goc )?(?:cua )?@ (?:o |la o )?dau|where was @ from",
            DU, "Quê gốc của Nguyễn Du ở Tiên Điền, Nghi Xuân, Hà Tĩnh.", "Nguyễn Du’s family came from Tiên Điền, Nghi Xuân, Hà Tĩnh.")
    )

    // https://science.nasa.gov/earth/facts/
    // https://science.nasa.gov/solar-system/solar-system-facts/
    // https://science.nasa.gov/jupiter/jupiter-facts/
    private const val EARTH = "NASA Science · Earth Facts"
    private const val SOLAR = "NASA Science · Solar System Facts"
    // https://www.nist.gov/pml/owm/si-units-temperature
    // https://webbook.nist.gov/cgi/cbook.cgi?ID=C7732185&Mask=1
    private const val DEGREES = "(?:$HOW_MANY do(?: c| f| celsius| fahrenheit)?|nhiet do (?:bao nhieu|nao)(?: do(?: c| f)?)?)"
    private const val STANDARD = "(?:(?:o|duoi|tai|trong|voi) (?:dieu kien )?ap suat (?:khi quyen )?(?:tieu chuan|chuan|1 atm))"
    private fun temperature(verb: String, noun: String, english: String, values: String): Fact {
        val process = "(?:$verb)"
        // An unspecified boiling point as a topic is left to the model for explanation.
        val query = "@ $process (?:o |tai |khi |la |khi o )?$DEGREES|(?:o )?$DEGREES (?:thi )?@ (?:se |bat dau )?$process" +
            "|(?:nhiet do|diem) $process (?:cua )?@ (?:la )?(?:$DEGREES|bao nhieu do|may do)" +
            "|at what temperature does @ $english|what temperature does @ $english at"
        return fact(Subject.WATER, "(?:$STANDARD )?(?:$query)(?: $STANDARD)?",
            "NIST · SI Units – Temperature",
            "Ở áp suất khí quyển tiêu chuẩn (1 atm), nước tinh khiết $noun ở khoảng $values.",
            "At standard atmospheric pressure (1 atm), pure water ${english}s at approximately $values.")
    }

    private val science = listOf(
        fact(Subject.EARTH,
            "@ (?:co |co tat ca )?$HOW_MANY (?:mat trang(?: tu nhien)?|ve tinh tu nhien)(?: quay quanh)?|$HOW_MANY (?:ve tinh tu nhien|mat trang) quay quanh @" +
                "|(?:ve tinh tu nhien|mat trang) (?:duy nhat )?cua @ (?:la gi|ten la gi)|how many (?:natural satellites|moons) does @ have",
            EARTH, "Trái Đất có 1 vệ tinh tự nhiên là Mặt Trăng.", "Earth has 1 natural satellite, the Moon."),
        fact(Subject.EARTH, "@ (?:la )?(?:hanh tinh )?thu may (?:tinh )?(?:tu mat troi|trong he mat troi)|which planet from the sun is @",
            EARTH, "Trái Đất là hành tinh thứ ba tính từ Mặt Trời.", "Earth is the third planet from the Sun."),
        fact(Subject.EARTH, "@ (?:mat bao lau (?:de )?)?quay (?:mot vong |1 vong )?quanh mat troi(?: (?:trong |mat )?(?:bao lau|bao nhieu ngay))?",
            EARTH, "Trái Đất mất khoảng 365,25 ngày để quay một vòng quanh Mặt Trời.",
            "Earth takes about 365.25 days to orbit the Sun once."),
        fact(Subject.SOLAR, "@ (?:co |gom |bao gom )?(?:tat ca )?(?:$HOW_MANY|nhung|cac) hanh tinh(?: nao)?|(?:co )?$HOW_MANY hanh tinh (?:trong|thuoc) @" +
            "|(?:ke ten )?cac hanh tinh (?:trong|thuoc|cua) @|how many planets (?:are there |are )?in @",
            SOLAR, "Hệ Mặt Trời có 8 hành tinh. Tính từ Mặt Trời ra xa là Sao Thủy, Sao Kim, Trái Đất, Sao Hỏa, Sao Mộc, Sao Thổ, Sao Thiên Vương và Sao Hải Vương.",
            "The solar system has 8 planets. In order from the Sun they are Mercury, Venus, Earth, Mars, Jupiter, Saturn, Uranus and Neptune."),
        fact(Subject.SOLAR, "(?:dau la )?hanh tinh (?:nao )?(?:lon|to) nhat (?:trong |cua )?@(?: la gi| la hanh tinh nao)?|what(?: is|'s) the largest planet in @",
            "NASA Science · Jupiter Facts", "Sao Mộc là hành tinh lớn nhất trong Hệ Mặt Trời.",
            "Jupiter is the largest planet in the solar system."),
        fact(Subject.WATER,
            "cong thuc (?:hoa hoc |phan tu )?(?:cua )?@(?: $WHAT)?|@ co cong thuc (?:hoa hoc|phan tu)(?: $WHAT)?",
            "NIST Chemistry WebBook · Water", "Công thức hóa học của nước là H₂O. Mỗi phân tử nước gồm hai nguyên tử hiđrô và một nguyên tử oxy.",
            "The chemical formula for water is H₂O. Each molecule has two hydrogen atoms and one oxygen atom."),
        temperature("dong bang|dong dac|hoa da", "đóng băng", "freeze", "0°C (32°F)"),
        temperature("soi", "sôi", "boil", "100°C (212°F)")
    )

    // https://www.ibm.com/think/topics/central-processing-unit
    // https://developer.mozilla.org/en-US/docs/Glossary/{API,CSS,HTML,HTTP,URL}
    private fun acronym(subject: Subject, full: String, vi: String, en: String) = fact(
        subject,
        "(?:tu |cum tu |chu )?(?:viet tat )?@ (?:trong tieng anh )?(?:$WHAT|viet tat (?:cua |cho )?(?:tu |cum tu )?gi" +
            "|la (?:chu |tu )?viet tat (?:cua |cho )?(?:tu |cum tu )?gi|dung de lam gi|co nghia gi)(?: trong tieng anh)?" +
            "|(?:ten day du|y nghia) (?:cua )?@(?: $WHAT)?|what (?:is @|does @ (?:stand for|mean|do))",
        if (subject == Subject.CPU) "IBM Think · What is a CPU?" else "MDN Web Docs · Glossary, $subject",
        "$subject là viết tắt của $full. $vi", "$subject stands for $full. $en"
    )

    private val computing = listOf(
        acronym(Subject.CPU, "Central Processing Unit", "Đây là bộ xử lý trung tâm, thực thi các lệnh của chương trình.",
            "It executes program instructions."),
        acronym(Subject.API, "Application Programming Interface", "Đây là giao diện lập trình ứng dụng, quy định cách các phần mềm giao tiếp với nhau.",
            "An API defines how software components interact."),
        acronym(Subject.HTML, "HyperText Markup Language", "Đây là ngôn ngữ đánh dấu để mô tả cấu trúc trang web.",
            "It describes the structure of a web page."),
        acronym(Subject.CSS, "Cascading Style Sheets", "CSS quy định cách trình bày trang web, chẳng hạn màu sắc, phông chữ và bố cục.",
            "CSS controls the presentation of web pages, including colors, fonts and layout."),
        acronym(Subject.HTTP, "HyperText Transfer Protocol", "Giao thức này cho phép trao đổi tài nguyên trên web giữa máy khách và máy chủ.",
            "It is a protocol for transferring web resources between clients and servers."),
        acronym(Subject.URL, "Uniform Resource Locator", "URL cho biết địa chỉ của một tài nguyên, chẳng hạn một trang web.",
            "A URL gives the address of a resource such as a web page.")
    )

    // https://www.mathsisfun.com/{area.html,geometry/perimeter.html,numbers/pi.html,pythagoras.html}
    private fun formula(shape: Subject, area: Boolean, value: String, vi: String, en: String): Fact {
        val quantity = if (area) "dien tich" else "chu vi"
        val source = if (area) "Area of Plane Shapes" else "Perimeter"
        return fact(shape,
            "(?:(?:cong thuc |cach )(?:tinh )?|tinh )?$quantity (?:cua )?@(?: $WHAT| tinh (?:nhu )?the nao| (?:tinh )?ra sao| bang gi)?" +
                "|@ (?:co )?cong thuc (?:tinh )?$quantity (?:la gi|nhu the nao)",
            "Math is Fun · $source", "$value. $vi", "$value. $en")
    }
    private val mathematics = listOf(
        fact(Subject.PI, "@ (?:la gi|(?:co gia tri |xap xi )?(?:bang |la )?bao nhieu)|what is @", "Math is Fun · Pi",
            "π là tỉ số giữa chu vi và đường kính của một đường tròn. Giá trị gần đúng của π là 3,14159.",
            "π is a circle’s circumference divided by its diameter. It is approximately 3.14159."),
        fact(Subject.PYTHAGORAS, "@(?: $WHAT| phat bieu (?:nhu )?the nao)?|phat bieu @|what is the @",
            "Math is Fun · Pythagoras’ Theorem",
            "Trong tam giác vuông có hai cạnh góc vuông a, b và cạnh huyền c, ta có a² + b² = c².",
            "In a right triangle with legs a and b and hypotenuse c, a² + b² = c²."),
        formula(Subject.RECTANGLE, true, "S = a × b", "Diện tích hình chữ nhật bằng chiều dài nhân chiều rộng.",
            "A rectangle’s area is its length times its width."),
        formula(Subject.RECTANGLE, false, "P = 2 × (a + b)", "Cộng chiều dài và chiều rộng hình chữ nhật rồi nhân với 2.",
            "Add a rectangle’s length and width, then double that sum for the perimeter."),
        formula(Subject.SQUARE, true, "S = a²", "Diện tích hình vuông bằng bình phương độ dài cạnh a.", "A square’s area is its side length squared."),
        formula(Subject.SQUARE, false, "P = 4 × a", "Chu vi hình vuông bằng 4 lần độ dài cạnh a.", "A square’s perimeter is four times its side length."),
        formula(Subject.CIRCLE, true, "S = π × r²", "Để tính diện tích hình tròn, lấy bình phương bán kính r nhân với π.",
            "Multiply the square of the radius r by π to get a circle’s area."),
        formula(Subject.CIRCLE, false, "C = 2 × π × r", "Chu vi đường tròn bằng 2 lần π nhân với bán kính r.",
            "The circumference of a circle is twice π times its radius r."),
        formula(Subject.TRIANGLE, true, "S = a × h / 2", "Nhân độ dài đáy a của tam giác với chiều cao tương ứng h rồi chia cho 2.",
            "A triangle’s area is half its base a times the corresponding height h."),
        formula(Subject.TRIANGLE, false, "P = a + b + c", "Chu vi tam giác bằng tổng độ dài ba cạnh a, b và c.",
            "A triangle’s perimeter is the sum of its three side lengths.")
    )

    // https://physics.nist.gov/cuu/Units/outside.html
    // https://www.bipm.org/en/measurement-units/si-prefixes
    private const val NIST = "NIST · Units outside the SI"
    private const val BIPM = "BIPM · SI prefixes"
    private fun conversion(from: Subject, to: String, english: String, vi: String, en: String, source: String) = fact(
        from,
        "@ (?:bang |co |la |doi ra |tuong duong |bang khoang )?(?:bao nhieu|may) (?:$to)" +
            "|(?:co )?(?:bao nhieu|may) (?:$to) (?:trong|bang) @|how many $english (?:are there |are )?in @",
        source, vi, en
    )
    private val daily = listOf(
        conversion(Subject.HOUR, "phut|min", "minutes", "Một giờ bằng 60 phút.", "One hour is 60 minutes.", NIST),
        conversion(Subject.HOUR, "giay|s", "seconds", "Một giờ bằng 3.600 giây (60 × 60).", "One hour is 3,600 seconds (60 × 60).", NIST),
        conversion(Subject.MINUTE, "giay|s", "seconds", "Một phút bằng 60 giây.", "One minute is 60 seconds.", NIST),
        conversion(Subject.DAY, "gio|tieng|h", "hours", "Một ngày bằng 24 giờ.", "One day is 24 hours.", NIST),
        conversion(Subject.DAY, "phut|min", "minutes", "Một ngày bằng 1.440 phút (24 × 60).", "One day is 1,440 minutes (24 × 60).", NIST),
        conversion(Subject.KILOMETRE, "met|m", "met(?:er|re)s", "Một kilômét bằng 1.000 mét.", "One kilometre is 1,000 metres.", BIPM),
        conversion(Subject.METRE, "cm|centimet|xen ti met", "centimet(?:er|re)s", "Một mét bằng 100 xentimét.", "One metre is 100 centimetres.", BIPM),
        conversion(Subject.METRE, "mm|milimet|mi li met", "millimet(?:er|re)s", "Một mét bằng 1.000 milimét.", "One metre is 1,000 millimetres.", BIPM),
        conversion(Subject.LITRE, "ml|mililit|mi li lit", "millilit(?:er|re)s", "Một lít bằng 1.000 mililít.", "One litre is 1,000 millilitres.", BIPM),
        conversion(Subject.KILOGRAM, "gam|gram|g", "grams", "Một kilôgam bằng 1.000 gam.", "One kilogram is 1,000 grams.", BIPM)
    )

    private val facts = vietnam + science + computing + mathematics + daily
    private val index = facts.groupBy(Fact::subject)
    private val byAnswer = facts.flatMap { listOf(it.vi to it, it.en to it) }.toMap()
    private val leading = Regex(
        """^(?:(?:jovi(?: oi)?|oi|ban oi|cho (?:minh|toi|tui|em) (?:hoi|biet)|(?:minh|toi|tui|em) (?:muon hoi|muon biet|hoi)|hay cho biet|cho biet|xin hoi|hay|vay|the|con|please|tell me|can you tell me) )+"""
    )
    private val trailing = Regex("""(?: (?:a|ha|vay|the|nhi|nhe|nha|voi|duoc khong|please|giup (?:minh|toi|em)))+$""")
    private val punctuation = Regex("""[,:\s]+""")

    private val conflictingName = Regex("""(?:^|[\s,:])nguy[eêễ]n[,\s:]+(?:d[úùủũụưứừửữự]|đ[uúùủũụưứừửữự])(?=$|[\s,:])""")
    private fun normal(text: String, requireExactName: Boolean = true): String? {
        if (text.length !in 1..180 || '@' in text || '\n' in text || '\r' in text) return null
        val command = CommandParser.command(text)
        // Distinct names can share an unaccented spelling (e.g. Nguyễn Dữ and
        // Nguyễn Du). Reject conflicting diacritics before matching the alias.
        if (requireExactName && conflictingName.containsMatchIn(command)) return null
        val folded = CommandParser.foldAccents(command).replace("π", "pi")
        return folded.replace('’', '\'').replace("°", " do ").replace("₂", "2")
            .replace(punctuation, " ").trim().replaceFirst(leading, "").replaceFirst(trailing, "")
    }

    // Verify the entire relation for every hit. In particular, a larger quantity,
    // a negation or a different pressure must never inherit a default conversion.
    private fun retrieve(query: String, focus: Subject? = null): Fact? {
        var found: Fact? = null
        for ((subject, choices) in index) {
            val key = if (focus == null) subject.entity else {
                if (subject != focus) continue
                subject.pronoun ?: continue
            }
            val hit = key.find(query) ?: continue
            val relation = query.replaceRange(hit.range, "@")
            for (candidate in choices) {
                if (!candidate.relation.matches(relation)) continue
                if (found != null) return null
                found = candidate
            }
        }
        return found
    }

    fun answer(question: String, vi: Boolean): String? = normal(question)?.let { retrieve(it)?.text(vi) }

    fun isGrounded(answer: String): Boolean = answer in byAnswer

    private val citation = Regex(
        """(?:nguon(?: thong tin| tham khao)?(?: cua (?:cau tra loi|thong tin) (?:nay|do))?(?: la gi| o dau| tu dau| nao)?""" +
            """|ban lay (?:thong tin|du kien)(?: nay| do)? (?:o|tu) dau|ban co chac (?:chan )?khong""" +
            """|(?:what is |what's )?(?:your |the )?sources?|where did you get (?:that|this)|are you sure)"""
    )
    private val shapes = setOf(Subject.SQUARE, Subject.RECTANGLE, Subject.TRIANGLE, Subject.CIRCLE)
    private val measurement = Regex("""(dien tich|chu vi)(?: (?:thi sao|la gi|tinh the nao))?""")
    private val computingTopic = Regex("""(cpu|api|css|html|http|url)(?: thi sao)?""")
    private val omittedPerson = Regex("""(?:sinh|mat|qua doi|que)\b.*""")
    private val omittedLocation = Regex("""(?:nam o dau|thuoc (?:mien|vung|chau luc|khu vuc) nao|o dau)""")

    /** Caller is responsible for crossing neither disabled nor private turns. */
    fun followUp(question: String, previousAnswer: String, vi: Boolean): String? {
        val context = byAnswer[previousAnswer] ?: return null
        val normalized = normal(question) ?: return null
        if (citation.matches(normalized)) return context.text(vi)
        retrieve(normalized, context.focus)?.let { return it.text(vi) }
        // Ellipsis is allowed only for a compatible fact category. Never fill a
        // pronoun using a city or person merely mentioned in generated prose.
        val focus = context.focus
        if (focus in shapes) {
            val term = measurement.matchEntire(normalized)?.groupValues?.get(1) ?: return null
            return index[focus]?.singleOrNull { it.relation.matches("$term @") }?.text(vi)
        }
        if (context in computing) {
            val term = computingTopic.matchEntire(normalized)?.groupValues?.get(1) ?: return null
            return retrieve("$term la gi")?.text(vi)
        }
        val relation = normalized.removeSuffix(" thi sao")
        val implicit = when {
            focus == Subject.POET && omittedPerson.matches(relation) -> "ong $relation"
            focus == Subject.HANOI && omittedLocation.matches(relation) -> "thanh pho do $relation"
            focus == Subject.VIETNAM && omittedLocation.matches(relation) -> "nuoc do $relation"
            else -> return null
        }
        return retrieve(implicit, focus)?.text(vi)
    }

    // The generative model is still available for reasoning, explanations,
    // creative requests, programming, and topics outside these fact queries.
    private val unsupported = Regex(
        """thu do (?!la gi$)(?:cua )?.+|.+ thuoc (?:mien|chau luc) nao""" +
            """|(?:ai viet|ai la tac gia|tac gia cua) .+|.+ (?:sinh|mat) (?:vao )?(?:nam nao|nam bao nhieu|ngay nao)""" +
            """|(?:dan so|dien tich) (?:cua )?(?:viet nam|ha noi) .+""" +
            """|(?:nuoc|dau an|con) .*(?:soi|dong bang|dong dac).*(?:bao nhieu|may do).*""" +
            """|.+ (?:co|gom) (?:may|bao nhieu) (?:ve tinh|hanh tinh|mat trang).*""" +
            """|(?:what is the capital of|who wrote) .+|how many (?:natural satellites|moons|planets) .+""" +
            """|(?:.+ (?:la|do) (?:tac pham )?(?:cua )?ai (?:viet|sang tac)|ai (?:da )?sang tac .+)""" +
            """|(?:ong|ba|nguoi|tac gia|nha tho) (?:ay|do|nay) (?:la ai|que o dau|sinh o dau|ten gi)""" +
            """|(?:ngay|nam) (?:sinh|mat) (?:cua )?.+|.+ (?:sinh o dau|sinh nam may|qua doi nam nao)""" +
            """|(?:dan so|dien tich) (?:cua )?.+ (?:la )?(?:bao nhieu|may)(?: .+)?""" +
            """|(?:when (?:was .+ born|did .+ die)|what is the population of .+)"""
    )
    fun insufficient(question: String, vi: Boolean, previous: String? = null): String? {
        val normalized = normal(question, requireExactName = false) ?: return null
        if (citation.matches(normalized)) return if (vi)
            "Mình chưa có nguồn đã kiểm chứng cho câu trả lời này. Bạn gửi tài liệu hoặc nêu lại thông tin cần kiểm tra nhé."
        else "I have no verified source for that answer. Please provide a reference or specify the claim to check."
        val query = normalized.removePrefix("giai thich ").removePrefix("explain ")
        if (query != normalized && OfflineReference.retrieve(question, previous, vi) != null) return null
        if (!unsupported.matches(query)) return null
        return if (vi) "Mình chưa có đủ thông tin đã kiểm chứng trong kho ngoại tuyến để trả lời câu này."
        else "I don’t have enough verified information in the offline library to answer that question."
    }
}
