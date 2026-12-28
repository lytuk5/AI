# Quyền riêng tư của Jovi

## Beta 11 · Mô hình trên thiết bị

Trên bản Lite, bạn chủ động chọn tệp mô hình bằng trình chọn tệp Android. Nếu chọn dịch vụ đám mây, ứng dụng cung cấp tệp đó có thể dùng mạng để tải tệp. Để nạp ngoại tuyến, hãy chọn bản đã lưu trong điện thoại. Jovi đọc tệp bạn chọn, xác minh kích thước và SHA-256, rồi lưu bản sao vào thư mục riêng không sao lưu. Jovi không tải tệp này lên máy chủ và không yêu cầu quyền duyệt toàn bộ bộ nhớ.

Trong **Trò chuyện AI trên máy**, chạm bánh răng rồi chọn **Giải phóng dung lượng → Gỡ dữ liệu AI**. Tệp gốc bạn chọn vẫn còn trong bộ nhớ của bạn. Bản Full có thể tạo lại bản sao từ APK khi dùng tiếp. Xóa phiên chat và gỡ mô hình là hai thao tác riêng. Giờ lấy theo đồng hồ điện thoại. Các phép tính đơn giản được xử lý cục bộ.

## Beta 9 · Thu hồi quyền tra cứu

Tắt tra cứu trong cài đặt sẽ ngăn yêu cầu cũ tiếp tục được dùng và ngăn hiển thị kết quả đang chờ, kể cả khi bạn bật lại ngay sau đó. Thao tác này không xóa thông tin đã gửi cho nhà cung cấp trước lúc tắt. Bộ lọc chỉ nhận biết một số mẫu dữ liệu cá nhân. Bạn nên tránh nhập thông tin nhạy cảm vào câu hỏi trực tuyến.

## Beta 8 · Thông báo phiên bản 4

