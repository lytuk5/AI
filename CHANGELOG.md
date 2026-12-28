# Bản vá Jovi

## Jovi 3.0.0 Beta 11 · mã 38

- Bổ sung APK Lite ARM64, trình chọn tệp Android, kiểm tra SHA-256, theo dõi tiến độ, hủy nạp và gỡ dữ liệu AI. Tách thư mục tạo APK theo cấu hình.
- Cập nhật bố cục Trang chủ, Hội thoại và lịch sử. Chặn gửi trùng khi bấm Enter. Tối ưu thao tác giọng nói, giải phóng micro và xác nhận cục bộ.
- Chat AI trả lời ngày, giờ và phép tính đơn giản ngay trên máy. Nhận diện thêm lệnh không dấu và câu hỏi cần thông tin hiện thời. Giữ tối đa bốn lượt phù hợp trong ngữ cảnh của Qwen3 0.6B.
- Cải thiện câu hỏi thời tiết Việt và Anh, xử lý ngày theo múi giờ địa phương, kiểm tra đơn vị và dữ liệu cũ. Hỗ trợ hỏi tiếp trong hai phút. Truy vấn theo buổi được hướng dẫn chuyển sang theo ngày.
- Phân biệt địa danh “ở TP.HCM” với mã OTP. Tăng kiểm tra dữ liệu đầu vào Android và máy chủ. Giải phóng kết nối AI khi hủy hoặc máy chủ ngoài không phản hồi.
- Lưu thêm ba cấu hình tác nhân về giao diện di động, hiệu năng và tiếng Việt cùng kịch bản kiểm thử trên máy ảo.

## Jovi 3.0.0 Beta 9 · 28/12/2026

Bản thử nghiệm Android 10 trở lên, mã phiên bản 36.

- Giới hạn đích HTTPS theo nhà cung cấp đã chọn. Kiểm tra lại quyền trong lúc nhận dữ liệu và trước khi hiển thị. Yêu cầu cũ không được dùng sự đồng ý mới.
- Từ chối trường JSON bị lặp, trường thừa, yêu cầu mang dấu hiệu trình duyệt và các mẫu dữ liệu riêng tư bổ sung trước khi gọi Gemini. Giới hạn kích thước phần đầu HTTP và số yêu cầu trên mỗi kết nối.
- Dùng chung tác vụ có thể hủy. Loại bỏ các hàm trung gian chỉ còn trong kiểm thử và chuyển kiểm thử sang hàm đang dùng. Giữ nguyên thông báo quyền riêng tư phiên bản 4.

## Jovi 3.0.0 Beta 8 · 28/12/2026

**Bản thử nghiệm** – Android 10 trở lên, gói vn.jovi.assistant, mã phiên bản 35. APK debug khoảng 810 MB. Trên thiết bị 64 bit, Chat AI cần thêm dung lượng trống để chuẩn bị mô hình khi dùng lần đầu.

- **Trò chuyện** – Kiểm tra mô hình Qwen trước khi nạp. Cho sửa câu hỏi, tắt ngữ cảnh và nhận diện thêm câu trả lời lặp, yêu cầu gọi điện hoặc thời tiết trực tiếp. Chat AI chỉ trả lời bằng văn bản và không tự thao tác trên điện thoại.
- **Tra cứu** – Hỏi trước khi bật mạng, yêu cầu chọn lại khi dịch vụ thay đổi, phân biệt lỗi máy chủ, giới hạn lượt và hết thời gian. Wikipedia và Open-Meteo phục vụ bản tiêu chuẩn. Gemini chỉ dùng khi cấu hình máy chủ riêng.
- **Liên lạc và giọng nói** – Giảm ghép nhầm hai số điện thoại, kiểm tra lại tin trước khi tóm tắt, tăng lọc mã xác minh. Khung nổi ưu tiên Vosk ngoại tuyến. Tính năng nghe nền và đọc thông báo kiểm tra phiên bản chính sách.
- **Công việc và học tập** – Tìm ghi chú không dấu, lọc việc chưa xong, nhắc ngày làm việc, giữ đúng đích đã xác nhận khi mở bản đồ. Khi nhận tài liệu chia sẻ, Jovi kiểm tra quyền đọc và hỏi riêng trước khi dùng ML Kit để nhận chữ.
- **Sức khỏe và riêng tư** – Chỉ đề nghị quyền cho chỉ số vừa chọn. Đọc to theo yêu cầu. Cập nhật điều khoản và thông báo v4 bằng tiếng Việt và tiếng Anh.

