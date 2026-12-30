# Jovi 4.1.1 Beta

Android 10 trở lên · Mã 56 · 30/12/2026

**Để thử ngay trên điện thoại ARM64, chọn Full ARM64.** Gói này có nhận diện tiếng Việt, tiếng Anh và Qwen3 0.6B. Nếu chỉ cần ra lệnh, tính toán và tra cứu dữ kiện cục bộ, chọn Lite. Khi chưa rõ kiến trúc CPU, chọn bản Universal tương ứng. Chat sinh văn bản bằng Qwen cần ARM64 hoặc x86-64.

## Cách cài

| Gói | ARM64 | Universal | Dữ liệu có sẵn |
| --- | ---: | ---: | --- |
| Full | 725,9 MB | 804,8 MB | Giọng Việt, Anh và Qwen3 0.6B |
| Lite | 201,3 MB | 280,2 MB | Giọng Việt, Anh |
| Mini | 49,9 MB | 128,8 MB | Gõ lệnh trước, tự nạp gói cần dùng |

Chỉ cài một APK. Các bản dùng cùng mã gói vn.jovi.assistant. Giữ dữ liệu quan trọng nếu Android báo khác chữ ký, tránh gỡ ứng dụng chính để cài bản thử. Dung lượng bảng trên tính theo MB thập phân của tệp APK. Máy cần thêm chỗ trống để giải nén, lưu dữ liệu và chạy mô hình.

- **Mini** · Chạm mic, chọn nạp tiếng Việt rồi chọn tệp Jovi-Voice-vi-v1.zip còn nguyên. Tiếng Anh dùng Jovi-Voice-en-v1.zip. Sau khi nạp xong, thử lại khi ngắt Internet.
- **Trò chuyện AI trên máy** · Chọn Quản lý mô hình AI. Dùng Tự chọn theo RAM để Jovi xét các gói có sẵn, RAM trống, nhiệt độ và chế độ tiết kiệm pin. Có thể chọn gói cố định. Máy vẫn có thể từ chối chạy nếu thiếu bộ nhớ hoặc quá nóng.
- **Nạp mô hình** · Chọn kích cỡ rồi chọn tệp. Gói 0.6B dùng Jovi-Qwen3-0.6B.onnx, 1.7B dùng Jovi-Qwen3-1.7B.onnx và 4B dùng Jovi-Qwen3-4B.onnx.data. Chừa thêm khoảng 560 MB, 1.460 MB hoặc 2.940 MB tương ứng ngoài tệp đã tải. Gói Full vẫn cần chỗ để tạo bản sao riêng trong lần chạy đầu.
- **Ghi nhớ** · Mặc định tắt. Mở Ghi nhớ trong Chat AI để bật. Chỉ lưu khi bạn bấm Lưu. Tối đa 12 mục, mã hóa trên máy bằng khóa do Android Keystore quản lý. Chat mới chỉ xóa phiên hội thoại. Để xóa thông tin đã lưu, chọn từng mục hoặc Tắt và xóa tất cả ghi nhớ. Không nhập mật khẩu hay mã xác thực.

## Thử trực tiếp

| Thao tác | Điều cần quan sát |
| --- | --- |
| Gõ “Tính 17 cộng 25” rồi hỏi “Giải thích cách tính” | Nhận kết quả 42 và lời giải thích. Khi thử trong Chat AI, bật Ngữ cảnh. |
| Hỏi “Thủ đô của Việt Nam là gì?” rồi “Thành phố đó thuộc miền nào?” | Hà Nội, sau đó là miền Bắc. Câu trả lời tra từ kho có tên nguồn. |
| Gõ “Đổi 2 km sang m” | Kết quả 2.000 m. Thử thêm phép tính có ngoặc và số phần trăm. |
| Nói “Mở Facebook, à thôi mở YouTube đi” ở Trang chủ | Jovi chỉ xét đích cuối. Kiểm tra ứng dụng và xác nhận trước khi mở. Nếu thiếu ứng dụng, luồng dừng. |
| Gõ “Nhắc anh nộp bài lúc 7 giờ sáng mai trong Jovi” | Trong bản nháp sửa thành 8 giờ tối và xem giờ mới. Sau khi lưu, sửa ngay thành 9 giờ tối, xác nhận và lưu. Chỉ có một mục vào 21 giờ. |
| Yêu cầu bật Bluetooth rồi giảm âm lượng | Android mở Cài đặt để bạn tự chỉnh Bluetooth. Quay lại, chọn Hủy nếu muốn bỏ bước còn lại. Hủy không đảo ngược phần vừa làm. |

