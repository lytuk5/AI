# Bàn giao kiểm thử Jovi AI Mobile ngày 30/12/2026

## Cấu hình đội

Codex trên máy phát triển đã liệt kê `jovi-ai-mobile` trong phạm vi dự án và báo trạng thái bật. Đã đọc được 19 cấu hình TOML, trong đó có đủ tám thành viên của [đội AI và ứng dụng di động](../.agents/skills/jovi-ai-mobile/SKILL.md). Phép kiểm tra cấu hình chưa xác nhận việc chạy đồng thời tám trợ lý.

## Kết quả kiểm thử Jovi

Trên Windows, lệnh dưới đây đã chạy thành công 2.554 bài kiểm thử đơn vị trong 131 lớp của bản Mini ARM64, không bỏ qua bài nào. Có tám bài trong `WakeContextTest`.

```powershell
.\gradlew.bat -PjoviMini=true -PjoviArm64=true :app:testDebugUnitTest --offline --console=plain --max-workers=2
```

Thử riêng bộ phát hiện từ gọi bằng Vosk trên máy tính, dùng mô hình tiếng Việt nhỏ 0.4, bí danh Luna và các mẫu PCM tổng hợp trong thư mục làm việc. Bảng ghi kết quả cho **mỗi** trạng thái của cờ báo đang phát âm thanh. Hai trạng thái cho cùng số đếm. Việc bật cờ chỉ kiểm tra nhánh xử lý, chưa mô phỏng tiếng phát từ loa lọt vào mic.

| Điều kiện | Phát hiện đúng từ gọi | Kích hoạt nhầm | Chuyển được phần câu hỏi sau từ gọi |
| --- | --- | --- | --- |
| Âm thanh gốc | 6/6 | 0/10 | 5/5 |
| Thêm nhiễu | 6/6 | 0/10 | 5/5 |
| Giảm biên độ còn ¼ | 6/6 | 0/10 | 4/5 |

Trước khi tăng yêu cầu về độ tin cậy cho từ gọi xuất hiện muộn, mẫu số 37 có nhiễu kích hoạt nhầm. Mẫu này đã qua khi thử lại. Mẫu số 26 hỏi ngày tháng ở âm lượng nhỏ vẫn có lần bị bỏ sót. Kết quả thay đổi khi chạy riêng mẫu này. Cần kiểm tra lặp lại theo nhiều thứ tự và giữ cả các mẫu có cách phát âm gần giống tên Jovi.

### Giới hạn và phép thử tiếp theo

- Bảng đo việc chuyển đoạn âm thanh. Chưa chấm nội dung câu trả lời. Năm câu hỏi dùng mã 25–29 theo danh sách `COMBO` trong [quy trình kiểm thử giọng nói](../qa/voice25/run.py). Hai tình huống 30 và 31 cần kiểm tra riêng ở bước xác nhận và thực thi.
- Bộ thử máy tính dùng Vosk 0.3.45 thiếu tùy chỉnh thời gian kết thúc câu của Android. Dữ liệu và mã thử cục bộ nằm trong `work/wake411-check/probe`, `work/qa13/e2e13/assets` và `work/combo14/assets`. Thư mục `work` không được lưu trong Git.
- Để đánh giá toàn bộ luồng, dùng [hướng dẫn máy ảo](../qa/voice25/README.md), sau đó kiểm tra trên điện thoại với giọng vùng miền, tiếng quạt và loa đang phát. Ghi riêng các lần bỏ sót, kích hoạt nhầm, trả lời sai và độ trễ.
