# Kiểm thử Jovi

## Beta 11 · Bản thử nghiệm Android 3.0.0-beta.11

Mã phiên bản 38, gói vn.jovi.assistant, Android 10 trở lên. Bản thử được phát triển trên nhánh tu từ f0bbf15. Mốc đối chiếu là APK Beta 9. Các số dung lượng dưới đây tính theo MB thập phân.

### Chọn bộ cài

| Bộ cài | Dung lượng | Cách dùng |
| --- | --- | --- |
| Jovi-3.0.0-beta.11-Full-debug.apk | 810,1 MB | Có sẵn Qwen3. Nên chọn nếu muốn cài một tệp và trò chuyện ngoại tuyến. Chat cần ARM64 hoặc x86-64. |
| Jovi-3.0.0-beta.11-Lite-arm64-debug.apk | 170,1 MB | Dùng trên Android ARM64. APK nhỏ hơn 79,0% so với Beta 9 nhờ tách mô hình và chỉ đóng gói thư viện ARM64. |
| Jovi-Qwen3-0.6B.onnx | 524,6 MB | Chỉ cần tải thêm cho bản Lite khi muốn trò chuyện tự do. Bản Full đã kèm tệp này. |

Cài một trong hai APK. Cập nhật đè cần cùng chữ ký. Giữ lại bản đang dùng nếu Android báo sai chữ ký để tránh mất dữ liệu do gỡ ứng dụng. Dung lượng APK khác dung lượng đã cài. Để trống thêm khoảng 560 MB sau khi cài và sau khi chép tệp mô hình nếu dùng Lite.

**Nạp mô hình trên bản Lite**. Lưu tệp .onnx vào Tải xuống. Vào **Trang chủ → Trò chuyện AI trên máy → Nạp mô hình AI → Chọn tệp**. Chờ Jovi kiểm tra và lưu bản sao riêng. Bạn có thể dùng nút bánh răng trong Chat AI để gỡ bản sao đó. Tệp gốc vẫn còn. Nếu tệp đã có đúng phiên bản, Jovi có thể dùng lại.

### Thay đổi chính

- Trang chủ, Hội thoại và lịch sử có bố cục mới cho bàn phím, chữ lớn và màn hình hẹp. Xử lý Enter một lần cho mỗi lần gửi. Chat AI hỗ trợ sửa câu hỏi, hủy sinh câu trả lời và bật tắt ngữ cảnh.
- Chat phân biệt lệnh thiết bị, câu hỏi cần dữ liệu mới và câu hỏi kiến thức. Quy tắc ngoại tuyến trả lời giờ, ngày và phép tính cơ bản. Qwen3 0.6B vẫn là mô hình tạo văn bản, có thể hiểu nhầm hoặc trả lời sai.
- Thời tiết hỗ trợ tiếng Việt có và không dấu, tiếng Anh, câu hỏi tiếp trong hai phút, ngày theo múi giờ nơi dự báo và kiểm tra độ mới. Khi thiếu dữ liệu xác suất mưa, ứng dụng báo thiếu. Các địa danh trùng tên vẫn có thể bị chọn nhầm.
- Giọng nói xử lý mất tín hiệu micro và dừng nghe khi không còn cần. Câu xác nhận dùng bộ nhận dạng trên máy. Tách cụm “ở TP” khỏi dấu hiệu OTP và mở rộng nhận biết dữ liệu riêng tư. Bộ lọc có thể bỏ sót cách diễn đạt mới.
- Máy chủ kiểm tra cấu trúc phản hồi và hủy kết nối khi người dùng dừng. Gói cài thử mặc định không có điểm cuối Gemini. Tra cứu mạng mặc định tắt.

### Kết quả đã kiểm tra

| Phạm vi | Kết quả |
| --- | --- |
| Android JVM | 668/668 bài đạt trong 74 lớp cho mỗi cấu hình Full, Lite ARM64 và Lite đa kiến trúc. Đây là cùng một bộ kiểm thử. |
| Android Lint | 0 lỗi. Full còn 5 cảnh báo, Lite ARM64 còn 4. Trong đó có khuyến nghị về cách kiểm tra dung lượng trống và ghi lịch sử. |
| Máy chủ Node.js | 36/36 bài đạt với nhà cung cấp mô phỏng. Chưa gọi Gemini thật. |
| Open-Meteo | Nhóm dự báo kiểm tra 10 lượt tại 7 địa điểm qua JVM với dịch vụ thật. Phép thử này độc lập với luồng giao diện Android. |
| Cập nhật trên Android 16 | Cài đè từ Beta 9 lên bản thử Beta 11 trên máy ảo API 36 x86-64. Tra cứu vẫn tắt. Chưa thử nâng cấp với kho dữ liệu thực. |
| Kiểm thử giao diện | 5 tình huống Trang chủ và 4 tình huống Chat AI đạt trên máy ảo. Kiểm tra nút Tiếp tục, Enter, “o tp hcm”, giờ, OTP giả, chuyển tab, Maps, gọi, camera và dự báo. |
| Lite trên máy ảo | Bản đa kiến trúc 285,5 MB. Trước khi nạp, 125 × 8 trả về 1000 và câu hỏi tự do hiện hướng dẫn. Tệp lỗi bị từ chối. Tệp đúng được nạp. Sau khi mở lại, Qwen trả lời Hà Nội. Gỡ bản sao riêng vẫn giữ tệp gốc. |
| Full trên máy ảo | Bản Full tự chuẩn bị mô hình đóng gói và trả lời đúng cùng câu hỏi. Nút Sửa câu hỏi khôi phục đúng nội dung. |
| Đóng gói | Hai APK dùng cùng chữ ký debug v2. Đối chiếu danh sách quyền với Beta 9. Kiểm tra tệp mô hình và tokenizer bằng SHA-256. Không đóng gói trọng số Qwen trong Lite. |

**Phạm vi thử nghiệm**. Chưa kiểm tra trên điện thoại ARM64 thật, đo pin, độ bền khi nghe lâu, tốc độ trên điện thoại, giọng nói trong môi trường ồn hoặc độ chính xác AI trên tập câu hỏi rộng. Một câu trả lời đúng chỉ xác nhận mô hình chạy. Từ khi bấm gửi đến lúc kịch bản đọc được câu trả lời lần đầu, bản Lite mất khoảng 47 giây và bản Full mất khoảng 97 giây, mỗi bản chỉ đo một lần. Máy ảo chạy cùng lúc với quá trình dựng ứng dụng nên chưa thể dùng số này để suy ra tốc độ trên điện thoại. Chưa phát hành lên cửa hàng hoặc triển khai máy chủ.

