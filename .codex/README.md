# Đội phát triển Jovi trong Codex

Mở thư mục gốc chứa `settings.gradle` và `.codex` trong Codex. Khi dự án được tin cậy, bắt đầu một phiên mới. Gọi tên từng thành viên trong yêu cầu để Codex phân công việc. Các thành viên này hỗ trợ phát triển và kiểm thử mã nguồn. Chúng không chạy trên điện thoại sau khi cài APK.

| Thành viên | Phạm vi |
| --- | --- |
| [`jovi_android`](agents/jovi_android.toml) | Phụ trách giao diện, quyền Android, vòng đời ứng dụng và tích hợp tính năng Jovi. |
| [`jovi_voice`](agents/jovi_voice.toml) | Phụ trách nhận dạng giọng nói, từ khóa Jovi Jovi, xử lý tiếng Việt và hội thoại xác nhận. |
| [`jovi_device`](agents/jovi_device.toml) | Phụ trách quyền truy cập từng ứng dụng, Trợ năng, cuộc gọi, tin nhắn và thao tác trên màn hình. |
| [`jovi_research`](agents/jovi_research.toml) | Phụ trách phân loại câu hỏi, tìm nguồn trên mạng, lọc kết quả và tổng hợp câu trả lời có dẫn nguồn. |
| [`jovi_backend`](agents/jovi_backend.toml) | Phụ trách dịch vụ Node.js, tích hợp mô hình AI, API tìm kiếm và kiểm thử máy chủ. |
| [`jovi_qa`](agents/jovi_qa.toml) | Rà soát độc lập về quyền riêng tư, bảo mật, lỗi hồi quy và độ tin cậy trên Android lẫn máy chủ. |

## Ví dụ giao việc

> Hãy dùng đội Jovi để kiểm tra lệnh “Đọc tin nhắn mới nhất”. Giao jovi_voice kiểm tra nhận dạng và xác nhận, jovi_device kiểm tra quyền đọc và ứng dụng bị chặn, jovi_android kiểm tra việc hủy trên giao diện. Sau khi tích hợp, giao jovi_qa rà soát độc lập. Dùng tin nhắn giả và báo rõ kết quả trên máy ảo và phần cần thử trên máy thật.

> Giao jovi_research đánh giá nguồn trả lời câu “Vì sao trời mưa?” và jovi_backend kiểm tra phản hồi khi máy chủ hết thời gian chờ. Chia tệp trước khi sửa. Nhờ jovi_qa kiểm tra rằng câu hỏi chứa mã OTP không được đưa lên mạng.

## Phối hợp

Codex ở phiên chính thống nhất tiêu chí nghiệm thu, phân công mỗi tệp cho một người sửa tại một thời điểm và tích hợp kết quả. Khi cần kiểm tra toàn bộ, chạy ở thư mục gốc trên Windows với JDK 21, Android SDK 36.1 và Node.js đã cài.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test server/jovi-ai.test.mjs
```

Khi báo cáo, tách kết quả từ kiểm thử tự động, thao tác trên máy ảo và phép thử trên điện thoại thật. Ghi rõ dịch vụ mạng nào dùng dữ liệu giả và dịch vụ nào đã truy vấn trực tiếp.

Xem [hướng dẫn cấu hình tác nhân của Codex](https://developers.openai.com/codex/subagents/).
