# Máy chủ hỏi đáp và phân loại câu lệnh Jovi

Máy chủ tùy chọn này dùng Gemini và Google Search để tra cứu câu hỏi kiến thức. APK không chứa khóa Google. Máy chủ không đọc danh bạ, thông báo hay điều khiển thiết bị.

## Chạy thử

1. Dùng Node.js 22 trở lên. Kiểm tra bằng `node --test server/*.test.mjs` từ thư mục gốc dự án. Các ca kiểm thử dùng dữ liệu giả lập, không cần khóa.
2. Đặt biến môi trường `GEMINI_API_KEY` trên máy chủ bằng trình quản lý bí mật. Mặc định dùng `gemini-4-hydrogen`. Có thể đổi `GEMINI_MODEL` sang mô hình hỗ trợ Google Search. Hãy xem [chi phí tra cứu](https://ai.google.dev/gemini-api/docs/google-search?generate-content=true) trước khi bật.
3. Chạy `node server/jovi-ai.mjs`. Dịch vụ mặc định chỉ nghe tại `127.0.0.1:8080`. Khi kết nối điện thoại, dùng cổng HTTPS riêng có kiểm soát truy cập và đặt `JOVI_AI_ENDPOINT` thành URL HTTPS đầy đủ đến `/v1/question` trước khi build Android.

## Phân loại câu lệnh bằng Gemini

Chỉ gọi `POST /v1/intent` khi người dùng đồng ý dùng Gemini để phân loại câu lệnh. Quyền tra cứu kiến thức không thay thế sự đồng ý này. Ứng dụng nên ưu tiên quy tắc trên máy và lọc nội dung trước khi gửi. Không gửi lịch sử, lời đọc tin nhắn, nội dung màn hình, thông tin liên hệ hay lệnh riêng tư. Máy chủ nhận đúng một trường `text` tối đa 240 đơn vị UTF-16. Bộ lọc riêng của tuyến này từ chối chữ số, nhiều loại ký tự đặc biệt và những cụm từ có dấu hiệu riêng tư.

Ví dụ gửi `{"text":"Cho mình nghe nhạc thư giãn nhé"}` với Content-Type `application/json`. Kết quả có thể là `{"intent":"MUSIC_CHILL"}`. Máy chủ dùng cùng mô hình với hỏi đáp theo mặc định. Đặt `GEMINI_INTENT_MODEL` nếu cần chọn riêng mô hình Gemini hỗ trợ `text/x.enum` với ngân sách 128 token đầu ra. Truy vấn này không gọi Google Search. Máy chủ chờ tối đa 4,5 giây và chia sẻ hạn mức với tuyến hỏi đáp.

| Nhãn | Gợi ý xử lý |
| --- | --- |
| `BATTERY`, `VOLUME` | Xem pin hoặc mức âm lượng hiện tại |
| `TIME`, `DATE`, `HELP` | Xem giờ, ngày hoặc hướng dẫn |
| `MUSIC_CHILL`, `MUSIC_FOCUS` | Đề xuất tìm nhạc thư giãn hoặc tập trung, yêu cầu xác nhận trước khi thao tác |
| `NONE` | Chưa xác định được ý định |

Nếu Gemini trả nhãn lạ, nhiều lựa chọn hoặc câu trả lời bị chặn, máy chủ trả `NONE`. Khi nhận `NONE`, lỗi HTTP hoặc hết thời gian chờ, bỏ qua đề xuất. Không thực thi văn bản do mô hình sinh ra. Ứng dụng phải tự kiểm tra quyền, trạng thái phiên và yêu cầu xác nhận trước khi thực hiện thao tác. Kiểm thử Node dùng phản hồi Gemini giả lập, chưa đo độ chính xác của mô hình thực.

## Phản hồi của POST /v1/question

Gửi POST với Content-Type `application/json` và trường `question` tối đa 1.000 ký tự. Mỗi câu trả lời hợp lệ có ba trường.

- `answer` chứa văn bản để hiển thị và đọc. Máy chủ yêu cầu các đoạn nội dung phải có tham chiếu web hợp lệ từ Gemini. Kiểm tra này không đảm bảo mọi thông tin trong nguồn đều chính xác.
- `sources` chứa các cặp `title` và `url` tương ứng với nguồn đã trích. Máy chủ không truy cập các liên kết này.
- `searchSuggestions` chứa HTML và CSS gợi ý do Google cung cấp. Theo [điều khoản Google](https://ai.google.dev/gemini-api/docs/terms#grounding-with-google-search), ứng dụng cần hiển thị đầy đủ gợi ý đi kèm kết quả cho đúng người hỏi. Dùng trình hiển thị cô lập, tắt JavaScript và quyền đọc tệp. Nếu không thể hiển thị gợi ý, không trình bày kết quả đó.

Khi thiếu căn cứ, bị bộ lọc chặn hoặc vượt giới hạn, máy chủ trả 200 với văn bản và danh sách nguồn trống. Các lỗi 400, 429, 502 và 503 lần lượt báo câu hỏi không hợp lệ hoặc có dấu hiệu chứa dữ liệu riêng tư, vượt hạn mức, lỗi nhà cung cấp và thiếu cấu hình máy chủ.

## Trước khi triển khai

Dịch vụ cục bộ trên 127.0.0.1 hoặc ::1 cho phép chạy thử không cần xác thực. Với HOST khác, lệnh khởi động yêu cầu biến môi trường JOVI_PROXY_TOKEN gồm 32–256 ký tự chữ, số, dấu gạch ngang hoặc gạch dưới. Tạo giá trị ngẫu nhiên riêng, độc lập với khóa Gemini. Khi đặt biến này, cả hai tuyến đều kiểm tra tiêu đề Authorization dạng Bearer trước khi xử lý nội dung. Hàm createJoviServer nhận tùy chọn proxyToken tương ứng.

Cổng HTTPS phải xác thực thiết bị hoặc người dùng, loại bỏ Authorization do máy khách gửi và tự gắn Bearer cho kết nối riêng tới máy chủ. Không đưa token này vào APK. Dùng kênh nội bộ được bảo vệ và chặn truy cập trực tiếp từ Internet. Không ghi nhật ký tiêu đề xác thực, câu hỏi, gợi ý hay câu trả lời. Token xác nhận cổng trung gian, không phân biệt từng người dùng.

Ứng dụng hiển thị tối đa 5 nguồn HTTPS, mỗi URL tối đa 2.048 ký tự. Máy chủ bỏ toàn bộ câu trả lời nếu vượt số nguồn này. Android chỉ hiển thị văn bản và liên kết gợi ý đã lọc. Cần kiểm tra yêu cầu hiển thị gợi ý của Google trước khi triển khai.

 Giới hạn mặc định của mỗi tiến trình là 30 câu mỗi phút và 4 câu đồng thời. Cần bảo vệ cổng HTTPS, giới hạn tổng chi phí, tắt ghi nội dung yêu cầu và phản hồi tại proxy. Chỉ chuyển câu hỏi công khai sau khi người dùng đồng ý. Google có thể lưu dữ liệu theo điều khoản của dịch vụ. Bộ lọc dữ liệu riêng tư chỉ phát hiện một số mẫu phổ biến.