Xem [kết quả và giới hạn kiểm thử](KIEM-THU.md), [tài liệu máy chủ](server/README.md) và [hồ sơ cần chuẩn bị](THU-TUC-PHAT-HANH.md).

<!-- beta7-start -->
## Jovi 3.0.0 Beta 7 · Chat AI ngoại tuyến

Cài **Jovi-3.0.0-beta.7.apk** (845 MB) trên Android 10 trở lên. Dùng Android 64 bit ARM64 hoặc x86-64 cho Chat AI. Bản thử có cùng chứng chỉ ký debug với Beta 6. Lần đầu sử dụng Chat AI cần thêm khoảng 560 MB trống để chuẩn bị mô hình. Bản APK và AAB ghi unsigned cần được ký trước khi phân phối.

1. Chọn **Hội thoại → Chat AI** hoặc **Trang chủ → Trò chuyện AI trên máy**.
2. Thử nhắn “Mèo của mình tên là Miso. Hãy nhớ tên nó nhé.” Sau đó hỏi “Con mèo của mình tên là gì?”. Hãy viết tiếng Việt có dấu.
3. Nhấn biểu tượng mic để đọc câu hỏi rồi kiểm tra bản nháp và bấm Gửi. Bàn phím vật lý dùng Enter để gửi và Shift+Enter để xuống dòng. Đọc lại cần giọng ngoại tuyến đã cài.
4. Chọn **Dừng trả lời** để lấy lại câu hỏi. Chọn **Chat mới → Xóa và bắt đầu** để xóa phiên. Khi rời bằng nút Quay lại, Jovi cũng xóa phiên. Chuyển sang ứng dụng khác sẽ dừng lượt đang chạy khi màn hình bị ẩn, có thể giữ bản nháp và các lượt trước trong bộ nhớ.

Qwen3 0.6B INT4 chạy trên CPU. Tối đa 800 ký tự mỗi câu hỏi và 768 token đầu vào tính cả hướng dẫn cùng ngữ cảnh. Câu trả lời tối đa 256 token. Màn hình giữ 20 cặp hỏi đáp, dùng tối đa 4 cặp gần nhất còn vừa giới hạn. Mô hình có thể lặp, hiểu sai tiếng Việt không dấu, nhầm dữ kiện hoặc tạo câu thiếu tự nhiên. Hãy kiểm tra thông tin quan trọng. Không cần khóa API. Dùng Hội thoại thông thường để ra lệnh cho điện thoại.

Các thư viện ARM64 và x86-64 trong APK vượt qua kiểm tra căn chỉnh ELF 16 KB. Chưa chạy trên máy dùng trang bộ nhớ 16 KB. Chưa xác minh trên điện thoại ARM64 thật hay với giọng nói thật. Kích thước lớn của bản tích hợp mô hình cần được xử lý trước khi phát hành qua cửa hàng.

<!-- beta7-end -->

## Jovi 3.0.0 Beta 6 · 28/12/2026

- Thêm cách hỏi giờ, ngày, pin, âm lượng, trợ giúp và tên trợ lý bằng tiếng Việt và tiếng Anh. Gợi ý lúc gõ chỉ điền vào ô nhập để bạn kiểm tra.
- Hỏi “Pin còn bao nhiêu?”, “Còn âm lượng?” rồi “Quay lại câu trước”. Jovi giữ tối đa hai chủ đề thiết bị trong 90 giây mỗi chủ đề, sau đó cần hỏi lại cụ thể.
- Nói “Ghi nhớ mình thích nhạc jazz”, xác nhận rồi thử “Mình thích nhạc gì?” và “Bật nhạc yêu thích”. Jovi cho xem yêu cầu tìm trên YouTube trước khi mở. Dùng “Quên nhạc yêu thích” để xóa hoặc đổi trong Cá nhân hóa.
- Khi bật lưu lịch sử hỏi đáp trực tuyến, thử “Tìm trong lịch sử về Hà Nội” hoặc “Đọc lại câu trả lời gần nhất”. Kết quả hiện ngày lưu. Chọn Đọc lại nếu muốn nghe.
- Tóm tắt trò chuyện nhận biết thêm lịch đổi giờ, việc đã hoàn thành và câu hỏi thiếu dấu hỏi. Kiểm tra trích đoạn gốc khi có nhiều người hoặc nhiều lịch trùng nhau.
- Học tập hiển thị CSV và TSV theo dòng, kèm tên hoặc số cột. Hỗ trợ tối đa 256 cột, dấu phẩy, chấm phẩy, tab và ô có dấu nháy. Công cụ có thể đoán sai hàng tiêu đề. Ảnh chữ xoay ngang có thêm bước sắp xếp dòng.

