# Máy chủ hỏi đáp và phân loại câu lệnh Jovi

## Giao thức HTTP

Gửi POST với `Content-Type: application/json` và nội dung UTF-8. Mỗi yêu cầu chỉ có một trường mang tên viết đúng như trong bảng.

| Đường dẫn | Nội dung hợp lệ | Giới hạn độ dài chuỗi |
| --- | --- | --- |
| `/v1/question` | `{"question":"Hà Nội thuộc quốc gia nào?"}` | 1.000 đơn vị UTF-16 |
| `/v1/intent` | `{"text":"Mấy giờ rồi?"}` | 240 đơn vị UTF-16 |

Tên trường trùng, trường thừa, ký tự điều khiển hoặc dữ liệu nhạy cảm bị bộ lọc phát hiện sẽ nhận HTTP 400 trước khi gọi Google. Các yêu cầu có `Origin` hoặc `Sec-Fetch-Site` nhận HTTP 403. Nếu client gửi `Expect: 100-continue`, máy chủ trả HTTP 417. Giới hạn phần đầu HTTP là 8 KiB và mỗi kết nối phục vụ tối đa 100 yêu cầu.

Cả hai tuyến đều kiểm tra dữ liệu riêng tư trước khi tính hạn mức. Câu “Trời có mưa ở TP.HCM không?” được giữ nguyên khi chuyển tiếp. Bộ lọc vẫn chặn câu có thêm mã OTP, kể cả khi viết cách chữ hoặc dùng ký tự trông giống chữ Latin. Những dãy từ sáu chữ số trở lên, kể cả khi tách bằng dấu gạch, dấu chấm, dấu hai chấm hoặc gạch chéo, cũng bị chặn. Một số ngày tháng viết liền bằng số có thể bị từ chối.

Bộ lọc trình duyệt không xác thực danh tính. Khi triển khai, đặt API sau cổng HTTPS xác thực người dùng và áp dụng hạn mức riêng. Cổng phải loại bỏ thông tin xác thực nội bộ do phía ngoài tự gửi trước khi thêm thông tin xác thực của cổng. Chỉ cho cổng truy cập dịch vụ nội bộ. Không lưu nội dung câu hỏi hay khóa trong nhật ký.

Máy chủ tùy chọn này dùng Gemini và Google Search để tra cứu câu hỏi kiến thức. APK không chứa khóa Google. Máy chủ không đọc danh bạ, thông báo hay điều khiển thiết bị.

## Chạy thử

