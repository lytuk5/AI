# Máy chủ hỏi đáp Jovi

Máy chủ tùy chọn này dùng Gemini và Google Search để tra cứu câu hỏi kiến thức. APK không chứa khóa Google. Máy chủ không đọc danh bạ, thông báo hay điều khiển thiết bị.

## Chạy thử

1. Dùng Node.js 22 trở lên. Kiểm tra bằng `node --test server/jovi-ai.test.mjs` từ thư mục gốc dự án. Các ca kiểm thử dùng dữ liệu giả lập, không cần khóa.
2. Đặt biến môi trường `GEMINI_API_KEY` trên máy chủ bằng trình quản lý bí mật. Mặc định dùng `gemini-4-hydrogen`. Có thể đổi `GEMINI_MODEL` sang mô hình hỗ trợ Google Search. Hãy xem [chi phí tra cứu](https://ai.google.dev/gemini-api/docs/google-search?generate-content=true) trước khi bật.
3. Chạy `node server/jovi-ai.mjs`. Dịch vụ mặc định chỉ nghe tại `127.0.0.1:8080`. Khi kết nối điện thoại, dùng cổng HTTPS riêng có kiểm soát truy cập và đặt `JOVI_AI_ENDPOINT` thành URL HTTPS đầy đủ đến `/v1/question` trước khi build Android.

## Phản hồi

Gửi POST với Content-Type `application/json` và trường `question` tối đa 1.000 ký tự. Mỗi câu trả lời hợp lệ có ba trường.

- `answer` chứa văn bản để hiển thị và đọc. Máy chủ yêu cầu các đoạn nội dung phải có tham chiếu web hợp lệ từ Gemini. Kiểm tra này không đảm bảo mọi thông tin trong nguồn đều chính xác.
- `sources` chứa các cặp `title` và `url` tương ứng với nguồn đã trích. Máy chủ không truy cập các liên kết này.
- `searchSuggestions` chứa HTML và CSS gợi ý do Google cung cấp. Theo [điều khoản Google](https://ai.google.dev/gemini-api/docs/terms#grounding-with-google-search), ứng dụng cần hiển thị đầy đủ gợi ý đi kèm kết quả cho đúng người hỏi. Dùng trình hiển thị cô lập, tắt JavaScript và quyền đọc tệp. Nếu không thể hiển thị gợi ý, không trình bày kết quả đó.

Khi thiếu căn cứ, bị bộ lọc chặn hoặc vượt giới hạn, máy chủ trả 200 với văn bản và danh sách nguồn trống. Các lỗi 400, 429, 502 và 503 lần lượt báo câu hỏi không hợp lệ hoặc có dấu hiệu chứa dữ liệu riêng tư, vượt hạn mức, lỗi nhà cung cấp và thiếu cấu hình máy chủ.

## Trước khi triển khai

Máy chủ không xác thực người gọi và không nên công khai trực tiếp. Giới hạn mặc định của mỗi tiến trình là 30 câu mỗi phút và 4 câu đồng thời. Cần bảo vệ cổng HTTPS, giới hạn tổng chi phí, tắt ghi nội dung yêu cầu và phản hồi tại proxy. Chỉ chuyển câu hỏi công khai sau khi người dùng đồng ý. Google có thể lưu dữ liệu theo điều khoản của dịch vụ. Bộ lọc dữ liệu riêng tư chỉ phát hiện một số mẫu phổ biến.