<!-- beta6-end -->

## 3.0.0-beta.5 (32) · 28/12/2026

- Tóm tắt cục bộ từ đoạn chat, thông báo được chọn hoặc mic sau xác nhận. Tách ý chính, việc cần theo dõi và câu hỏi.
- Đọc thêm PPTX, Markdown, CSV và TSV. Cải thiện OCR với ảnh xoay và trang quét ít chữ.
- Mở rộng cách nói Việt và Anh cho chỉ đường, nhạc và thông tin thiết bị. Bỏ kết quả giọng nói Android có độ tin cậy quá thấp và lọc nhãn màn hình trùng.
- Tái sử dụng xử lý văn bản và bộ nhận giọng nói ngoại tuyến, giữ riêng dữ liệu hội thoại với luồng lệnh.

## 3.0.0-beta.4 (31) · 28/12/2026

- Giữ bản nháp tên và giao diện khi xoay màn hình cá nhân hóa.
- Giữ bài, đáp án và câu hỏi khi thay thế tài liệu thất bại. Khôi phục trạng thái khi bấm Dừng.
- Đọc TXT UTF-16 có BOM và phát hiện dữ liệu sai mã hóa.

## 3.0.0-beta.3 (30) · 28/12/2026

- Giữ bản nháp khi chuyển tab và xoay màn hình. Bản nháp không ghi vào lịch sử.
- Báo thức ghi rõ ngày, kiểm tra lại khi xác nhận và tránh hiểu “bây giờ” thành “bảy giờ” với Unicode tổ hợp.
- Giảm tính toán khi tóm tắt tài liệu và dựng hoạt ảnh. Cải thiện vùng bấm của bảng nổi và số trang PDF tiếng Anh.

## 3.0.0-beta.2 (29) · 28/12/2026

- Sửa việc lịch sử bỏ qua phản hồi có nguồn và có thể lưu thông báo lỗi. Lưu và xóa tuần tự, tính lại hạn 7 ngày khi đọc hoặc ghi. Xóa tất cả cũng xóa bản nháp.
- Chào theo tên đã đặt, giữ tên của từng lượt trong phiên và dùng đúng tên khi hỏi tiếp. Giữ bản nháp nếu chưa gửi được hoặc dài quá 500 ký tự.
- Giảm tính toán lặp khi xếp hạng câu trong tài liệu. Giữ văn bản đang xem nếu mở tệp khác thất bại. Xóa ô câu hỏi khi đổi tài liệu.

## 3.0.0-beta.1 (28) · 28/12/2026

- Thêm trang chủ Compose, hội thoại, tên riêng và cài đặt hiển thị. Trợ lý tự giới thiệu theo tên đã lưu. Thêm tùy chọn thử tên đánh thức, chỉnh giọng và quản lý bộ nhớ giọng nói.
- Thêm sổ tay mã hóa, lịch lặp, widget, phím tắt, kịch bản có xác nhận, ảnh và tài liệu học tập. Kiểm tra camera trước khi mở ứng dụng chụp ảnh.
- Tra cứu mạng yêu cầu đồng ý theo dịch vụ. Lịch sử hỏi đáp mạng là tùy chọn. Cập nhật lọc nội dung nhạy cảm và giới hạn máy chủ.
- Gộp các thay đổi trong một bản beta. Xem KIEM-THU.md để đối chiếu phạm vi, bằng chứng và giới hạn.

## 1.8.0 beta (27)

- Chọn tiếng Việt hoặc tiếng Anh để nhận lệnh ngoại tuyến, độc lập với ngôn ngữ giao diện.
- Hiểu thêm các câu yêu cầu mở ứng dụng và điều chỉnh âm lượng. Đối chiếu tên gần đúng trên máy, hỏi lại khi có nhiều lựa chọn và hỗ trợ biệt danh do người dùng đặt.
- Kiểm tra lại quyền mở ứng dụng trước khi thực thi lựa chọn.

