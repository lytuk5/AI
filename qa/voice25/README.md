# Kiểm tra giọng nói Jovi 4.2.0 Beta, 4.1.1 Beta, 4.0 beta, Beta 25 và 3.0

Chạy bằng Python 3.12 tại D:\AI\AI-main. Bộ thử dùng Android SDK 36 trong D:\AndroidDev cùng các mẫu PCM tổng hợp cục bộ ở work\qa13\e2e13, work\qa13\probeE và work\combo14. Các mẫu nằm ngoài Git. Trình chạy kiểm tra SHA-256 của từng nhóm và bảng câu gốc trước khi đóng gói.

## Kiểm tra trên máy tính

    python -B qa\voice25\test_run.py -v
    python -B -u qa\voice25\run.py build

Lệnh đầu kiểm tra logic bằng dữ liệu mô phỏng. Lệnh sau biên dịch, ký, xác minh và xóa APK kiểm thử tạm. Hai lệnh này không cần ADB hoặc Gradle. Có thể thêm --audio low hoặc --audio noise vào lệnh build để kiểm tra việc đóng gói âm thanh đã biến đổi.

## Jovi 4.2.0 Beta

Dùng cờ **--beta42** với APK debug 4.2.0-beta mã 57 hỗ trợ x86-64. Trình chạy kiểm tra phiên bản trước và sau khi tạo APK kiểm thử. Bên trong máy ảo, nhóm commands và focus yêu cầu Silero hoạt động. Cờ này loại trừ --beta411, --beta4 và --release. Khi bỏ toàn bộ cờ phiên bản, mặc định vẫn là bản debug 3.0.0-beta.25 mã 52 và âm thanh clean. Lệnh build chỉ tạo gói thử tạm trên máy tính, chưa kiểm tra APK Jovi đã cài.

Ví dụ dùng bản Full Universal debug trên máy ảo đã thiết lập theo mục “Chạy trên Android” bên dưới. Sau khi cài, mở ứng dụng và kiểm tra lại cấu hình thử trước khi chạy các lệnh Python.

~~~powershell
.\gradlew.bat :app:assembleDebug
$apk = 'app\build\outputs\apk\debug\app-debug.apk'
adb -s emulator-5592 install -r $apk
python -B -u qa\voice25\run.py commands --disposable --beta42 --audio clean --apk $apk
python -B -u qa\voice25\run.py commands --disposable --beta42 --audio tempo --apk $apk
python -B -u qa\voice25\run.py commands --disposable --beta42 --audio rapid --apk $apk
~~~

Để so sánh tốc độ và cao độ, phát cùng nhóm commands với bốn chế độ sau. Cả bốn đều chèn 200 ms yên lặng, chia biên độ cho 110 và thêm cùng chuỗi nhiễu ±13 đơn vị PCM16 theo mã mẫu. Sau khi tăng tốc, phần thời gian còn lại được đệm về độ dài gốc trước khi thêm nhiễu để Jovi có đủ khoảng nghỉ chốt câu.

| Chế độ | Tốc độ | Cao độ |
| --- | --- | --- |
| padded | 1× | Gốc |
| rapid | 1,14× | Tăng 14% khi phát nhanh |
| fast | 1,25× | Tăng 25%, giữ nguyên phép thử cũ |
| tempo | 1,25× | Gần với bản gốc nhờ ghép chồng các đoạn có dạng sóng tương tự |

Chế độ tempo dùng thuật toán WSOLA bằng Python, tìm trong khoảng ±8 ms, ghép chồng 10 ms và dịch 20 ms trên đầu ra sau mỗi bước. Cách này có thể làm biến dạng một số âm ngắn. So sánh tempo với padded để đánh giá nén thời gian, với fast để xem ảnh hưởng khi cao độ cũng tăng. Các mẫu tổng hợp chưa phản ánh hết cách người thật nói nhanh hay đặc tính mic điện thoại.

Trong báo cáo JSON, đọc riêng **complete** (số câu chốt được), **exact** (số câu khớp nguyên văn) và **missed** (mã các câu chưa khớp) ở phần summary. Giữ cả báo cáo có mã thoát 2 để đối chiếu. Các phép thử này chỉ đo nhận dạng tiếng Việt trong APK debug.

## Jovi 4.1.1 Beta

Trên máy ảo thử nghiệm mô tả bên dưới, dùng Lite Universal **debug** mã 56. Chỉ chạy sau khi thiết lập dữ liệu thử và tắt tra cứu, nhận dạng bên ngoài, lịch sử. Cấu hình nhận lệnh tiếng Việt. Gói APK giao cho người dùng đã tối ưu R8, không hỗ trợ bộ đo debug này.

