# Jovi 4.2.0 Beta

**Một tệp cài cho Android 10 trở lên** · Mã 57 · vn.jovi.assistant

Cài Jovi-4.2.0-beta-FullUniversal.apk (804,9 MB). Bản thử đã tối ưu R8, tắt chế độ gỡ lỗi và dùng chứng thư thử nghiệm. Nếu đang dùng bản thử có cùng chữ ký, chọn cập nhật để giữ dữ liệu. Nếu Android báo xung đột chữ ký, giữ nguyên bản đang dùng và sao lưu dữ liệu quan trọng trước khi cân nhắc gỡ. Chỉ bật quyền cài từ nguồn tin cậy khi cần và tắt lại sau khi cài.

Gói có nhận dạng tiếng Việt và tiếng Anh cùng Qwen3 0.6B. Cần thêm chỗ trống để Android cài, giải nén và tạo bản sao mô hình lần đầu. Chat sinh văn bản cần Android 64 bit trên ARM64 hoặc x86-64 và đủ RAM. Việc tính toán theo mẫu không phụ thuộc Qwen. Trong **Quản lý mô hình AI**, tùy chọn **Tự chọn theo RAM** cân nhắc lượng bộ nhớ trống, nhiệt độ, tiết kiệm pin và các gói có trên máy. Bản cài này chưa kèm trọng số 1.7B hay 4B.

## Thử trong hai phút

| Mở ở đâu | Nhập hoặc nói | Điều cần kiểm tra |
| --- | --- | --- |
| Trang chủ | Mua 3 cái bánh mỗi cái 20k hết bao nhiêu? | 60.000 đồng |
| Chat AI, bật Ngữ cảnh | Mua 2 ly trà sữa mỗi ly 25k giảm 10% thêm phí ship 5k hết bao nhiêu? | 50.000 đồng |
| Hỏi tiếp ngay | Còn 20%? | 45.000 đồng. Tiền hàng giảm còn 40.000 đồng rồi cộng phí giao. |
| Hỏi tiếp | Giải thích cách tính | Xem lại số lượng, mức giảm và phí. |
| Chat AI | Đi 120 km với vận tốc 60 km/h mất bao lâu? | 2 giờ |
| Trang chủ | Ừm mở YouTube, à không mở Zalo nha | Chỉ xét Zalo. Kiểm tra đích trước khi xác nhận. Nếu thiếu ứng dụng, Jovi dừng. |
| Chat AI | Viết một câu chúc ngủ ngon | Chờ câu trả lời. Chạm **Dừng trả lời** để khôi phục bản nháp nếu cần chỉnh câu hỏi. |

Câu hỏi tính toán, chuyển đổi, dữ kiện có sẵn dùng bộ xử lý cục bộ. Qwen tạo văn bản cho câu hỏi mở và có thể trả lời sai. Jovi không tự điều khiển điện thoại từ Chat AI. Trên Trang chủ, chỉ các mẫu lệnh được hỗ trợ mới có thể dẫn đến thao tác. Khi sửa ý, hãy nói rõ đích cuối. Câu phủ định hay sửa nhiều lần có thể cần bạn nói lại.

## Thử Ghi nhớ

1. Vào **Trò chuyện AI trên máy → Ghi nhớ → Bật ghi nhớ**. Chọn **Thêm ghi nhớ → Thói quen**, nhập “Đi bộ mỗi sáng” rồi chọn **Lưu**.
2. Đóng ứng dụng, mở lại và hỏi “Buổi sáng mình thường làm gì?”. Có thể thêm sở thích “Đọc sách” rồi hỏi “Gợi ý theo thói quen và sở thích của mình”.
3. Muốn bỏ thông tin đã lưu, chọn **Xóa** ở mục tương ứng hoặc **Tắt và xóa tất cả ghi nhớ**.

Tính năng mặc định tắt. Tối đa 12 mục do bạn chủ động nhập và lưu, mã hóa bằng khóa do Android Keystore quản lý. Ghi nhớ được hiển thị riêng. Các mục đã lưu không được đưa vào Qwen, tra mạng hoặc đọc to. **Chat mới** và **tắt ngữ cảnh** không xóa mục đã lưu. Thói quen không tự tạo báo thức. Tránh nhập mật khẩu, mã xác thực và nội dung riêng tư. Bàn phím, mic hệ thống và dịch vụ đọc văn bản do bạn chọn có thể dùng mạng.

## Cách kiểm tra kết quả

Xem Jovi-4.2.0-beta.html để đối chiếu bản 4.1.1. Kho kiểm thử đi kèm có danh sách ca kiểm thử, kết quả Android, nguồn dữ liệu phép đo giọng nói và mã SHA-256. Mỗi điều kiện âm thanh dùng lại 25 mẫu tổng hợp, nạp trực tiếp vào bản debug trên máy ảo. Đánh giá số câu khớp nguyên văn riêng với số câu chốt được. Cần thử trên điện thoại để đánh giá mic, tốc độ, mức tiêu thụ pin và khả năng nghe khi có tiếng ồn thật.

## Dựng lại

Giải nén mã nguồn. Xem README.md, app/build.gradle và qa/voice25/README.md để chuẩn bị SDK, NDK, gói mô hình và dữ liệu kiểm thử. ZIP nguồn không chứa trọng số lớn, khóa ký, bộ nhớ người dùng, bộ nhớ đệm Gradle hay PCM ngoài Git. APK đã đóng gói dùng trực tiếp được. Các lệnh bên dưới chạy sau khi chuẩn bị môi trường Android.

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease :app:verifyJoviReleasePrivacy :app:assembleRelease
python -B qa\voice25\test_run.py -v
~~~

Tệp APK release tạo từ mã nguồn cần chữ ký riêng trước khi cài. Đừng thay ứng dụng chính bằng bản tự ký nếu bạn cần giữ dữ liệu của bản đang cài.
