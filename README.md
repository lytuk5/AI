# Jovi

Trợ lý giọng nói tiếng Việt cho Android 10 trở lên. Jovi có thể mở ứng dụng theo tên, thao tác trên màn hình có hỗ trợ Trợ năng, gửi yêu cầu cho ứng dụng Đồng hồ và đọc dữ liệu sức khỏe theo yêu cầu.

## Gọi Jovi khi đang dùng điện thoại

1. Trong Jovi, chọn **Thiết lập gọi Jovi bằng giọng nói**. Cấp quyền micrô và thông báo nếu được hỏi rồi bật dịch vụ **Điều khiển giọng nói Jovi** trong Trợ năng.
2. Về màn hình chính hoặc mở ứng dụng khác khi điện thoại đang mở khóa. Nói **“Jovi Jovi”**.
3. Khi khung chat ở góc trên bên phải hiện **Đang nghe…**, nói lệnh như **“Mở YouTube”**. Jovi sẽ hiện câu nhận được trong khung.

Mặc định Jovi chỉ nghe câu gọi khi màn hình sáng và điện thoại đã mở khóa. Để tiếp tục nghe khi màn hình tắt, bật **Nghe “Jovi Jovi” khi tắt màn hình** và hoàn tất thiết lập micrô, thông báo và Trợ năng. Khi nhận câu gọi, Jovi bật màn hình. Nếu điện thoại khóa, Android yêu cầu mở khóa trước khi Jovi nghe lệnh. Chế độ này có thể tốn pin hơn. Với tiếng Việt, khung thử nhận dạng giọng nói của Android trước và chuyển sang Vosk ngoại tuyến khi phù hợp.

## Hỏi đáp trực tuyến

Gọi **“Jovi Jovi”**, rồi hỏi **“Tại sao bầu trời có màu xanh?”**. Khung nổi hiện lời nói nhận dạng được và câu trả lời. Jovi đọc thành tiếng nếu máy có giọng ngoại tuyến phù hợp.

Jovi xử lý lệnh Android trước. Với câu hỏi nhận diện được, Jovi gửi phần văn bản của câu hỏi tới Gemini qua Internet. Tính năng hỏi Gemini không có lịch sử hội thoại và không bật Google Search.

## Lệnh chung

Các tích hợp được hỗ trợ bật mặc định. Những quyền cần thiết vẫn do người dùng cấp trong Android.

- Nói **Mở Lịch**, **Đọc màn hình**, **Bấm Tìm kiếm**, **Nhập cà phê**, **Cuộn xuống** hoặc **Quay lại**. Nút cần có nhãn duy nhất, còn lệnh nhập cần ô văn bản đang được chọn.
- Nói **Đặt báo thức lúc 7 giờ 30** hoặc **Hẹn giờ 5 phút**. Ứng dụng Đồng hồ trên máy xử lý yêu cầu.
- Jovi chặn các ứng dụng tài chính nhận diện được theo tên và mã gói, đồng thời giới hạn thao tác trên màn hình hệ thống và các trường nhạy cảm nhận diện được. Vào **Ứng dụng loại trừ khỏi điều khiển giọng nói** để chặn thêm ứng dụng. Việc phân loại tự động có thể bỏ sót tên hoặc mã gói mới.

## Sức khỏe

Trong Jovi, mở **Kết nối dữ liệu sức khỏe** và cấp quyền đọc trong Health Connect. Sau đó thử **Hôm nay tôi đi bao nhiêu bước?**, **Đêm qua tôi ngủ bao lâu?** hoặc **Nhịp tim gần nhất của tôi?**. Các số liệu phụ thuộc vào nguồn đã đồng bộ. Jovi hiển thị kết quả và có thể đọc tiếng Việt nếu máy có giọng đọc ngoại tuyến.

## Đọc thành tiếng

- **Đọc tin nhắn vừa nhận** đọc nội dung xem trước mới nhất còn trong thông báo SMS mặc định, Messenger, Zalo hoặc WhatsApp. Cấp quyền **Đọc tin nhắn Jovi** trong cài đặt quyền đọc thông báo. Jovi chỉ lấy nội dung khi bạn yêu cầu.
- **Đọc file** mở trình chọn tệp Android. Chọn tệp văn bản UTF-8 (.txt) tối đa 100.000 ký tự. Bạn có thể thử **Bấm [tên tệp]** nếu trình chọn tệp cung cấp nhãn tương ứng cho Trợ năng.
- **Dừng đọc** dừng phát. Tính năng dùng giọng đọc ngoại tuyến phù hợp với ngôn ngữ Jovi.

## Gọi điện và trả lời