~~~powershell
.\gradlew.bat -PjoviLite=true :app:assembleDebug
$apk = 'app\build-lite-universal\outputs\apk\debug\app-debug.apk'
adb -s emulator-5592 install -r $apk
python -B -u qa\voice25\run.py commands --disposable --beta411 --audio clean --apk $apk
~~~

Thay clean bằng distant, fan, late, hiss, padded, fast hoặc drop để đo thêm. **padded** đặt 200 ms yên lặng trước tiếng rất nhỏ. **fast** còn tăng tốc phát 1,25 lần và làm thay đổi cao độ. **drop** mô phỏng tiếng xì rồi chuyển sang giọng rất nhỏ. Đây là phép thử dữ liệu PCM tổng hợp. Tách số câu khớp nguyên văn, câu rút gọn, câu chốt đủ và các trường hợp phải xem lại. Giữ báo cáo JSON cho cả lần chạy chưa đạt trong work/r25/voiceqa.

## Chạy trên Android

Chỉ dùng máy ảo JoviQA29Dec, emulator-5592, Android 16 API 36 x86-64, người dùng 0. Cài sẵn APK Jovi hỗ trợ x86-64, nên dùng Lite Universal. Mở khóa máy ảo, để Trợ năng tắt và dùng hồ sơ thử nghiệm chỉ có dữ liệu giả. Dừng các tác vụ đo hoặc biên dịch khác trong lúc đo thời gian.

Thiết lập tiếng Việt, tên Luna, gọi bằng tên, nghe nền, quyền thông báo và mic. Tắt lưu lịch sử, tra cứu mạng, nhận dạng của hệ thống và gọi liền câu. Có thể dùng lệnh sau nếu đã đồng ý áp dụng chính sách cho hồ sơ ảo. Các lựa chọn của bước thiết lập được giữ trên máy ảo.

    python -X utf8 -B -u qa\jovi_setup.py --disposable --accept-test-policy --voice

Bản debug 3.0.0-beta.25 mã 52 dùng khóa debug trong D:\AndroidDev\JoviUser. Chạy riêng ba mẫu từng bị rút gọn hoặc chạy toàn bộ bằng các lệnh sau.

    python -B -u qa\voice25\run.py focus --disposable
    python -B -u qa\voice25\run.py all --disposable --apk app\build-packages\LiteUniversal\Jovi-LiteUniversal-debug.apk

Bản chính thức 3.0.0 mã 53 phải tắt gỡ lỗi, có chữ ký phát hành đã ghim và chạy với --release. Cần khóa cục bộ D:\AndroidDev\Signing\Jovi\release.p12, bí danh jovi và biến môi trường JOVI_KEY_PASS cho phiên ký. Chỉ tiến trình ký bản phát hành nhận biến này. Không ghi mật khẩu vào dòng lệnh, tệp cấu hình, Git hay báo cáo. Bỏ biến khỏi phiên làm việc sau khi ký.

    python -B -u qa\voice25\run.py all --disposable --release
    python -B -u qa\voice25\run.py six --disposable --release --audio low --repeat 2
    python -B -u qa\voice25\run.py commands --disposable --release --audio noise

Có thể thêm --apk với đường dẫn APK cài sẵn để đối chiếu trực tiếp. Khi bỏ qua, trình chạy sao chép tạm APK đã cài từ máy ảo. Trình chạy kiểm tra SHA-256, chữ ký theo API 36, phiên bản, cờ gỡ lỗi và chứng chỉ trùng với APK kiểm thử. Gói vn.jovi.qa25 chỉ dành cho kiểm thử, được gỡ sau khi chạy và không được phát hành. Không thay đổi APK Jovi. Nếu Android từ chối instrumentation hoặc định tuyến âm thanh trên bản chính thức, ghi nhận chưa kiểm chứng trên bản đó. Không thay bản chính thức bằng bản debug khi báo cáo kết quả.

## Cách đọc báo cáo

Tệp JSON trong work\r25\voiceqa lưu mã phiên bản, SHA-256, mã mẫu, trạng thái và thời gian. Không lưu bản chép lời, nội dung màn hình hay âm thanh của phiên chạy. Kiểm tra completed, uninstalled và accessibility_restored của từng nhóm trước khi dùng số liệu. Mỗi lần lặp từ 1 đến 10 có kết quả riêng. Mỗi số liệu áp dụng cho đúng phiên bản và chế độ âm thanh được ghi.