Tra cứu mạng mặc định tắt. Ứng dụng xin lại lựa chọn nếu thay đổi thông báo hoặc dịch vụ. Bản tiêu chuẩn gửi từ khóa công khai tới Wikipedia hoặc tên địa điểm và tọa độ tra được tới Open-Meteo khi bật tra cứu. Bản cấu hình Gemini dùng máy chủ riêng để chuyển câu hỏi tới Google Gemini và Google Search. Gợi ý lệnh cần đồng ý gửi văn bản từng lần. Hãy tránh gửi thông tin cá nhân vì bộ lọc có thể bỏ sót. Xem [thông tin xử lý của Google](https://ai.google.dev/gemini-api/terms) và [hướng dẫn máy chủ](server/README.md) trước khi bật bản tùy chỉnh. Jovi không ghi kết quả Gemini mới vào lịch sử hỏi đáp.

Khung nổi mặc định dùng Vosk trên máy. Nếu bạn bật nhận dạng Android trong **Câu đánh thức và giọng nói**, nhà cung cấp có thể nhận âm thanh lệnh đầu của mỗi lượt qua mạng. Các lượt xác nhận tiếp theo dùng nhận dạng trên máy.

Khi mở ảnh hoặc PDF để nhận chữ, Jovi hỏi trước khi dùng ML Kit. Ảnh chụp tạm có thể còn lại khi ứng dụng bị ngắt đột ngột. Phần Học dọn bản tạm quá 24 giờ khi mở lại. Dừng dịch có thể không dừng lượt tải mô hình đã bắt đầu. Xem thêm các thông tin bên dưới.

**Phiên bản 4 · 28/12/2026 · Bản thử nghiệm.** Chưa có danh tính và kênh liên hệ đã xác minh của bên kiểm soát dữ liệu. Hãy dùng dữ liệu thử.

## Quyền và yêu cầu về dữ liệu

Theo phạm vi luật định, bạn có thể yêu cầu được biết, xem, nhận, sửa, xóa hoặc bảo vệ dữ liệu, rút đồng ý, phản đối, hạn chế xử lý, khiếu nại, khởi kiện và yêu cầu bồi thường. Rút đồng ý không ảnh hưởng đến tính hợp pháp của hoạt động trước đó. Hãy bảo vệ dữ liệu của mình và tôn trọng quyền của người khác. Dịch vụ bên ngoài có thể xử lý dữ liệu ngoài Việt Nam. Tắt một tính năng ngăn yêu cầu mới qua tính năng đó. Dữ liệu đã chuyển cần được xử lý riêng.

## Xác nhận trước khi dùng Jovi

Mở từng mục trên màn hình chào để đọc điều khoản, chính sách quyền riêng tư và mục đích của các quyền tùy chọn. Nếu đồng ý, tích vào ô rồi nhấn **Xác nhận**. Bỏ tích sẽ khóa nút. Chỉ tích ô, nhấn Quay lại hoặc chọn Thoát đều không cho phép sử dụng ứng dụng.

Jovi lưu số phiên bản đã xác nhận và thời điểm theo đồng hồ thiết bị trong vùng cài đặt riêng. Lần xác nhận mới thay thế lần trước. Bản 4 yêu cầu chọn lại nếu bạn muốn tiếp tục tra cứu mạng. Jovi lưu lựa chọn mới nhất, thời điểm và phiên bản thông báo. Khi bật, lựa chọn gắn với dịch vụ đã xác nhận. Bạn có thể xem lại trong **Cài đặt → Chính sách và quyền truy cập**. Khi phiên bản chính sách thay đổi hoặc dữ liệu ứng dụng bị xóa, Jovi yêu cầu xác nhận lại. Xóa dữ liệu ứng dụng cũng xóa ghi chú và các thiết lập cục bộ.

Ô xác nhận thể hiện bạn đồng ý điều khoản và đã đọc chính sách. Xác nhận này không cấp quyền Android hay đồng ý chung cho mọi hoạt động xử lý dữ liệu. Từng quyền tùy chọn được quản lý riêng. Bạn có thể từ chối hoặc thu hồi quyền trong phần cài đặt tương ứng của Android.

## Công cụ học tập và Google ML Kit

Jovi dùng Google ML Kit khi bạn đồng ý phân tích ảnh, PDF hoặc chọn dịch. Nội dung được xử lý trên thiết bị. SDK có thể gửi thông tin thiết bị, ứng dụng, mã cài đặt, số liệu sử dụng và hiệu năng tới Google để chẩn đoán và cải thiện dịch vụ. Tải gói dịch cần mạng. Bạn có thể bỏ qua các tính năng này. Xem [thông tin dữ liệu Google ML Kit](https://developers.google.com/ml-kit/android-data-disclosure).

Để xóa toàn bộ dữ liệu cục bộ, vào **Cài đặt Android → Ứng dụng → Jovi → Bộ nhớ → Xóa dữ liệu**. Tệp gốc và bản sao đã xuất vẫn còn. Hãy liên hệ dịch vụ đã nhận dữ liệu để yêu cầu xử lý thông tin đã gửi.

<!-- beta7-start -->
## Chat AI trên máy

Phiên Chat AI tách khỏi lịch sử hỏi đáp trực tuyến. Ứng dụng xử lý câu hỏi bằng mô hình trong máy, không gửi hội thoại đến máy chủ, không lưu nội dung phiên vào lịch sử và không thực thi lệnh từ câu trả lời. Mic dùng nhận dạng ngoại tuyến để điền bản nháp. Android có thể dùng bàn phím của bên thứ ba do bạn chọn. Chat mới hoặc đóng màn hình bằng Quay lại sẽ xóa phiên khỏi trạng thái ứng dụng. Các tệp mô hình nằm trong thư mục riêng không sao lưu của ứng dụng.

<!-- beta7-end -->

## Sở thích âm nhạc và tìm lịch sử

Mục Nhạc yêu thích lưu trên thiết bị một mã thể loại được xác nhận riêng. Thay đổi trong mục này có hiệu lực ngay sau khi xác nhận. Xóa hội thoại không xóa sở thích. Dùng nút Quên trong Cá nhân hóa hoặc lệnh “Quên nhạc yêu thích”. Khi xác nhận mở YouTube, ứng dụng ngoài sẽ nhận truy vấn tìm nhạc.

Tìm lịch sử chạy trên máy, chỉ dùng các lượt hỏi đáp trực tuyến đã lưu còn hạn 7 ngày. Câu trả lời cũ được hiển thị kèm ngày lưu và không tự đọc thành tiếng. Lệnh tìm lịch sử không gửi truy vấn mới đến dịch vụ hỏi đáp. Các quy tắc này áp dụng sau khi nhận được văn bản. Nếu dùng bộ nhận dạng giọng nói của hệ thống, cách xử lý âm thanh phụ thuộc nhà cung cấp.

<!-- beta6-end -->

Bản nháp hội thoại nằm trong bộ nhớ của phiên. Xóa cả phiên hoặc đóng ứng dụng có thể làm mất bản nháp.

## Tóm tắt cuộc trò chuyện

Jovi xử lý bản chép lời và nội dung dán trong bộ nhớ trên thiết bị, không lưu âm thanh hay gửi phiên tóm tắt tới dịch vụ AI. Chỉ bật mic sau khi mọi người tham gia đồng ý. Nghe trực tiếp tối đa 10 phút trong giao diện này, không thu cuộc gọi. Khi rời công cụ, hãy lưu ý nội dung phiên sẽ mất. Bàn phím và bộ nhớ tạm do hệ thống quản lý. Bộ lọc chỉ giúp giảm nguy cơ đưa thông tin nhạy cảm vào bản tóm tắt. Hãy xóa dữ liệu riêng tư trước khi dán.

Với tin nhắn, chỉ chọn một thông báo hiện có của ứng dụng được cho phép. Công cụ không tìm lại lịch sử đã xóa hoặc tự trả lời. Có thể thu hồi quyền từng ứng dụng trong Jovi và quyền truy cập thông báo trong Android.

Tài liệu cho bản thử nghiệm ngày 28/12/2026, gói vn.jovi.assistant.

## Dữ liệu trên thiết bị

- Tên, cách xưng hô và giao diện được lưu trong vùng cài đặt riêng của ứng dụng. Khôi phục tên Jovi và xóa tên người dùng trong phần cá nhân hóa để bỏ tên đã đặt.
- Lịch sử hỏi đáp mạng mặc định tắt. Khi bật, câu hỏi công khai và câu trả lời có nguồn từ Wikipedia hoặc Open-Meteo vượt qua bộ lọc được mã hóa bằng AES-GCM với khóa trong Android Keystore. Ứng dụng giữ tối đa 30 mục, loại mục quá 7 ngày khi đọc lại kho. Lịch sử có thể chứa thông tin cá nhân mà bộ lọc bỏ sót. Xóa từng mục hoặc xóa tất cả ở Hội thoại → Lịch sử. Tắt lưu để xóa kho. Xóa tất cả cũng xóa bản nháp và hội thoại hiện tại.
- Sổ tay lưu văn bản đã mã hóa trên máy. Xóa các mục trong Sổ tay. Thông báo nhắc việc dùng nội dung chung. Kịch bản lưu lựa chọn hành động, yêu cầu nhập lại điểm đến.
- Ảnh và tệp được chọn được xử lý cục bộ trong công cụ học tập. Có thể có bản sao tạm trong bộ nhớ đệm. Nút Xóa bỏ nội dung đang xem. Bản gốc do người dùng quản lý. Ứng dụng camera và nơi cung cấp tệp có chính sách riêng.
- Xóa bộ nhớ ứng dụng trong cài đặt Android sẽ mất các thiết lập và dữ liệu cục bộ. Ứng dụng tắt sao lưu chuẩn của Android. Khóa cài đặt chỉ bảo vệ phần cài đặt, hãy dùng khóa màn hình để bảo vệ toàn bộ thiết bị.

## Quyền và dịch vụ khác

- Người dùng có thể nhập thay cho nói. Vosk xử lý trên thiết bị. Khi bật đánh thức, dịch vụ dùng mic và thông báo nền. Tắt trong Cài đặt hoặc dùng **Bộ nhớ và tiết kiệm pin**. Dịch vụ nhận dạng và giọng đọc của Android có thể dùng mạng tùy nhà cung cấp.
- Khi bật tra cứu mạng, bản tiêu chuẩn dùng Wikipedia cho kiến thức và Open-Meteo cho địa điểm, thời tiết. Dịch vụ nhận truy vấn và có thể thấy địa chỉ IP. Bản tùy chỉnh có thể dùng máy chủ Gemini. Đổi dịch vụ cần đồng ý lại. Tắt tra cứu không thu hồi dữ liệu đã gửi. Tải mô hình dịch là luồng kết nối riêng.
- Tùy tính năng, Jovi có thể cần Trợ năng, đọc thông báo, danh bạ, gọi, SMS, thay đổi cài đặt, quyền thông báo hoặc Health Connect. Chỉ cấp các quyền cần thiết. Số bước, giấc ngủ và nhịp tim là dữ liệu nhạy cảm. Bạn có thể quay lại hoặc đồng ý xem một lần. Jovi chỉ xin quyền cho chỉ số được chọn. Kết quả chỉ được đọc bằng giọng ngoại tuyến khi bạn bấm **Đọc to kết quả**. Người ở gần có thể nghe thấy. Kết quả sức khỏe chỉ để tham khảo. Khi mở bản đồ, ứng dụng đích sẽ nhận điểm đến. Gọi và gửi SMS có thể phát sinh phí.
- Quản lý từng ứng dụng được phép trong Jovi. Thu hồi quyền tại cài đặt Android, kể cả Trợ năng, quyền đọc thông báo và Health Connect. Tránh nhập mã xác thực, mật khẩu và thông tin tài chính. Kiểm tra lại người nhận và nội dung trước khi xác nhận.

## Trước khi phân phối công khai

Đơn vị phát hành cần bổ sung danh tính, liên hệ, kênh yêu cầu xóa dữ liệu, thông tin dịch vụ thực tế và chính sách lưu giữ của máy chủ. Đối chiếu bản phân phối với khai báo An toàn dữ liệu, quyền SMS, Trợ năng, quyền sức khỏe và dịch vụ micro chạy nền trên Google Play. Bản thử nghiệm chưa được Google Play xét duyệt.