Khi Jovi đang đọc, dùng **Ngắt lời và nói** để chuyển sang thu. Nút Dừng hủy lượt đang xử lý. Với số điện thoại, người nhận và nội dung nhạy cảm, hãy kiểm tra màn hình xác nhận. Chat AI chỉ trả lời bằng văn bản. Điều khiển thiết bị nằm ở Trang chủ.

## Ba ưu tiên chính

1. **Thu âm** · Jovi theo dõi nền âm thanh, nhận biết tiếng ù và điều chỉnh độ nhạy khi giọng nhỏ hoặc mức nền đổi đột ngột. Silero VAD hỗ trợ chờ khi nói tiếp. Câu chưa hoàn chỉnh khi hết thời gian bị hủy. Thử nghiệm RNNoise trước đây làm số câu có tiếng xì chép đúng giảm từ 17 xuống 8 trên 25 câu, nên bản này không bật RNNoise.
2. **Tiếng Việt** · Zipformer nhận diện chính, Vosk hỗ trợ đối chiếu. Bộ xử lý từ gọi kiểm tra vị trí và độ tin cậy để hạn chế nhận nhầm. Nếu thay đổi ý định, Jovi xem lại đích cuối và yêu cầu xác nhận trong các luồng được hỗ trợ.
3. **Trả lời ngoại tuyến** · Bộ tính xử lý thứ tự phép toán, phần trăm, đơn vị và câu hỏi nối tiếp. Kho kiến thức truy xuất dữ kiện theo mẫu, có nguồn. Câu hỏi cần dữ liệu mới hoặc thiếu căn cứ có thể bị từ chối. Mô hình tự sinh vẫn có thể trả lời sai. Các mục Ghi nhớ được xử lý riêng trên máy và không đưa vào lời nhắc cho Qwen.

Các lựa chọn cho thói quen đi ngủ có thể lưu hoặc xóa. Mỗi lượt chạy vẫn cần xác nhận. Tắt tra cứu mạng nếu chỉ muốn dùng dữ liệu cục bộ.

## Kiểm thử

- **2.554/2.554** bài kiểm thử đơn vị đạt. So với 4.0 beta02 có 2.490 tên giữ nguyên, một bài cập nhật quy tắc Bluetooth và thêm 63 bài. Trong tổng số có 1.100 biến thể đổi đích ứng dụng. Có thêm 38 bài kiểm thử máy chủ và 19 bài kiểm tra công cụ giọng nói đều đạt. Android Lint bản phát hành có 0 lỗi và 3 cảnh báo. Sáu APK qua kiểm tra chữ ký, quyền và kích thước. Đã đối chiếu nội dung hai gói giọng nói, mã SHA-256 của ba tệp Qwen và kiểm tra cấu hình 19 vai trò Codex.
- **Máy ảo Android 16 x86-64** · Sau cập nhật còn giữ tên Luna, tiếng Việt, trạng thái tắt mạng và tắt nghe nền. Cả Trang chủ và Chat AI đạt năm lượt nhập chữ ở ba dòng đầu bảng. Đã kiểm tra sửa lịch, lưu và xóa ghi nhớ thử, giao diện tối, lưu lựa chọn đi ngủ, hủy sau bước Bluetooth và giữ chế độ chọn mô hình. Khi sửa đích từ Facebook sang YouTube, máy ảo thiếu YouTube nên chỉ xác minh đến bước dừng an toàn.
- **Từ gọi** · Thử riêng trên máy tính với tên Luna, sáu mẫu có từ gọi và mười mẫu âm tính ở từng điều kiện. Trong mỗi nhóm âm gốc, thêm nhiễu và giảm biên độ, nhận 6/6 từ gọi và không kích hoạt nhầm trên 10 mẫu. Khi giảm biên độ còn một phần tư, chỉ chuyển được 4/5 câu hỏi theo sau. Phép thử chưa tái tạo tiếng loa thật lọt vào mic.
- **Đo bộ phát hiện âm thanh** · Bốn nhóm chỉ có nhiễu, mỗi nhóm 25 mẫu, đều không kích hoạt. Đây là kiểm tra riêng trên máy tính. Khả năng tìm được phần có tiếng nói và độ chính xác bản chép được chấm riêng.

### Kết quả tiếng Việt trên Android