## 1.7.1 beta (26)

- Giữ nguyên câu nhập khi không tìm thấy gợi ý, khi hủy gửi đến Gemini hoặc khi máy chủ không trả về lệnh phù hợp. Bỏ qua phản hồi cũ khi câu nhập thay đổi.
- Nhận diện tên địa điểm có chữ Mai như Mai Châu, Hoàng Mai và Chiang Mai khi xác định ngày dự báo.
- Báo lỗi khi không mở được thói quen đi ngủ và nhắc mở khóa khi cần.

## 1.7.0 beta (25)

- Mở rộng câu lệnh Việt và Anh, thêm gợi ý cục bộ và API gợi ý Gemini tùy chọn.
- Hỏi tiếp thời tiết theo thành phố, dự báo đến ngày mốt và nói tiếp trên khung nổi.
- Thêm thói quen đi ngủ, bản nháp Lịch, tóm tắt văn bản hiển thị và chỉnh tốc độ đọc phản hồi.
- Tùy chọn xác thực khi mở cài đặt, giảm việc kiểm tra lặp lại trong lúc chờ và hạn chế tự nghe lại khi im lặng.

## 1.6.1 thử nghiệm

- Tách quyền mở, đọc màn hình, điều khiển và xử lý tin nhắn theo từng lần cài ứng dụng. Sau khi nâng cấp, vào **Quyền đọc và điều khiển** để chọn từng ứng dụng.
- Vô hiệu hóa đích trả lời khi chưa đọc xong hoặc chưa xác nhận xem trước, khi đổi thông báo, khóa màn hình, đổi quyền hoặc hết hạn. Dừng khi lời nhắn chỉ định một đích khác.
- Phân biệt kênh nhắn tin và SMS, hỗ trợ sửa nội dung và đổi người nhận của bản nháp trước khi xác nhận. Chặn chuyển kênh khi câu lệnh mâu thuẫn.
- Kiểm tra lại trang, cửa sổ, quyền và đích trước khi thao tác. Bảo vệ ô đã có nội dung. Phân biệt đã chuyển yêu cầu và đã xác minh trạng thái phát trên YouTube.
- Hỏi phần giờ còn thiếu, xử lý hôm nay và ngày mai theo múi giờ máy, nhận biết thêm câu phủ định và cách hỏi pin, âm lượng. Bỏ xác nhận khi chỉ xem pin hoặc âm lượng.
- Cải thiện bộ lọc nội dung nhạy cảm trên thiết bị và ở máy chủ tùy chọn. Thực hiện tra danh bạ và dò ứng dụng theo tên trên luồng nền, bỏ kết quả đến muộn.

## 1.6.0 thử nghiệm

- Dùng chung bước xác nhận lệnh trong ứng dụng và khung nổi. Tách lệnh mở ứng dụng khỏi các thao tác khác.
- Thêm danh sách quyền theo từng lần cài đặt, nhắc duyệt ứng dụng mới và mở rộng bộ lọc tài chính.
- Thêm nhận, từ chối và lọc cuộc gọi, soạn tin, gửi SMS tùy chọn, đọc và trả lời thông báo tương thích.
- Thêm lệnh pin, âm lượng, đèn pin, cài đặt kết nối và điều hướng màn hình.
- Tra cứu Wikipedia và Open-Meteo kèm nguồn theo mặc định. Thêm kiểm thử cho máy chủ Gemini tùy chọn.
- Cải thiện chuyển micrô giữa các lượt nói, xử lý khóa màn hình và nhắc tiếp tục sau khi khởi động lại.

## 1.5.2 thử nghiệm

- Giảm tần suất đọc kết quả trung gian của Vosk và giới hạn khởi tạo lại micrô khi luồng chỉ trả mẫu 0.
- Chỉ giữ CPU thức khi màn hình tắt và đã bật tính năng gọi nền. Hai mô hình giọng nói có thể giải nén độc lập và dừng sớm khi hủy.
- Giới hạn hàng đợi quét Trợ năng và hủy các lần thử điều khiển YouTube cũ khi nhận lệnh mới.

## 1.5.1 thử nghiệm

- Thêm tùy chọn nghe “Jovi Jovi” khi màn hình tắt. Jovi đánh thức màn hình và chờ Android xác thực nếu máy khóa trước khi nghe lệnh.