### Đội phát triển trong Codex

Bộ mã nguồn gồm 13 cấu hình trong .codex/agents. Ba vai trò thêm trong đợt này là jovi_vietnamese, jovi_mobile_ux và jovi_performance. Các vai trò còn lại phụ trách AI trên máy, Android, thoại, tích hợp thiết bị, tra cứu, máy chủ, kiểm thử, quyền riêng tư, pháp lý và chính sách cửa hàng. Đây là cấu hình cho các phiên phát triển. Chúng không chạy nền trên điện thoại.

Mở thư mục có settings.gradle và .codex trong Codex. Xem .codex/README.md để phân công. README.md có các lệnh dựng lại, qa/README.md hướng dẫn chạy kịch bản máy ảo. Tệp ZIP không kèm khóa ký, thông tin đăng nhập hay trọng số mô hình. Từng lệnh assembleDebug lưu riêng APK trong app/build-packages. Cần mạng khi dựng lần đầu.

## Beta 9 · Kết quả ngày 28/12/2026

Bản Android debug 3.0.0-beta.9, mã 36, thông báo quyền riêng tư v4.

| Hạng mục | Kết quả |
| --- | --- |
| Android | 621/621 kiểm thử JVM đạt. APK tiêu chuẩn qua xác minh chữ ký. Lint không có lỗi, còn 4 cảnh báo về Gradle, dung lượng lưu trữ và hai vị trí ghi lịch sử. |
| API Node.js | 30/30 kiểm thử đạt với dữ liệu giả lập. Có kiểm tra yêu cầu bị lặp hoặc thừa trường, dữ liệu cá nhân, xác thực và hạn mức. |
| Máy ảo Android API 36 | Đã kiểm tra thông báo v4, từ chối, bật rồi tắt tra cứu, xác nhận trước khi mở nội dung chia sẻ, từ chối khi thiếu quyền đọc tệp, hỏi quyền sức khỏe, trả lời và sửa câu hỏi bằng Qwen. |
| Tra cứu trực tiếp | Bản tiêu chuẩn đã nhận kết quả HTTPS thực từ Wikipedia và Open-Meteo bằng dữ liệu mẫu. |
| Cổng Gemini | 9/9 ca tích hợp trên bản cấu hình HTTPS cục bộ đạt. Máy chủ Node.js chạy thật và mô phỏng phản hồi của Google. APK tiêu chuẩn không chứa địa chỉ máy chủ thử nghiệm. |

Chưa có khóa để kiểm tra Gemini thật. Chưa kiểm tra Beta 9 trên điện thoại vật lý. Kết quả này chỉ áp dụng cho bản thử nghiệm.

SHA-256 của APK debug tiêu chuẩn là `c0829ac871254cc4914e2ed26adb424274633054fad433062df511a40d53d3bf`.

## Beta 8 · Kết quả ngày 28/12/2026

**Đã xác minh trên bản debug.** Mã gói vn.jovi.assistant, thông báo v4. Phiên bản này dành cho thử nghiệm nội bộ với dữ liệu mẫu.

| Phần kiểm tra | Kết quả | Phạm vi |
|---|---|---|
| Android | 618/618 đạt trong 64 bộ | Kiểm thử cục bộ trên JVM. Biên dịch APK thành công. Lint còn 6 cảnh báo và 0 lỗi. |
| Máy chủ Node.js | 29/29 đạt | Mô phỏng Gemini, kiểm tra quyền truy cập, bộ lọc, định dạng JSON, trích dẫn, giới hạn, hết thời gian, hủy yêu cầu và lỗi nhà cung cấp. |
| Giao tiếp HTTPS | 9 tình huống với máy chủ thử | Phản hồi có nguồn, nhãn hợp lệ và không hợp lệ, gợi ý HTML, thiếu nguồn, dữ liệu riêng, HTTP 429, rút quyền và hủy trước khi gửi. |
| API công khai | Open-Meteo đạt, Wikipedia chưa ổn định | Đã nhận kết quả tra địa điểm và dự báo thời tiết qua Open-Meteo. Wikipedia có một lượt lỗi HTTP giữa các lượt thành công. Lần cuối cả hai API đều trả kết quả có nguồn. |
| Chat trên thiết bị | Đạt với một câu mẫu | Qwen3 0.6B trả lời Hà Nội, nút Sửa câu hỏi khôi phục câu hỏi vào ô nhập. Chưa đo độ chính xác trên tập câu hỏi rộng. |
| Lựa chọn dữ liệu | Đã thử trên máy ảo Android 16 | Kiểm tra phiên bản 4, từ chối tra cứu, đồng ý bật và tắt lại. Số bước có thông báo trước khi xem một lần. |
| Chia sẻ sang mục Học | Đã thử lại sau bước xác nhận | Văn bản thử được mở sau khi xác nhận. Tệp thử thiếu quyền đọc bị từ chối. |
| Chữ ký APK | Xác minh APK Signature Scheme v2 | Khóa debug dành cho thử nghiệm. Mô hình Qwen và tokenizer trong APK khớp mã SHA-256 đã khai báo. |

**Giới hạn cần biết.** APK không cấu hình máy chủ Gemini. Môi trường kiểm thử thiếu khóa Gemini. Chưa gọi Google để sinh câu trả lời, xác minh hạn mức, chi phí, tốc độ hay quyền truy cập mô hình của dự án. Khi có gợi ý HTML cần hiển thị đầy đủ, ứng dụng ẩn kết quả tìm kiếm Gemini. Chưa hoàn tất kiểm tra điện thoại ARM64, mic thật, đánh thức khi khóa máy, Health Connect với dữ liệu thật, các nhà mạng, toàn bộ định dạng tệp và bản phát hành AAB.