| Điều kiện | Chốt câu | Chép đúng | Tỷ lệ đúng | Mục tiêu ban đầu |
| --- | ---: | ---: | ---: | --- |
| Giọng rõ | 25/25 | 25/25 | 100% | Đạt · 100% |
| Giọng rất nhỏ | 25/25 | 23/25 | 92% | Đạt · ≥ 92% |
| Ù từ đầu | 25/25 | 24/25 | 96% | Đạt · ≥ 96% |
| Xì liên tục | 25/25 | 21/25 | 84% | Chưa đạt · ≥ 90% |
| Ù xuất hiện muộn | 25/25 | 23/25 | 92% | Đạt · chốt ≥ 96% |
| Rất nhỏ sau 200 ms yên lặng | 25/25 | 23/25 | 92% | Đo bổ sung |
| Rất nhỏ ngay sau tiếng xì | 25/25 | 18/25 | 72% | Đo bổ sung |
| Rất nhỏ, phát nhanh 1,25 lần | 25/25 | 14/25 | 56% | Đo bổ sung |

Máy ảo Android 16, x86-64, bản đo Lite Universal debug cùng mã 56. Bộ thử phát lại 25 câu tiếng Việt tổng hợp ở 8 điều kiện, không thực thi lệnh và không đi qua mic vật lý. Giữ riêng số câu chốt được và số câu khớp văn bản sau xử lý. Câu rút gọn, câu cần xem lại và kết quả trống đều không được tính là chép đúng. Ở nhóm ù muộn, chỉ tiêu ban đầu chỉ xét chốt câu. Phát nhanh còn thay đổi cao độ nên chưa đại diện cho người nói nhanh.

Bộ nhận dạng đầu cuối có thể chép sai dù đã nhận ra tiếng nói. Trong các bài đo bộ phát hiện riêng trên máy tính, ba nhóm có giọng nhỏ sau im lặng, sau tiếng xì hoặc phát nhanh đều tăng từ 0 lên 25 câu chốt được mỗi nhóm. Mốc 0 chỉ phản ánh bước phát hiện trên cùng bộ mẫu trước thay đổi. Xem bảng trên để biết số bản chép đúng trên Android.

### Mô hình và giới hạn

**Qwen3 0.6B** · Lần đầu hỏi viết lời chúc sinh nhật khi máy tính đang dựng APK, ứng dụng báo hết thời gian. Lần thử lại trên Full Universal sau khi dựng xong đã sinh được lời chúc trong 46,4 giây, tính cả thao tác giao diện. Thử nghiệm này chưa đủ để xác định nguyên nhân lần hết giờ.

Bản Full giữ 0.6B để giới hạn dung lượng cài ban đầu. Lần đo trước trên máy tính cho 1.7B đạt 23/32 câu, 4B đạt 22/32 và 0.6B đạt 12/32. Đây là phép đo thăm dò cũ trên CPU máy tính. Bản 4.1.1 đã xác minh tệp và logic chọn gói. Chưa đo lại 1.7B và 4B trên điện thoại. Chưa có số đo hệ thống về pin, nhiệt, độ trễ hoặc chất lượng mic thật với giọng Bắc, Trung, Nam cho bản này.

### Dựng lại và kiểm tra

Trên Windows, dùng JDK tương thích Gradle, Android SDK 36.1, NDK 28.2.13676358 và Python 3. Lần dựng đầu cần mạng để lấy thư viện và mô hình. Mã nguồn không kèm khóa ký riêng, thư mục dựng hoặc các tệp trọng số lớn. Chạy từng lệnh ở thư mục có settings.gradle.

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease
.\gradlew.bat -PjoviArm64=true :app:assembleRelease :app:verifyJoviReleasePrivacy
python -B qa\voice25\test_run.py
python -B qa\check_apk_size.py --variant FullArm64 app\build-full-arm64\outputs\apk\release\app-release-unsigned.apk
~~~

Bỏ -PjoviArm64=true nếu cần Universal. Thêm -PjoviLite=true hoặc -PjoviMini=true để chọn gói tương ứng. Bản dựng release mặc định chưa ký. Xem thêm qa/voice25/README.md để chạy lại với dữ liệu thử cục bộ. Trong Codex mở đúng thư mục dự án rồi gọi $jovi-ai-mobile để dùng quy trình đội tám vai trò nòng cốt. Quy trình này phục vụ phát triển ứng dụng trên máy tính.