- Trong cài đặt Jovi, chọn **Cấp quyền danh bạ và gọi điện**. Gọi **“Jovi Jovi”**, rồi nói **“Gọi cho Mai”**. Nếu trùng tên hoặc có nhiều số, nói **“Chọn số 2”**. Sau khi nghe tên và bốn số cuối, nói **“Gọi đi”** hoặc **“Hủy”**.
- Sau khi Jovi đọc xong tin nhắn, gọi lại Jovi và nói **“Trả lời là tôi đang trên đường”**. Kiểm tra tên cuộc trò chuyện và nội dung, sau đó nói **“Gửi đi”** hoặc **“Hủy”**. Ứng dụng nhắn tin phải cung cấp nút trả lời trực tiếp và thông báo phải còn hiệu lực.
- Khi Jovi được đặt làm trợ lý mặc định, thao tác gọi trợ lý của Android có thể mở khung Jovi nếu Trợ năng và quyền mic đã bật.

## Thử TikTok

1. Mở Jovi, chạm **Nói với Jovi** và cấp quyền micrô.
2. Bật dịch vụ **Điều khiển giọng nói Jovi** trong Trợ năng.
3. Nói “Jovi, mở TikTok”. Khi đang ở bảng tin TikTok, chạm nút **Jovi** rồi nói “Video tiếp theo” để vuốt lên.

## Tìm trên YouTube

- Trong Jovi, chạm **Nói với Jovi** rồi nói “Jovi, tìm bài hát Believer trên YouTube”.
- Trong YouTube, gọi **“Jovi Jovi”** hoặc chạm nút **Jovi** rồi nói “Tìm video cách pha cà phê”.
- Trong khung gọi rảnh tay, nói **“Tìm trên YouTube”** để Jovi hỏi bạn muốn tìm gì rồi tự nghe câu trả lời. Bạn cũng có thể nói **“Mở YouTube rồi tìm nhạc Trịnh”**.
- YouTube mở màn hình kết quả. Chạm **Jovi** rồi nói “Mở kết quả thứ hai” để mở video thứ hai đang hiển thị. Khi đang xem, chạm nút **Jovi** và nói “Tạm dừng” hoặc “Phát tiếp”.

## Phạm vi phát triển

- Xác minh độ ổn định và mức tiêu thụ pin của câu gọi khi màn hình tắt trên điện thoại thật.
- Quản lý cuộc gọi SIM khi người dùng chọn Jovi làm ứng dụng Điện thoại mặc định.
- Tích hợp Messenger, Zalo, WhatsApp và SMS để nhận diện người gửi, tìm người theo tên, ghi nguyên văn, đọc lại rồi gửi sau xác nhận.
- Dùng tính năng tự điền của Android cho ứng dụng được phép. Ứng dụng ngân hàng nằm ngoài phạm vi tích hợp.

Các mục trên đang chờ triển khai hoặc xác minh.

## Build

Trên Windows, chạy `.\gradlew.bat :app:assembleDebug` với Android SDK 36.1 và JDK 21. Khi chưa có dữ liệu build, Gradle tải hai mô hình Vosk cho câu gọi và nhận dạng tiếng Việt, kiểm tra SHA-256 rồi đóng gói vào APK. APK debug nằm tại `app/build/outputs/apk/debug/app-debug.apk`.

## Xác minh

Cài APK debug trên thiết bị hoặc máy ảo, cấp quyền micrô và bật Trợ năng theo hướng dẫn trên.

1. Khi điện thoại đang mở khóa, nói **“Jovi Jovi”**. Kiểm tra khung nổi hiển thị chữ nhận dạng. Tắt màn hình khi khung đang mở, rồi mở khóa và gọi Jovi lần nữa.
2. Kiểm tra Jovi mở ứng dụng theo tên. Thử lệnh TikTok và YouTube ở các mục trên khi những ứng dụng này đã được cài.
3. Trên điện thoại thật, thử lại câu gọi, lệnh tiếng Việt và chuyển sang nhận dạng ngoại tuyến khi dịch vụ nhận dạng của Android không khả dụng.

Xem [nhật ký thay đổi](CHANGELOG.md) để biết kết quả đã xác minh.

## Triển khai hỏi đáp

Chạy `node server/jovi-ai.mjs` với khóa dự án trong biến môi trường `GEMINI_API_KEY` của máy chủ. Dịch vụ mặc định nghe tại `127.0.0.1:8080`. Đưa tuyến `POST /v1/question` ra qua HTTPS và đặt `JOVI_AI_ENDPOINT` thành URL đầy đủ của tuyến khi build APK. Bản build thiếu URL vẫn chạy lệnh Android và báo hỏi đáp trực tuyến chưa khả dụng. Máy chủ giới hạn lưu lượng theo tiến trình, vì vậy môi trường nhiều bản sao cần giới hạn chung tại cổng HTTPS.