- **six** gồm 4 mẫu gọi Jovi và 2 mẫu gọi Luna. Đợi hiện “Đang nghe” rồi mới phát câu hỏi về giờ, ngày, tên hoặc pin. Phải có đủ tín hiệu, đúng lệnh và đúng loại phản hồi ở cả 6 lượt.
- **negative** gồm 10 câu không gọi trợ lý. Theo dõi khoảng 6,4 giây mỗi mẫu. Yêu cầu đủ tín hiệu và không hiện khung ở cả 10 lượt.
- **combo** gồm 5 câu ghép được hỗ trợ về giờ, ngày, pin, giờ và giờ. Cả 5 phải khớp. Mã 30 yêu cầu bật đèn pin và 31 hỏi tên được báo riêng, không cộng vào tỷ lệ 5 câu. Bộ thử không xác nhận hành động. Chế độ gọi liền câu chỉ bật trong nhóm này và được tắt lại khi thoát.
- **commands** phát 25 mẫu theo nhịp 40 ms qua VietnameseSpeech và CommandDecoders, không gửi lệnh thực thi. So sánh kết quả cuối với câu gốc, bỏ qua hoa thường. Số exact không bao gồm câu rút gọn, yêu cầu duyệt lại hoặc kết quả trống. Ngưỡng hồi quy cho phép tối thiểu 22/25 câu đúng hoàn toàn và chỉ chấp nhận dạng rút gọn đã biết ở mã 3, 7, 12. Chỉ verbatim_pass xác nhận đủ 25/25.
- **focus** chỉ thử ba mã 3, 7 và 12, yêu cầu tất cả đúng hoàn toàn. Nhóm này không được tính lặp trong all.

Ở ba nhóm đánh thức, Jovi tự khởi động nghe nền sau khi mở MainActivity. Trình thử nhấn Home, bật Trợ năng và xác minh Launcher ở trước. Không gọi tắt dịch vụ hay mở khung bằng lệnh. AudioPolicy chỉ đưa PCM tới UID của Jovi qua AudioRecord. Các lượt phải có ít nhất 100 ms tín hiệu đạt ngưỡng và không có hai bộ ghi hoạt động chồng nhau. Máy ảo được khôi phục cấu hình Trợ năng ban đầu khi thoát.

Mặc định clean dùng âm thanh gốc. low giảm biên độ còn một phần tư, khoảng −12 dB. noise cộng nhiễu giả ngẫu nhiên lặp lại được trong khoảng ±90 đơn vị PCM16, theo từng mã mẫu. Riêng nhiễu này luôn dưới ngưỡng đo RMS 120. Đây là tín hiệu tổng hợp, chưa kiểm chứng mic trên điện thoại thật, tiếng ồn môi trường hay chất giọng người dùng.

reply_ms tính từ khối cuối có RMS ít nhất 120 đến lúc quan sát thấy loại câu trả lời trong khung. Chu kỳ quan sát khoảng 110 ms. within_2s đếm số câu khớp trong 2 giây và within_2s_pass yêu cầu mọi câu được hỗ trợ đạt mốc đó. Thời gian nhóm commands chỉ đo khâu nhận dạng. Các phép đo không xác minh từng giá trị hiển thị, thời gian đọc thành tiếng, hoạt động sau khi buộc dừng ứng dụng, màn hình khóa hoặc mức tiêu hao pin.

Mã thoát 0 nghĩa là đạt ngưỡng hồi quy của các nhóm đã chạy. Mốc 2 giây và độ chính xác nguyên văn được báo riêng. Mã 2 báo ít nhất một nhóm dưới ngưỡng. Mã 1 báo lỗi cấu hình hoặc chưa hoàn tất. Nếu phiên bị gián đoạn, kiểm tra gói thử và cấu hình ghi trong báo cáo trước khi chạy lại.

## Bản 4.0.0-beta01

Thêm cờ `--beta4` khi kiểm tra APK debug mã 54. Bộ chạy giữ nguyên hai chế độ cũ. Hồ sơ `commands` trên bản 4 yêu cầu Silero khởi tạo thành công, truyền từng đoạn PCM 40 ms và đo riêng việc chốt câu và bản chép lời sau chuẩn hóa. Đây là âm thanh tổng hợp nạp trực tiếp, không qua mic vật lý. Không suy ra độ trễ thời gian thực từ chế độ chạy nhanh.

    python -B qa\voice25\test_run.py -v
    python -B qa\voice25\run.py build --beta4 --audio late
    python -B qa\voice25\run.py commands --beta4 --disposable --audio clean --apk app\build-packages\FullUniversal\Jovi-FullUniversal-debug.apk

Chạy lần lượt với `clean`, `distant` (giọng /110), `fan` (ù 90 Hz từ đầu), `hiss` (xì liên tục) và `late` (ù 90 Hz từ giây 0,5). Đọc số dòng `complete`, `exact`, `abbreviated` và danh sách `missed`. Không tính câu ngắn hơn là đúng nguyên văn. Cờ `pass` là quy tắc hồi quy cũ, có thể nghiêm hơn từng ngưỡng 4.0. Không dùng riêng cờ này để kết luận nghiệm thu.