## 1.5.0 thử nghiệm

- Thêm hội thoại chọn số trong danh bạ và xác nhận gọi hoặc trả lời thông báo bằng giọng nói.
- Thêm lệnh tìm kiếm rồi phát kết quả YouTube khi Jovi xác minh được màn hình kết quả.
- Thêm dịch vụ trợ lý Android để mở khung giọng nói từ thao tác gọi trợ lý của hệ thống.

## 1.4.3 thử nghiệm

- Tạm ngừng nghe câu gọi khi khung nổi đang đọc phản hồi. Khi bắt đầu nghe bằng nút, đóng khung cũ và dừng phát trước khi mở micrô.

## 1.4.2 thử nghiệm

- Lệnh thao tác trên màn hình chỉ áp dụng cho cửa sổ đang mở khi bắt đầu nghe.
- Khi đang đọc nội dung thành tiếng, Jovi chỉ nhận lệnh dừng đọc hoặc hủy để giảm nguy cơ đọc nhầm nội dung thành lệnh.

## 1.4.1 thử nghiệm

- Tuần tự hóa việc bàn giao micrô giữa các phiên nhận dạng, kể cả khi người dùng hủy giữa chừng.
- Giữ nguyên lệnh mở ứng dụng đã nhận dạng rõ, tránh để bộ nhận dạng giới hạn tự đổi tên ứng dụng.
- Tạm dừng nghe câu gọi khi Jovi đang đọc câu hỏi YouTube và xử lý thêm biến thể lệnh hủy.

## 1.4.0 thử nghiệm

- Thêm đọc thành tiếng tệp TXT và nội dung xem trước từ thông báo tin nhắn khi người dùng yêu cầu.
- Thêm lệnh kết hợp mở và tìm kiếm YouTube. Khi thiếu từ khóa, khung gọi rảnh tay hỏi lại và tự bật mic để nghe câu trả lời.

## 1.3.0 thử nghiệm

- Mở ứng dụng theo tên và hỗ trợ đọc, bấm theo nhãn, nhập, cuộn và quay lại bằng giọng nói.
- Chặn ứng dụng tài chính đã nhận diện và thêm danh sách loại trừ theo thiết bị.
- Thêm lệnh báo thức, hẹn giờ và kết nối Health Connect để hỏi số bước, giấc ngủ và nhịp tim.

## 1.2.3 thử nghiệm

- Cập nhật phiên bản Android lên **1.2.3** và mã phiên bản lên **13**.
- Khung chat thử nhận dạng tiếng Việt của Android trước. Nếu dịch vụ không khả dụng hoặc lỗi kết nối, Jovi chuyển sang nhận dạng ngoại tuyến.
- Dừng thu micrô nghe nền khi màn hình tắt hoặc máy khóa. Khi mở khóa, Jovi tự quay lại nghe câu gọi. Khung đang mở cũng đóng khi màn hình tắt.

## Cập nhật sau bản 1.2 thử nghiệm

- Gọi **“Jovi Jovi”** khi màn hình đang mở và máy đã mở khóa để hiện khung chat ở góc trên bên phải. Khung báo **Đang nghe…**, hiện lời nói thành chữ và tự ẩn sau khi trả kết quả. Có thể bấm **×** để đóng.
- Thêm nút **Thiết lập gọi Jovi bằng giọng nói** để cấp quyền micrô, quyền thông báo và bật dịch vụ Trợ năng của Jovi.
- Sửa lỗi dịch vụ nghe nền giữ micrô khi bắt đầu nhận lệnh. Jovi đợi micrô được nhả và thử kết nối lại nếu luồng nghe nền mất tín hiệu.
- Trong giao diện tiếng Việt, **Nói với Jovi** dùng nhập giọng nói của Android. Nút **Nhận dạng ngoại tuyến** và khung chat nổi dùng mô hình Vosk tiếng Việt đi kèm APK.
- Chấp nhận một số cách phát âm tên ứng dụng, ví dụ “iu túp” và “du túp” cho YouTube. Nếu câu nhận được chưa khớp lệnh, Jovi hiện lại câu đó.
- Đã xác minh trên Pixel ảo rằng câu gọi có thể mở khung nổi và khung hiển thị chữ nhận dạng. Độ chính xác của lệnh tiếng Việt và micrô trên điện thoại thật vẫn cần kiểm thử thêm.