1. Dùng Node.js 22 trở lên. Kiểm tra bằng `node --test server/*.test.mjs` từ thư mục gốc dự án. Các ca kiểm thử dùng dữ liệu giả lập, không cần khóa.
2. Đặt duy nhất khóa do [Google cấp](https://ai.google.dev/gemini-api/docs/api-key) vào biến môi trường `GEMINI_API_KEY` trên máy chủ bằng trình quản lý bí mật. Không đặt khóa trong dự án Android, URL, ảnh chụp hoặc tham số dòng lệnh. Mặc định dùng `gemini-4-hydrogen`. Có thể đổi `GEMINI_MODEL` sang mô hình hỗ trợ Google Search. Hãy xem [chi phí tra cứu](https://ai.google.dev/gemini-api/docs/google-search?generate-content=true) trước khi bật.
3. Chạy `node server/jovi-ai.mjs`. Dịch vụ mặc định chỉ nghe tại `127.0.0.1:8080`. Khi kết nối điện thoại, dùng cổng HTTPS riêng có kiểm soát truy cập và đặt `JOVI_AI_ENDPOINT` thành URL HTTPS đầy đủ đến `/v1/question` trước khi build Android.

### Tự kiểm tra cấu hình

Chạy từ thư mục gốc với cùng biến môi trường của máy chủ. Hai lệnh không khởi động dịch vụ, không tạo câu trả lời và không in khóa.

| Lệnh | Điều kiểm tra |
| --- | --- |
| `node server/check-gemini.mjs` | Ngoại tuyến, kiểm tra tên mô hình, định dạng khóa, token riêng cho proxy và yêu cầu bảo vệ HOST. `CONFIGURED_OFFLINE` chỉ xác nhận cấu hình cục bộ. |
| `node server/check-gemini.mjs --models` | Nếu có khóa hợp lệ về hình thức, gửi GET có khóa đến [models.get](https://ai.google.dev/api/models#method:-models.get) của Google cho từng mô hình khác nhau. `MODELS_ADVERTISE_GENERATE_CONTENT` cho biết mô hình khai báo hỗ trợ generateContent. |

Khi thiếu khóa, công cụ trả `MISSING_GEMINI_API_KEY` mà không kết nối. Mã thoát 0 là đạt bước kiểm tra đã chọn, 1 là chưa đạt, 2 là tham số không hợp lệ. Nếu Google trả 403, kiểm tra dự án, quyền khóa và điều kiện sử dụng. Với 404, kiểm tra tên mô hình và [lịch thay đổi](https://ai.google.dev/gemini-api/docs/deprecations). Kiểm tra metadata chưa xác nhận hạn mức, thanh toán, độ chính xác hay khả năng kết hợp Google Search và cấu trúc đầu ra trên tài khoản thật. Cần đánh giá hai tuyến riêng bằng câu hỏi công khai khi đã có ngân sách và quyền sử dụng.

## Phân loại câu lệnh bằng Gemini

Chỉ gọi `POST /v1/intent` khi người dùng đồng ý dùng Gemini để phân loại câu lệnh. Quyền tra cứu kiến thức không thay thế sự đồng ý này. Ứng dụng cho xem trước câu lệnh và hỏi lại từng lần trước khi gửi đến máy chủ. Có thể dùng gợi ý trên máy khi không cấu hình máy chủ. Không gửi lịch sử, lời đọc tin nhắn, nội dung màn hình, thông tin liên hệ hay lệnh riêng tư. Máy chủ nhận đúng một trường `text` tối đa 240 đơn vị UTF-16. Bộ lọc riêng của tuyến này từ chối chữ số, nhiều loại ký tự đặc biệt và những cụm từ có dấu hiệu riêng tư.

Ví dụ gửi `{"text":"Cho mình nghe nhạc thư giãn nhé"}` với Content-Type `application/json`. Kết quả có thể là `{"intent":"MUSIC_CHILL"}`. Máy chủ dùng cùng mô hình với hỏi đáp theo mặc định. Đặt `GEMINI_INTENT_MODEL` khi cần chọn riêng mô hình phân loại. Đối với Gemini 3 và 4, máy chủ dùng [responseFormat với JSON Schema](https://ai.google.dev/gemini-api/docs/structured-output?generate-content=true) giới hạn vào một chuỗi thuộc danh sách cho phép. Các mô hình cũ dùng `text/x.enum`. Với [Gemini Hydrogen](https://ai.google.dev/gemini-api/docs/whats-new-gemini-4-hydrogen?generate-content=true), máy chủ đặt mức suy luận LOW thay cho mặc định HIGH. Giới hạn đầu ra là 128 token cho phân loại và 768 token cho câu hỏi. Kiểm tra lại khả năng hỗ trợ LOW và JSON Schema trước khi đổi mô hình. Truy vấn này không gọi Google Search. Máy chủ chờ tối đa 4,5 giây và chia sẻ hạn mức với tuyến hỏi đáp.

| Nhãn | Gợi ý xử lý |
| --- | --- |
| `BATTERY`, `VOLUME` | Xem pin hoặc mức âm lượng hiện tại |
| `TIME`, `DATE`, `HELP` | Xem giờ, ngày hoặc hướng dẫn |
| `MUSIC_CHILL`, `MUSIC_FOCUS` | Đề xuất tìm nhạc thư giãn hoặc tập trung, yêu cầu xác nhận trước khi thao tác |
| `NONE` | Chưa xác định được ý định |

Nếu Gemini trả nhãn lạ, nhiều lựa chọn hoặc câu trả lời bị chặn, máy chủ trả `NONE`. Khi nhận `NONE`, lỗi HTTP hoặc hết thời gian chờ, bỏ qua đề xuất. Không thực thi văn bản do mô hình sinh ra. Ứng dụng phải tự kiểm tra quyền, trạng thái phiên và yêu cầu xác nhận trước khi thực hiện thao tác. Kiểm thử Node dùng phản hồi Gemini giả lập, chưa đo độ chính xác của mô hình thực.

## Phản hồi của POST /v1/question

Gửi POST với Content-Type `application/json` và trường `question` tối đa 1.000 đơn vị UTF-16. Mỗi câu trả lời hợp lệ có ba trường.

- `answer` chứa văn bản để hiển thị và đọc. Máy chủ yêu cầu các đoạn nội dung phải có tham chiếu web hợp lệ từ Gemini. Kiểm tra này không đảm bảo mọi thông tin trong nguồn đều chính xác.
- `sources` chứa các cặp `title` và `url` tương ứng với nguồn đã trích. Máy chủ không truy cập các liên kết này.
- `searchSuggestions` chứa HTML và CSS gợi ý do Google cung cấp. Theo [điều khoản Google](https://ai.google.dev/gemini-api/docs/terms#grounding-with-google-search), ứng dụng cần hiển thị đầy đủ gợi ý đi kèm kết quả cho đúng người hỏi. Dùng trình hiển thị cô lập, tắt JavaScript và quyền đọc tệp. Nếu không thể hiển thị gợi ý, không trình bày kết quả đó.

Khi thiếu căn cứ, bị bộ lọc chặn hoặc vượt giới hạn, máy chủ trả 200 với văn bản và danh sách nguồn trống. Proxy trả mã lỗi chung, không chuyển nội dung lỗi của Google cho Android.

| HTTP | Ý nghĩa |
| --- | --- |
| 400, 415 | Câu hỏi không hợp lệ, có dấu hiệu riêng tư hoặc kiểu dữ liệu gửi lên không được chấp nhận |
| 401 | Thiếu hoặc sai thông tin xác thực cổng trung gian |
| 429 | Vượt hạn mức. Khi Google trả kèm Retry-After hợp lệ, tiến trình tạm dừng gửi cho cùng mô hình trong khoảng được chỉ định, tối đa 1 giờ. |
| 502 | Lỗi nhà cung cấp, sai kiểu nội dung, phản hồi hỏng hoặc lỗi kết nối |
| 503 | Thiếu khóa trên máy chủ hoặc nhà cung cấp tạm thời không sẵn sàng |
| 504 | Quá thời gian chờ của proxy hoặc nhà cung cấp |

Máy chủ không tự thử lại. Thời gian chờ mặc định là 20 giây cho hỏi đáp và 4,5 giây cho phân loại, tính cả thời gian đọc phản hồi. Khi hết giờ hoặc điện thoại ngắt kết nối, máy chủ hủy luồng đọc và giải phóng lượt xử lý. Thao tác này không bảo đảm Google bỏ qua chi phí hoặc xóa dữ liệu đã nhận.

## Điều kiện sử dụng dịch vụ ngoài

Đối chiếu [điều khoản Gemini API](https://ai.google.dev/gemini-api/docs/terms) và [Google Search](https://ai.google.dev/gemini-api/docs/terms#grounding-with-google-search) cho bản triển khai thực tế. Nội dung kiểm tra ngày 28/12/2026 áp dụng cho cấu hình Gemini của Jovi.

- Người dùng API phải từ đủ 18 tuổi. Google không cho tích hợp dịch vụ vào ứng dụng hướng tới hoặc có khả năng được người dưới 18 tuổi truy cập. Đánh giá lại đối tượng trước khi cung cấp chức năng học tập với Gemini. Kiểm tra mục đích sử dụng chuyên môn hoặc kinh doanh, phạm vi quốc gia và gói dịch vụ.
- Không dùng Gemini API để tư vấn y tế. Tách thông tin sức khỏe, tin nhắn, tệp và dữ liệu cá nhân khỏi cả hai tuyến. Với dịch vụ không trả phí, cần lưu ý Google có thể sử dụng dữ liệu để cải thiện sản phẩm và người đánh giá có thể xem dữ liệu theo điều khoản áp dụng.
- Khi dùng Grounding with Google Search, Google nêu thời gian lưu 30 ngày cho prompt, ngữ cảnh cung cấp và đầu ra để tạo kết quả và gợi ý. Google có thể sử dụng dữ liệu này để kiểm tra và gỡ lỗi hệ thống. Mốc này không mô tả mọi dịch vụ Google hoặc thời hạn lưu của cổng trung gian.
- Chỉ hiển thị kết quả kèm đầy đủ gợi ý cho chính người đã hỏi, không sửa gợi ý, không theo dõi lượt nhấn vào kết quả cụ thể. Kiểm tra các giới hạn lưu, sao chép và ngoại lệ đối với văn bản lịch sử trò chuyện. Bản Android Beta 8 hiện ẩn kết quả kèm gợi ý HTML và thông báo cho người dùng vì chưa có giao diện hiển thị nguyên vẹn các gợi ý. Chưa đưa cấu hình tìm kiếm bằng Gemini ra công khai khi chưa hoàn tất đối chiếu.

## Trước khi triển khai

Dịch vụ cục bộ trên 127.0.0.1 hoặc ::1 cho phép chạy thử không cần xác thực. Với HOST khác, lệnh khởi động yêu cầu biến môi trường JOVI_PROXY_TOKEN gồm 32–256 ký tự chữ, số, dấu gạch ngang hoặc gạch dưới. Tạo giá trị ngẫu nhiên riêng, độc lập với khóa Gemini. Khi đặt biến này, cả hai tuyến đều kiểm tra tiêu đề Authorization dạng Bearer trước khi xử lý nội dung. Hàm createJoviServer nhận tùy chọn proxyToken tương ứng.

Cổng HTTPS phải xác thực thiết bị hoặc người dùng, loại bỏ Authorization do máy khách gửi và tự gắn Bearer cho kết nối riêng tới máy chủ. Không đưa token này vào APK. Dùng kênh nội bộ được bảo vệ và chặn truy cập trực tiếp từ Internet. Không ghi nhật ký tiêu đề xác thực, câu hỏi, gợi ý hay câu trả lời. Token xác nhận cổng trung gian, không phân biệt từng người dùng.

Ứng dụng hiển thị tối đa 5 nguồn HTTPS, mỗi URL tối đa 2.048 ký tự. Máy chủ bỏ toàn bộ câu trả lời nếu vượt số nguồn này. Khi Google trả gợi ý HTML kèm theo, Jovi ẩn toàn bộ kết quả và thông báo giới hạn hiển thị. Không lưu phản hồi Gemini vào lịch sử. Cần kiểm tra giao diện gợi ý và điều khoản trước khi cung cấp dịch vụ.

Giới hạn mặc định của mỗi tiến trình là 30 câu mỗi phút và 4 câu đồng thời. Cần bảo vệ cổng HTTPS, giới hạn tổng chi phí, tắt ghi nội dung yêu cầu và phản hồi tại proxy. Chỉ chuyển câu hỏi công khai sau khi người dùng đồng ý. Google có thể lưu dữ liệu theo điều khoản của dịch vụ. Bộ lọc dữ liệu riêng tư chỉ phát hiện một số mẫu phổ biến.
