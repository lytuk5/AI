# Quyền riêng tư của Jovi

<!-- beta7-start -->
## Chat AI trên máy ở Beta 7

Phiên Chat AI tách khỏi lịch sử hỏi đáp trực tuyến. Ứng dụng xử lý câu hỏi bằng mô hình trong máy, không gửi hội thoại đến máy chủ, không lưu nội dung phiên vào lịch sử và không thực thi lệnh từ câu trả lời. Mic dùng nhận dạng ngoại tuyến để điền bản nháp. Android có thể dùng bàn phím của bên thứ ba do bạn chọn. Chat mới hoặc đóng màn hình bằng Quay lại sẽ xóa phiên khỏi trạng thái ứng dụng. Các tệp mô hình nằm trong thư mục riêng không sao lưu của ứng dụng.

<!-- beta7-end -->

## Quyền riêng tư ở Beta 6

Mục Nhạc yêu thích lưu trên thiết bị một mã thể loại được xác nhận riêng. Thay đổi trong mục này có hiệu lực ngay sau khi xác nhận. Xóa hội thoại không xóa sở thích. Dùng nút Quên trong Cá nhân hóa hoặc lệnh “Quên nhạc yêu thích”. Khi xác nhận mở YouTube, ứng dụng ngoài sẽ nhận truy vấn tìm nhạc.

Tìm lịch sử chạy trên máy, chỉ dùng các lượt hỏi đáp trực tuyến đã lưu còn hạn 7 ngày. Câu trả lời cũ được hiển thị kèm ngày lưu và không tự đọc thành tiếng. Lệnh tìm lịch sử không gửi truy vấn mới đến dịch vụ hỏi đáp. Các quy tắc này áp dụng sau khi nhận được văn bản. Nếu dùng bộ nhận dạng giọng nói của hệ thống, cách xử lý âm thanh phụ thuộc nhà cung cấp.

<!-- beta6-end -->

## Tóm tắt cuộc trò chuyện

Jovi xử lý bản chép lời và nội dung dán trong bộ nhớ trên thiết bị, không lưu âm thanh hay gửi phiên tóm tắt tới dịch vụ AI. Chỉ bật mic sau khi mọi người tham gia đồng ý. Nghe trực tiếp tối đa 10 phút trong giao diện này, không thu cuộc gọi. Khi rời công cụ, hãy lưu ý nội dung phiên sẽ mất. Bàn phím và bộ nhớ tạm do hệ thống quản lý. Bộ lọc chỉ giúp giảm nguy cơ đưa thông tin nhạy cảm vào bản tóm tắt. Hãy xóa dữ liệu riêng tư trước khi dán.

Với tin nhắn, chỉ chọn một thông báo hiện có của ứng dụng được cho phép. Công cụ không tìm lại lịch sử đã xóa hoặc tự trả lời. Có thể thu hồi quyền từng ứng dụng trong Jovi và quyền truy cập thông báo trong Android.

Tài liệu cho bản thử nghiệm ngày 28/12/2026, gói vn.jovi.assistant.

## Dữ liệu trên thiết bị

- Tên, cách xưng hô và giao diện được lưu trong vùng cài đặt riêng của ứng dụng. Khôi phục tên Jovi và xóa tên người dùng trong phần cá nhân hóa để bỏ tên đã đặt.
- Lịch sử hỏi đáp mạng mặc định tắt. Khi bật, câu hỏi công khai và câu trả lời thành công có nguồn vượt qua bộ lọc được mã hóa bằng AES-GCM với khóa trong Android Keystore. Ứng dụng giữ tối đa 30 mục, loại mục quá 7 ngày khi đọc lại kho. Lịch sử có thể chứa thông tin cá nhân mà bộ lọc bỏ sót. Xóa từng mục hoặc xóa tất cả ở Hội thoại → Lịch sử. Tắt lưu để xóa kho. Xóa tất cả cũng xóa bản nháp và hội thoại hiện tại.
- Sổ tay lưu văn bản đã mã hóa trên máy. Xóa các mục trong Sổ tay. Thông báo nhắc việc dùng nội dung chung. Kịch bản lưu lựa chọn hành động, yêu cầu nhập lại điểm đến.
- Ảnh và tệp được chọn được xử lý cục bộ trong công cụ học tập. Có thể có bản sao tạm trong bộ nhớ đệm. Nút Xóa bỏ nội dung đang xem. Bản gốc do người dùng quản lý. Ứng dụng camera và nơi cung cấp tệp có chính sách riêng.
- Xóa bộ nhớ ứng dụng trong cài đặt Android sẽ mất các thiết lập và dữ liệu cục bộ. Ứng dụng tắt sao lưu chuẩn của Android. Khóa cài đặt chỉ bảo vệ phần cài đặt, hãy dùng khóa màn hình để bảo vệ toàn bộ thiết bị.

## Quyền và dịch vụ khác

- Người dùng có thể nhập thay cho nói. Vosk xử lý trên thiết bị. Khi bật đánh thức, dịch vụ dùng mic và thông báo nền. Tắt trong Cài đặt hoặc dùng **Bộ nhớ và tiết kiệm pin**. Dịch vụ nhận dạng và giọng đọc của Android có thể dùng mạng tùy nhà cung cấp.
- Khi bật tra cứu mạng, bản tiêu chuẩn dùng Wikipedia cho kiến thức và Open-Meteo cho địa điểm, thời tiết. Dịch vụ nhận truy vấn và có thể thấy địa chỉ IP. Bản tùy chỉnh có thể dùng máy chủ Gemini. Đổi dịch vụ cần đồng ý lại. Tắt tra cứu không thu hồi dữ liệu đã gửi. Tải mô hình dịch là luồng kết nối riêng.
- Tùy tính năng, Jovi có thể cần Trợ năng, đọc thông báo, danh bạ, gọi, SMS, thay đổi cài đặt, quyền thông báo hoặc Health Connect. Chỉ cấp các quyền cần thiết. Đọc bước chân, giấc ngủ và nhịp tim cần sự cho phép. Kết quả sức khỏe chỉ để tham khảo. Khi mở bản đồ, ứng dụng đích sẽ nhận điểm đến. Gọi và gửi SMS có thể phát sinh phí.
- Quản lý từng ứng dụng được phép trong Jovi. Thu hồi quyền tại cài đặt Android, kể cả Trợ năng, quyền đọc thông báo và Health Connect. Tránh nhập mã xác thực, mật khẩu và thông tin tài chính. Kiểm tra lại người nhận và nội dung trước khi xác nhận.

## Trước khi phân phối công khai

Đơn vị phát hành cần bổ sung danh tính, liên hệ, kênh yêu cầu xóa dữ liệu, thông tin dịch vụ thực tế và chính sách lưu giữ của máy chủ. Đối chiếu bản phân phối với khai báo An toàn dữ liệu, quyền SMS, Trợ năng, quyền sức khỏe và dịch vụ micro chạy nền trên Google Play. Bản thử nghiệm chưa được Google Play xét duyệt.

Bản nháp hội thoại chỉ nằm trong bộ nhớ của phiên. Đổi tab hoặc xoay màn hình vẫn giữ nội dung. Xóa cả phiên hoặc đóng ứng dụng có thể làm mất bản nháp.