## 1.2 thử nghiệm

- Thêm dịch vụ micrô chạy nền nhận câu “Jovi Jovi” trên thiết bị bằng Vosk.
- Tự bật nghe nền sau khi cấp quyền. Jovi tự kết thúc phiên nghe lệnh và quay về chờ câu gọi.
- Khi phát hiện câu gọi, Jovi yêu cầu Android hiện giao diện. Các lệnh mở ứng dụng yêu cầu mở khóa điện thoại.
- Mô hình tiếng Anh Vosk Small 0.15 được đóng gói trong APK. Nhận dạng trên iQOO và độ chính xác của câu gọi cần kiểm thử.

## 1.1

- Thêm nút chọn Jovi làm trợ lý mặc định qua hộp thoại Android.
- Jovi mở khi được gọi bằng thao tác trợ lý của hệ thống trên các máy hỗ trợ.
- Từ khóa đánh thức “Jovi Jovi” chưa được triển khai.

## 1.0

- Nút Jovi cập nhật theo sự kiện cửa sổ và bỏ kiểm tra lặp mỗi 300 ms.
- Chuẩn hóa lệnh, thêm biến thể tên Jovi, giới hạn lệnh tìm kiếm vào đúng ngữ cảnh YouTube.
- Lọc kết quả video trùng, sắp theo vị trí và thử lại khi trình phát chưa hiện nút.
- Báo riêng lỗi ngôn ngữ, mạng và dịch vụ nhận dạng. Giữ lựa chọn ứng dụng đã lưu khi nâng cấp.
- Tích hợp avatar và phương án nhập giọng nói Android từ các bản thử.

## 0.6.2

- Thêm nút dùng hộp thoại nhập giọng nói Android.

## 0.6.1

- Kết thúc phiên nghe nếu dịch vụ nhận dạng không phản hồi.

## 0.6

- Màn hình thiết lập lần đầu cho phép chọn từng ứng dụng, sau đó mở hộp thoại cấp quyền micrô của Android.
- Có thể thay đổi danh sách trong **Thiết lập Jovi**. Các lệnh mở ứng dụng và điều khiển YouTube, TikTok áp dụng lựa chọn này.
- Bản này vẫn kích hoạt micrô bằng nút. Gọi “Jovi” khi máy khóa và thông báo nghe nền đang chờ triển khai.

## 0.5

- Giao diện, thông báo và các lệnh hiện có của Jovi hỗ trợ tiếng Việt và tiếng Anh.
- Trên Android 13 trở lên, mở **Ngôn ngữ · Language** để chọn ngôn ngữ riêng cho Jovi. Trên Android cũ hơn, Jovi theo ngôn ngữ hệ thống.
- Jovi dùng ngôn ngữ đã chọn để nhận dạng giọng nói. Hộp thoại Android và giao diện ứng dụng khác theo cài đặt của từng ứng dụng hoặc hệ thống.

## 0.4.1

- Đặt lại trạng thái micrô khi rời màn hình Jovi trong lúc đang nghe.

## 0.4

- Giao diện chính xanh dương nhạt, nút “Nói với Jovi” nổi bật và trạng thái micrô hiển thị ngay phía trên.
- Thêm lệnh mẫu và lối vào cài đặt Trợ năng ngay trên màn hình chính.

## 0.3

- Chọn một video đang hiện trên màn hình YouTube bằng lệnh “Mở kết quả thứ hai” hoặc “Phát video hai”.
- Thêm “Tạm dừng” và “Phát tiếp” trong trình phát YouTube.
- Các lệnh trên dùng nút Jovi trong YouTube và phụ thuộc vào việc trình phát hoặc danh sách cung cấp nút điều khiển cho Android Trợ năng.

## 0.2

- Thêm lệnh “Mở YouTube” và tìm bài hát, bài nhạc hoặc video bằng lời nói tiếng Việt.
- Bạn có thể tìm từ ứng dụng Jovi hoặc qua nút Jovi khi đang ở trong YouTube. Cụm từ đã đọc được chuyển vào ô tìm kiếm của YouTube.
- YouTube hiển thị danh sách kết quả để bạn chọn video muốn phát.
- Chế độ gọi “Jovi” khi khóa máy và các lệnh YouTube khác chưa có trong bản này.