**Chạy lại.** Tại thư mục gốc dự án, dùng Gradle Wrapper với các tác vụ :app:testDebugUnitTest, :app:assembleDebug và :app:lintDebug. Chạy node --test server/*.test.mjs và node server/check-gemini.mjs --models theo [hướng dẫn máy chủ](server/README.md). Lệnh kiểm tra mô hình chỉ đọc thông tin cấu hình và siêu dữ liệu nếu có khóa.

**Dấu kiểm tra SHA-256 của APK**

c5188f89bf5ac266cc2aea919137cce459f3405e568e75540d73aaa52482e4f9

<!-- beta7-start -->
## Kết quả kiểm tra Beta 7

- 569 kiểm thử đơn vị Android và 22 kiểm thử máy chủ đạt. Android lint báo 0 errors, 5 warnings.
- Máy ảo x86-64 Android 10 tiếng Anh và Android 16 tiếng Việt đã cài đè từ Beta 6. Cả hai đều không có mạng mặc định trong bài thử. Jovi trả lời đúng tên mèo ở lượt sau và thủ đô Việt Nam. Đã thử Enter, dừng và khôi phục bản nháp, giới hạn 800 ký tự, tạo phiên mới và quay lại.
- Thử nghiệm ngắn chỉ xác nhận các trường hợp trên. Khi thử câu không dấu, mô hình từng trả lời lệch chủ đề. Với câu có dấu về ẩm thực, mô hình cũng có thể suy luận sai.

<!-- beta7-end -->

# Jovi 3.0.0 Beta 6 · Android 10 trở lên

Cài **Jovi-3.0.0-beta.6.apk** để dùng thử trên Android. APK đã được xác minh chữ ký và cùng chứng chỉ debug với bản Beta 5 đã bàn giao. Hai tệp có chữ unsigned cần được ký trước khi phân phối.

## Jovi 3.0.0 Beta 6 · 28/12/2026

- Thêm cách hỏi giờ, ngày, pin, âm lượng, trợ giúp và tên trợ lý bằng tiếng Việt và tiếng Anh. Gợi ý lúc gõ chỉ điền vào ô nhập để bạn kiểm tra.
- Hỏi “Pin còn bao nhiêu?”, “Còn âm lượng?” rồi “Quay lại câu trước”. Jovi giữ tối đa hai chủ đề thiết bị trong 90 giây mỗi chủ đề, sau đó cần hỏi lại cụ thể.
- Nói “Ghi nhớ mình thích nhạc jazz”, xác nhận rồi thử “Mình thích nhạc gì?” và “Bật nhạc yêu thích”. Jovi cho xem yêu cầu tìm trên YouTube trước khi mở. Dùng “Quên nhạc yêu thích” để xóa hoặc đổi trong Cá nhân hóa.
- Khi bật lưu lịch sử hỏi đáp trực tuyến, thử “Tìm trong lịch sử về Hà Nội” hoặc “Đọc lại câu trả lời gần nhất”. Kết quả hiện ngày lưu. Chọn Đọc lại nếu muốn nghe.
- Tóm tắt trò chuyện nhận biết thêm lịch đổi giờ, việc đã hoàn thành và câu hỏi thiếu dấu hỏi. Kiểm tra trích đoạn gốc khi có nhiều người hoặc nhiều lịch trùng nhau.
- Học tập hiển thị CSV và TSV theo dòng, kèm tên hoặc số cột. Hỗ trợ tối đa 256 cột, dấu phẩy, chấm phẩy, tab và ô có dấu nháy. Công cụ có thể đoán sai hàng tiêu đề. Ảnh chữ xoay ngang có thêm bước sắp xếp dòng.

## Quyền riêng tư ở Beta 6

Mục Nhạc yêu thích lưu trên thiết bị một mã thể loại được xác nhận riêng. Thay đổi trong mục này có hiệu lực ngay sau khi xác nhận. Xóa hội thoại không xóa sở thích. Dùng nút Quên trong Cá nhân hóa hoặc lệnh “Quên nhạc yêu thích”. Khi xác nhận mở YouTube, ứng dụng ngoài sẽ nhận truy vấn tìm nhạc.

Tìm lịch sử chạy trên máy, chỉ dùng các lượt hỏi đáp trực tuyến đã lưu còn hạn 7 ngày. Câu trả lời cũ được hiển thị kèm ngày lưu và không tự đọc thành tiếng. Lệnh tìm lịch sử không gửi truy vấn mới đến dịch vụ hỏi đáp. Các quy tắc này áp dụng sau khi nhận được văn bản. Nếu dùng bộ nhận dạng giọng nói của hệ thống, cách xử lý âm thanh phụ thuộc nhà cung cấp.

## Kiểm thử

- Đạt 561/561 ca kiểm thử đơn vị Android và 22/22 ca máy chủ. Đã dựng APK debug, APK release và AAB. Android Lint báo 0 errors, 4 warnings. Xem chi tiết trong gói QA.
- Máy ảo Android 10, giao diện tiếng Anh. Các bước đạt theo nhật ký gồm Alfa, Bravo, CANCEL, CHANGED, CLEAR, Charlie, DECLINE, DIGEST, Delta, FALLBACK, FILTER, FORGET, HISTORY, LEAVE, MAP, MICSTOP, MUSIC, NOACCESS, PERSIST, PLAYREVIEW, PROFILE, RECAP, RETAIN, TOPIC.
- Máy ảo Android 16, giao diện tiếng Việt. Các bước đạt theo nhật ký gồm CANCEL, CHANGED, CLEAR, DECLINE, DIGEST, FALLBACK, FILTER, FORGET, HISTORY, LEAVE, MAP, MICSTOP, MUSIC, NOACCESS, PERSIST, PLAYREVIEW, PROFILE, RECAP, RETAIN, TOPIC.
- Mã DECLINE, PERSIST, PLAYREVIEW, RETAIN và FORGET tương ứng với từ chối lưu, giữ lựa chọn sau khi mở lại, xem trước tìm kiếm, hủy đổi và xóa. HISTORY kiểm tra trạng thái tắt hoặc trống. TOPIC kiểm tra quay lại chủ đề. CHANGED kiểm tra cập nhật giờ và việc đã làm. Alfa, Bravo, Charlie, Delta là PPTX, DOCX, ảnh và CSV.
- Bộ 291 mẫu câu sử dụng văn bản. Chưa đo khả năng nghe giọng vùng miền, độ trễ, RAM hay pin trên điện thoại thật. Việc dừng mic trên máy ảo không chứng minh độ chính xác chép lời. Chưa thử trên thông báo cá nhân hoặc tài khoản thật. Bản tiêu chuẩn không cấu hình máy chủ Gemini.
- Nhật ký có thể chứa các lần thử chưa đạt. Chỉ các bước có dòng PASS được tính ở trên. Đã chạy lại riêng sau khi gặp lỗi Quickstep trên máy ảo Android 10, gián đoạn truy cập bộ công cụ Android và thao tác thử chồng nhau trên Android 16.

<!-- beta6-end -->

## Cài đặt và dùng thử

Dùng **Jovi-3.0.0-beta.5.apk** trên Android 10 trở lên. Đây là APK thử nghiệm ký bằng khóa debug, có cùng chứng chỉ với bản Beta 4 trong bộ bàn giao. Hai tệp có chữ unsigned dành cho người phát hành và cần được ký riêng.

Mở **Tiện ích → Tóm tắt trò chuyện → Dán đoạn chat**. Thử nhập mỗi câu sau trên một dòng.

> Lan nói cả nhóm đã chốt họp lúc 9 giờ sáng mai.
> Minh sẽ chuẩn bị tài liệu.
> Ai sẽ đặt phòng?

Chọn **Tóm tắt** rồi kiểm tra ý chính, việc cần theo dõi và câu hỏi. Jovi chọn trích đoạn từ nguồn theo từ khóa và mức độ liên quan. Giữ nội dung gốc để đối chiếu. Rời công cụ sẽ xóa phiên.

Để tóm tắt buổi họp, chọn **Nghe trực tiếp**, chọn đúng gói giọng nói trước khi bắt đầu và chỉ bật mic khi mọi người đã đồng ý. Có thể dừng sớm hoặc nghe tối đa 10 phút mỗi phiên. Không thu cuộc gọi. Để dùng thông báo, bật quyền truy cập thông báo của Android và cho phép riêng ứng dụng trong **Cài đặt → Quyền đọc và điều khiển**. Chọn một thông báo còn hiển thị. Với tin cũ, dán đoạn chat.

## Kết quả kiểm thử

- Đã dựng thành công APK thử nghiệm, APK phát hành chưa ký và Android App Bundle chưa ký. Mã phiên bản 32. Đã xác minh chữ ký APK và kiểm tra cấu trúc các tệp nén.
- Android đạt 237 bài kiểm thử trong 51 bộ, không bỏ qua bài nào. Máy chủ đạt 22 bài. Android Lint không có lỗi, còn bốn cảnh báo gồm một gợi ý cập nhật Gradle và ba gợi ý dùng Kotlin KTX.
- Android 10 tiếng Anh trên máy ảo đã nâng cấp từ Beta 4 lên Beta 5 thành công. Đạt 11 bước gồm mở đúng công cụ bằng lệnh, tách ba nhóm, hủy và xác nhận xóa, lọc OTP khỏi tóm tắt, rời công cụ, kiểm tra thiếu quyền thông báo, chuyển sang dán, hủy trước khi nghe, bắt đầu và dừng mic không có lời nói, xem trước chỉ đường và tìm nhạc. Không xác nhận gửi thao tác ra ứng dụng ngoài.
- Android 16 trên máy ảo. Đạt đủ 11 bước giống Android 10 trên giao diện tiếng Việt.
- Bốn tệp mẫu trên Android 10 đều mở được. PPTX đọc đúng thứ tự và bỏ qua trang ẩn, DOCX giữ dấu tiếng Việt và ký tự &, CSV hiển thị đúng hàng, ảnh PNG xoay 90° nhận được nội dung nhưng thứ tự các dòng có thay đổi.
- Mã SHA-256 của APK thử nghiệm là e10cce59c13eb9bb2b8f3638c2383b3ae4ed91366c382fd9cff2f7b25056a461.

## Phạm vi

Chưa đo độ chính xác chép lời với người thật, tiếng ồn hoặc nhiều người nói. Chưa thử với thông báo thật của Zalo, Messenger hay thiết bị vật lý. Kiểm tra quyền trên máy ảo và các ca lọc thông báo bằng dữ liệu mẫu không chứng minh mọi ứng dụng sẽ cung cấp đủ nội dung. Bộ lọc có thể bỏ sót thông tin nhạy cảm. Không có đánh giá độ chính xác tổng quát của OCR hoặc tỷ lệ hiểu câu nói so với bản trước.

Công cụ tài liệu giới hạn 20 MiB, 60.000 ký tự, tối đa 12 trang PDF hoặc 50 trang chiếu đầu của PPTX. CSV và TSV được đọc dưới dạng văn bản. OCR dùng mô hình chữ Latin. Tên riêng, số và thứ tự các cột cần được kiểm tra lại.

---

# Jovi 3.0.0 Beta 4 · Kiểm thử theo tình huống sử dụng

Ngày 28/12/2026 · Android 10 trở lên · Mã phiên bản 31

**Cài thử bằng Jovi-3.0.0-beta.4.apk**. Đã so sánh chứng chỉ ký với Beta 3 và thử cài đè trên hai máy ảo. Hai tệp có chữ unsigned dành cho bước ký phát hành. Tránh gỡ ứng dụng cũ nếu điện thoại báo khác chữ ký vì dữ liệu cục bộ có thể mất.

## Lỗi tìm thấy và cách xử lý

| Mức độ | Tình huống | Kết quả sau khi sửa |
| --- | --- | --- |
| Cao | Sau khi tóm tắt bài về sao Hỏa, mở TXT rỗng trên Beta 3 làm mất cả bài và tóm tắt. Khi nhập thất bại, ứng dụng cũng bỏ kết quả phân tích. | Giữ tài liệu, kết quả và đáp án trước đó. Hiện thông báo rõ đang xem tài liệu cũ khi không thể thay thế. Đã thử trực tiếp với TXT rỗng và PDF hỏng. |
| Vừa | Đổi tên Nova thành NovaRiver, xoay ngang rồi xoay dọc. Beta 3 trả về Nova trước khi người dùng bấm Lưu. | Giữ bản nháp cá nhân hóa trong bộ nhớ khi đổi hướng. Bấm Hủy rồi mở lại hiển thị Nova. |
| Vừa | TXT xuất từ Windows theo UTF-16 có thể bị từ chối hoặc đọc sai dấu tiếng Việt. | Nhận UTF-8 và UTF-16 có dấu nhận dạng thứ tự byte. Thử với “Học tiếng Việt ở Hà Nội”. Tệp sai mã hóa báo lỗi và giữ nguyên tài liệu cũ. |
| Vừa | Khi rà lại lần hai, thao tác Dừng có thể làm mất thông báo trước đó. Nếu ảnh chỉ có nhãn, mở tệp rỗng cũng có thể xóa nhãn. | Khôi phục trạng thái trước tác vụ khi dừng. Thêm kiểm thử giữ nhãn khi tệp trống và thay nhãn khi có ảnh mới. Chưa xác minh thao tác Dừng giữa lúc OCR trên máy thật. |

## Các bước đã chạy lại

**Android 10 tiếng Anh và Android 16 tiếng Việt** · Cả hai đều đạt 8 bước kiểm tra. Cài đè giữ tên trợ lý, kiểm tra cảnh báo khi nhập 502 ký tự, xác nhận ngày giờ báo thức rồi hủy, hỏi thời lượng hẹn giờ, chuyển tab, đóng lịch sử, hủy rồi xác nhận xóa bản nháp, xoay ngang và dọc. Android 10 còn đạt hai bước lưu việc đã làm qua lần mở lại và xóa công việc.

**20 bước mở rộng trên Android 10** · Đạt 20/20 với dữ liệu mẫu. Mã từng bước khớp với nhật ký đính kèm.

| Nhóm | Thao tác và kết quả mong đợi | Mã |
| --- | --- | --- |
| Ôn tập | Nhận văn bản chia sẻ sau xác nhận, tóm tắt, mở TXT trống, tạo bài điền từ, chọn PDF hỏng rồi kiểm tra đáp án và tìm đoạn về sao Thổ. | EMPTY, QUIZ, BADPDF, ANSWERS, EXCERPT |
| Đổi tài liệu | Đọc UTF-16 có dấu, kiểm tra nguồn và câu hỏi cũ đã được xóa, hủy hộp thoại dịch, đọc UTF-8 rồi xóa tài liệu. | UTF16, CONSENT, UTF8, CLEAR |
| Cá nhân hóa | Xoay thiết bị khi sửa tên, hủy rồi mở lại để kiểm tra tên gốc. | ROTATEPROFILE, CANCELPROFILE |
| Sổ tay | Tạo việc hằng ngày, sửa ở ngày kế tiếp, hủy xóa, hoàn thành cả chuỗi, kiểm tra các ngày, xóa cả chuỗi, chặn ghi chú trống. | EDITDAILY, SERIES, DELETEALL, BLANKNOTE |
| Riêng tư | Câu chứa mật khẩu giả không hiện lại trong hội thoại. Rời ứng dụng và mở lại không hiển thị bản nháp cũ. | PRIVATE, LEAVE |
| Giao diện | Tăng cỡ chữ hệ thống lên 150%, kiểm tra khả năng đóng lịch sử và quay lại ô nhập. | LARGE |
| Mạng | Tắt Wi-Fi trên máy ảo, gửi câu hỏi công khai rồi tắt dữ liệu di động. Jovi kết thúc trạng thái chờ, báo lỗi và vẫn trả lời được giờ hiện tại. | NETWORKEND, TIMEOFFLINE |

## Kiểm tra bổ sung trên Android 10

- Đọc được hai đoạn DOCX có dấu tiếng Việt và ký tự &. (WORD)
- Nhận đúng nội dung PDF một trang, hiển thị số ít trong tiếng Anh. (SINGLEPDF)
- Nhận ra cụm từ mẫu trên cả ba trang PDF. (MULTIPDF)
- Hiện cảnh báo cắt văn bản khi nhập TXT 62.000 ký tự. (CAP)
- Từ chối TXT vượt giới hạn 20 MiB đúng 1 byte. (OVERSIZE)
- Kết nối lại trong cùng phiên, nhận câu trả lời về Tokyo kèm nguồn Wikipedia. (RECOVER)
- Dừng tra cứu khi mất mạng, hỏi giờ ngay và đợi thêm 17 giây. Kết quả cũ không ghi đè lượt mới. (CANCELNET)

## Kiểm tra kỹ thuật

- 201/201 kiểm thử Android JVM trong 44 lớp và 22/22 kiểm thử máy chủ Node.js đạt. Đã tạo bản debug, APK release và AAB, kiểm tra cấu trúc tệp nén cùng chữ ký của bản cài thử.
- Lint ghi nhận 0 errors, 3 warnings. Một cảnh báo có Gradle mới hơn. Hai cảnh báo gợi ý dùng KTX cho ghi lịch sử. Giữ commit() để kiểm tra kết quả thành công hay thất bại.
- Quy trình tự động dùng ADB. Trong lượt đầu, kịch bản tìm nút mở tệp khi nút đã cuộn ra ngoài màn hình. Đã bổ sung thao tác cuộn khi chọn tệp và tìm nút đáp án. Các kết quả mở rộng tổng hợp từ hai lượt trên cùng APK. Trong một lượt, tiến trình hình nền com.android.systemui của máy ảo Android 10 gặp sự cố. Nhật ký sự cố của hai lượt mở rộng không ghi nhận tiến trình Jovi. Các bước là mô phỏng sử dụng, chưa phải khảo sát người dùng thật.

## Còn cần kiểm tra trước khi phát hành

1. Thử trên điện thoại thật với quyền micro, camera, TalkBack, Bluetooth, thông báo tiết kiệm pin và báo thức đổ chuông. Chưa thực hiện cuộc gọi, gửi tin thật hoặc đo pin.
2. Thử OCR với bản quét ngoài thực tế, ảnh chụp thiếu sáng và tải mô hình dịch lần đầu. Hủy dịch trong bài kiểm tra chỉ đóng hộp thoại xin phép.
3. Kiểm tra máy chủ AI riêng khi mạng phục hồi và thử thêm thiết bị màn hình nhỏ. Cần đo độ trễ và bộ nhớ với tệp lớn trước khi kết luận về tốc độ.

SHA-256 của APK cài thử là ceeadaf55d5c4ca74f5efe4a36dc098cd33ed210d85b24e61f52cd007ae454bf.

---

# Jovi 3.0.0 Beta 3 · Báo cáo sửa lỗi ngày 28/12/2026

**Cài thử bằng Jovi-3.0.0-beta.3.apk** trên Android 10 trở lên. Mã phiên bản 30. Đã đối chiếu chữ ký với APK Beta 2 và xác nhận cài đè trên hai máy ảo. Nếu điện thoại báo khác chữ ký, hãy giữ bản cũ để tránh mất dữ liệu.

## Lỗi ảnh hưởng trực tiếp đến người dùng

| Ưu tiên | Cách tái hiện trên Beta 2 hoặc rủi ro trong mã | Biện pháp và kết quả |
| --- | --- | --- |
| Cao | Đang gõ thì chuyển sang Tiện ích, sau đó quay lại Hội thoại. Đã thấy ô nhập trống trên Android 10. | Giữ bản nháp trong bộ nhớ của phiên. Máy ảo Android 10 và 16 đều giữ được nội dung khi chuyển tab, mở rồi đóng lịch sử và xoay màn hình. Hủy xóa giữ bản nháp. Xác nhận xóa làm trống ô nhập. |
| Cao | Xin đặt báo thức lúc 7 giờ vào 06:59:40, đến 07:00:01 mới xác nhận. Phiên bản trước có thể chuyển yêu cầu sang hôm sau vì Android nhận giờ và phút. | Lời xác nhận ghi cả ngày và giờ. Jovi kiểm tra lại ngày, múi giờ và khả năng đặt tự động. Nếu thay đổi trong lúc chờ, Jovi yêu cầu nhập lại. Kiểm thử đơn vị dùng thời gian cố định, gồm hai lần đổi giờ tại Berlin. Trên máy ảo đã mở hộp xác nhận rồi hủy. |
| Cao | Cụm “bây giờ” có dấu Unicode tách rời có thể bị hiểu thành “bảy giờ” khi bỏ dấu. | Chuẩn hóa Unicode trước khi kiểm tra yêu cầu báo thức và hẹn giờ. Kiểm thử xác nhận từ “bảy” vẫn hoạt động. |
| Vừa | Khi sửa tên, thay đổi khoảng trắng hay chữ hoa có thể buộc xác nhận lại từ đánh thức dù tên tương đương. | So sánh sau khi làm sạch tên và bỏ qua khác biệt hoa thường. Đổi sang tên khác vẫn cần thiết lập lại từ đánh thức. Đã rà mã, chưa thử bằng micro thật. |
| Vừa | Tiêu đề bảng nổi vừa kéo vừa bấm, thiếu xử lý thao tác bấm cho công nghệ hỗ trợ. | Tách vùng nhận thao tác khỏi nhãn, cho phép lấy tiêu điểm và phân biệt kéo với bấm. Cần kiểm tra TalkBack trên điện thoại. |
| Thấp | Một trang PDF vẫn ghi “1 pages” trong giao diện tiếng Anh. | Dùng tài nguyên số ít và số nhiều theo tổng số trang. |

## Tối ưu

- **Tài liệu**. Khi tóm tắt, chỉ duy trì bốn câu có điểm cao nhất, giữ ưu tiên cho câu xuất hiện trước khi bằng điểm. Bước chọn câu giảm từ sắp xếp toàn bộ xuống duyệt tuyến tính. Vẫn cần giữ các câu để tính tần suất. Bổ sung kiểm tra hủy lúc tách câu và xử lý từ tiếng Việt dùng dấu tổ hợp.
- **Màn hình chính**. Đọc trạng thái hoạt ảnh và mức âm thanh khi vẽ để giảm số lần dựng lại phần điều khiển. Giữ chế độ giảm chuyển động.
- **Lịch sử**. Kiểm tra trên hàng đợi nền trước khi xóa kho trống. Vẫn kiểm tra kết quả ghi để có thể báo lỗi lưu. Bản nháp chỉ nằm trong RAM và có thể mất khi đóng phiên hoặc Android dừng tiến trình.

## Kiểm chứng trên bản đã đóng gói

- Đạt 193/193 kiểm thử đơn vị Android trong 43 lớp, tăng 7 trường hợp so với Beta 2. Đạt 22/22 kiểm thử máy chủ Node.js với dữ liệu kiểm thử.
- Lint ghi nhận 0 errors, 3 warnings. Mã cảnh báo còn lại gồm AndroidGradlePluginVersion, UseKtx, UseKtx. Giữ phiên bản Gradle hiện dùng và lời gọi commit() trả về kết quả thành công hay thất bại trong kho lịch sử.
- Android 10 tiếng Anh và Android 16 tiếng Việt đều qua các bước cài đè, giữ tên trợ lý, đổi tab, mở lịch sử, xoay ngang rồi xoay dọc, hủy và xác nhận xóa, kiểm tra giới hạn 500 ký tự, hỏi thời lượng hẹn giờ và xác nhận ngày báo thức.
- Trên Android 10 đã thêm một công việc mẫu trong Sổ tay, đánh dấu hoàn thành, đóng và mở lại để kiểm tra dữ liệu rồi xóa công việc. Chưa thử phát thông báo đúng giờ.
- Đã tạo APK thử nghiệm, APK release và AAB. Hai tệp có chữ unsigned cần được ký bằng khóa phát hành. Gói mã nguồn không chứa khóa ký.

## Phạm vi còn cần thử

Đây là bản thử nghiệm. Chưa đo thời gian xử lý, RAM hoặc pin trên điện thoại thật. Chưa thử báo thức đổ chuông, TalkBack, micro, Bluetooth, camera, OCR và kết nối dịch vụ AI thật trong đợt này. Nên ưu tiên các trường hợp này trước khi phát hành.

Mã SHA-256 của APK cài thử gồm `13a2b38a4ab8d0ed3e45d6e54ef68c471d3a1d11d302aec2290ce9466bbaeec6`.

---

## Các lần kiểm thử trước

# Jovi 3.0.0 Beta 2 · Kiểm thử ngày 28/12/2026

**Bản thử nghiệm Android 10 trở lên** · Mã phiên bản 29

Tệp cài đặt là **Jovi-3.0.0-beta.2.apk**. Đã kiểm tra chữ ký thử nghiệm trùng với APK Beta 1 đi kèm dự án. Nếu điện thoại báo khác chữ ký, hãy giữ ứng dụng cũ để tránh mất dữ liệu. Hai tệp có tên unsigned cần ký riêng trước khi phát hành.

## Lỗi và cách kiểm tra lại

| Tình huống | Kết quả mong đợi sau khi sửa |
| --- | --- |
| Bật tra cứu và lưu, hỏi một câu công khai | Phản hồi thành công có nguồn hợp lệ và qua bộ lọc riêng tư được lưu kèm ghi công. Mã bài Wikipedia và ngày dự báo hợp lệ không làm mất kết quả. |
| Tắt mạng và hỏi lại | Báo lỗi trong phiên. Lỗi không được ghi vào kho hỏi đáp. |
| Đổi từ Nova sang Aurora | Lượt cũ giữ tên Nova. Lời chào mới và hộp hỏi thời lượng dùng Aurora. Tên hiển thị không thay đổi danh sách từ đánh thức. |
| Xóa lịch sử khi đang nhập | Hủy giữ bản nháp. Xác nhận xóa cả phiên, bản nháp và kho lưu. Xóa một mục sau khi đổi tên vẫn khớp với bản lưu. |
| Nhập hơn 500 ký tự | Hiển thị giới hạn và giữ nội dung để chỉnh sửa. |
| Mở tài liệu khác | Giữ văn bản cũ khi đọc tệp mới thất bại. Khi đổi tài liệu thành công, ô câu hỏi được đặt lại. |

## Kết quả thực tế

- Đạt 186/186 kiểm thử đơn vị Android thuộc 42 lớp và 22/22 kiểm thử máy chủ Node.js. Không bỏ qua bài nào. Máy chủ dùng dữ liệu mô phỏng.
- Build APK debug, APK release và AAB thành công. Lint ghi nhận 0 errors, 8 warnings. Cảnh báo gồm phiên bản Gradle, gợi ý KTX, số nhiều và khả năng truy cập của tiêu đề kéo thả.
- Android 10 giả lập đã xác nhận cài đè Beta 1 và giữ tên đã đặt, đổi tên, kiểm tra lời chào và nhãn cũ, hủy và xác nhận xóa bản nháp, hỏi tiếp thời lượng hẹn giờ theo tên mới, không lưu lỗi mất mạng sau khi mở lại, giữ nguyên yêu cầu trên 500 ký tự.
- Android 16 giả lập đã xác nhận chào đúng tên trên giao diện tiếng Việt, cài đè Beta 1 và giữ tên đã đặt, hủy và xác nhận xóa bản nháp, hỏi tiếp thời lượng hẹn giờ theo tên mới, giữ nguyên yêu cầu trên 500 ký tự.
- Android 10 đã nhận phản hồi Wikipedia có nguồn và tìm lại được câu hỏi sau khi khởi động lại. Đã xóa và mở lại để xác nhận lịch sử trống.

## Tối ưu

- Đưa các lần đọc, lưu, xóa lịch sử vào cùng hàng đợi. Kiểm tra lại giới hạn 30 mục và 7 ngày khi đọc, ghi. Tránh ghi hai lần khi cùng lúc có dữ liệu hết hạn và dữ liệu mới.
- Tái sử dụng kết quả lọc lịch sử khi chuỗi tìm kiếm và danh sách giữ nguyên.
- Tính điểm từng câu một lần trước khi sắp xếp. Khi hỏi về tài liệu chỉ giữ ba câu phù hợp nhất. Giữ thứ tự xuất hiện khi bằng điểm. Giảm việc dựng lại văn bản gốc khi chạy phân tích.
- Giải phóng ảnh trang PDF sau khi tác vụ nhận dạng kết thúc, kể cả khi người dùng hủy trong lúc chờ.

## Giới hạn

Chưa đo tốc độ, RAM hoặc pin trên điện thoại thật. Chưa kiểm tra trực tiếp camera, Bluetooth, cuộc gọi, gửi tin, chất lượng nhận giọng, dịch vụ dự báo và máy chủ AI thực tế trong lần này. Cần thử TalkBack và các quyền trên thiết bị đích trước khi phát hành.

---

## Báo cáo cũ · Chỉ áp dụng cho Beta 1

# Jovi 3.0.0-beta.1 · Kiểm thử ngày 28/12/2026

**Có thể cài thử trên Android 10 trở lên. Chưa đủ bằng chứng nghiệm thu bản ổn định.** Bản beta gộp các thay đổi của lộ trình vào một lần nâng cấp từ 1.8.0. Các số 1.8.1 đến 2.6 bên dưới là mốc đối chiếu, không phải các bản đã phát hành riêng.

## Cài và thử tính năng đặt tên

Cài Jovi-3.0.0-beta.1.apk, mã phiên bản 28, ký bằng khóa thử nghiệm. Hai tệp có chữ unsigned dành cho quy trình ký phát hành. Không gỡ bản cũ khi Android báo khác chữ ký nếu còn dữ liệu cần giữ.

1. Nhập tên, ví dụ Luna, nhấn **Bắt đầu**. Hỏi “Bạn tên gì?” khi tra cứu đang tắt. Đóng hẳn rồi mở lại để kiểm tra.
2. Vào **Cài đặt → Tên, ảnh đại diện và giao diện**, chỉnh thông tin hoặc chọn **Khôi phục tên Jovi**, sau đó lưu.
3. Tên hiển thị có thể tùy chọn trong giới hạn 32 ký tự, phải có chữ cái. Để gọi bằng giọng nói, chọn trong danh sách 30 tên, vào **Cài đặt → Câu đánh thức và giọng nói → Thử gọi**. Cho phép nhận tên và bật nghe nền nếu cần. “Jovi Jovi” vẫn dùng được khi bật nghe nền. Mô hình tiếng Anh ước lượng âm “ơi” bằng “oy”, nên độ chính xác cần đo thực tế.

## Bằng chứng

| Kiểm tra | Kết quả |
|---|---|
| Mốc gốc | Git cục bộ 13f7c8a, thẻ jovi-1.8.0-baseline. 147/147 kiểm thử đơn vị Android đạt. |
| Bản beta | 175/175 kiểm thử đơn vị Android thuộc 39 lớp và 22/22 kiểm thử Node.js đạt. Không có bài bỏ qua. Máy chủ dùng dữ liệu mô phỏng. |
| Gradle | Build debug, release APK và AAB thành công. Lint debug có 0 lỗi, 8 cảnh báo gồm 5 gợi ý KTX, phiên bản Gradle, số nhiều tiếng Anh và xử lý chạm ở khung nổi. Gradle báo API cũ trước khi nâng lên 10. |
| Android 10, API 29 x86_64 | Đã cài đè 1.8.0-beta bằng APK debug, mở hướng dẫn, đặt Nova, dừng tiến trình và mở phím tắt Chat. Nhập “who are you” khi tra cứu tắt, nhận “Hello! I’m Nova, your personal assistant.” Chưa chứng minh di chuyển đầy đủ dữ liệu cũ. |
| Sổ tay | Đã lưu ghi chú thử JoviTest trên Android 10 và kiểm tra ghi chú vẫn còn sau khi dừng hẳn rồi mở lại ứng dụng. Đã xóa và kiểm tra danh sách trống. |
| Android 16, API 36 x86_64 | Có tên Luna sau cài đè bản thử nghiệm. Kiểm tra màn hình chính tiếng Việt, Tiện ích, Kịch bản và Tài liệu. Đã quan sát giao diện tiếng Anh ở chế độ tối, chữ 145% trong quá trình phát triển. |
| Camera | Ứng dụng camera hệ thống từng gặp lỗi trên máy ảo có 0 camera dù hệ thống báo hỗ trợ. Đã kiểm tra danh sách camera trước khi mở. Thử lại vẫn ở màn hình Tài liệu. Chưa kiểm tra chất lượng ảnh thật. |
| Đóng gói | APK thử nghiệm đã xác minh chữ ký v2. Đã so sánh SHA-256 của ba tệp với bản build và kiểm tra toàn vẹn ZIP. AAB và APK release chưa ký phát hành. |

## Đối chiếu mười giai đoạn

| Mốc | Có trong bản beta | Chưa nghiệm thu |
|---|---|---|
| 1.8.1 | Sao lưu Git, chạy kiểm thử gốc, thêm kiểm thử hồi quy, sửa xử lý camera và chuyển trạng thái | Kiểm tra toàn bộ tính năng cũ với SIM, quyền bị thu hồi và khóa màn hình |
| 1.9 | HomeModel, StateFlow, tách hồ sơ và lưu trữ, quản lý bản giải nén Vosk, nút dừng nghe nền | MVVM toàn ứng dụng, tải gói nhận dạng mới, đo rò bộ nhớ và tối ưu dung lượng. APK debug tăng từ 127,3 lên 199,5 MB |
| 2.0 | Compose và Material 3 cho giao diện chính, đặt tên, xưng hô, màu, ảnh đại diện có sẵn, lịch sử, hội thoại, khung nổi và hiệu ứng trạng thái | Một số màn hình phụ vẫn dùng Android Views. Cần thử máy tính bảng, TalkBack, hiệu ứng theo âm thanh đọc và độ mượt |
| 2.1 | Tên đánh thức có danh sách, thử gọi, hỗ trợ dừng, sửa lệnh, chỉnh giọng theo thiết bị | Thử ba miền, câu dài, TV, tiếng ồn, Bluetooth, đo tỷ lệ gọi sai. Chưa so sánh Whisper.cpp, Silero VAD và mô hình đánh thức riêng |
| 2.2 | Hỏi tiếp một số chủ đề trong phiên, xử lý câu mơ hồ, lưu hỏi đáp tùy chọn, lọc dữ liệu và giới hạn thời gian máy chủ | Chưa hỗ trợ ngữ cảnh tự do xuyên mọi ứng dụng, chưa kiểm chứng Gemini thật. Bản tiêu chuẩn dùng Wikipedia và Open-Meteo khi bật |
| 2.3 | Bổ sung xử lý thiết bị, bản đồ, kiểm soát thao tác nhạy cảm, danh bạ và thông báo | Cần chạy đầu cuối với ứng dụng bên thứ ba, YouTube, TikTok, SMS và cuộc gọi thật. Mở ứng dụng đích chưa chứng minh thao tác bên trong đã thành công |
| 2.4 | Sổ tay, nhắc theo ngày, tuần, tháng, ghi chú giọng nói thành chữ, widget, phím tắt, chế độ lái xe, Health Connect và kịch bản có bước xem lại | Mẫu chỉ ghép các bước hỗ trợ như pin, âm lượng, độ sáng, nhạc, chỉ đường. Chưa ghép đủ mọi ví dụ thời tiết, lịch, tài liệu, hẹn giờ và sức khỏe. Cần thử thông báo dài hạn và dữ liệu sức khỏe thật |
| 2.5 | Ảnh, OCR, chia sẻ tệp, PDF, DOCX, TXT, dịch Anh–Việt, trích câu liên quan, ôn tập | Giới hạn 20 MiB, 12 trang PDF, 60.000 ký tự. Hỏi đáp dựa vào trích đoạn. Chưa kiểm định chất lượng giải thích hình ảnh, OCR và dịch trên bộ tài liệu thực tế |
| 2.6 | Sổ tay và lịch sử hỏi đáp tùy chọn dùng AES-GCM với Android Keystore. Tra cứu ban đầu tắt, có cơ chế xác thực cài đặt, bộ lọc và quyền theo ứng dụng | Cần kiểm toán độc lập, xác thực trên máy thật, hoàn thiện công bố quyền riêng tư và xét duyệt Google Play |
| 3.0 | APK cài thử và hai gói chờ ký. Hướng dẫn, mã nguồn và kết quả kiểm tra đi kèm | Cần khóa phát hành của chủ ứng dụng và kiểm định thực tế trước khi phân phối |

## Điều kiện để chốt bản ổn định

- Đo trên điện thoại thật cấu hình thấp và tầm trung, gồm các dòng Samsung, Xiaomi, OPPO, Vivo có thể tiếp cận. So sánh bản gốc và beta với cùng kịch bản, dữ liệu và thời lượng. Một lần mở lạnh Chat trên máy ảo Android 10 mất 2,361 giây. Chưa đạt bằng chứng cho mục tiêu dưới 2 giây trên máy tầm trung, lệnh dưới 500 ms, 60 FPS hay 99,5% phiên không sự cố.
- Đo pin, nhiệt độ, RAM và số lần đánh thức sai khi để qua đêm. Kiểm tra mất mạng, mạng yếu, cuộc gọi xen ngang, tác vụ nền sau khởi động lại, chuyển tai nghe và tắt quyền giữa lệnh. Chỉ dùng tài khoản và số thử nghiệm được phép.
- Kiểm tra nâng cấp có sẵn dữ liệu thật được sao lưu và chữ ký tương thích. Kiểm tra quy định SMS, Trợ năng, Health Connect, mic nền, biểu mẫu An toàn dữ liệu, giao diện nguồn tìm kiếm và chính sách riêng tư trước khi ký.
- Các cổng kiểm thử có thể chạy lại trong thư mục gốc bằng JDK tương thích, Android SDK 36.1 và Node.js 22 trở lên.

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease
node --test server/*.test.mjs
~~~
