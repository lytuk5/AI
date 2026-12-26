# Bản vá Jovi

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
